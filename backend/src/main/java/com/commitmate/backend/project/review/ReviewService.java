package com.commitmate.backend.project.review;

import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectErrorCode;
import com.commitmate.backend.project.ProjectException;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.project.review.dto.ReviewCreateRequest;
import com.commitmate.backend.project.review.dto.ReviewRequestResponse;
import com.commitmate.backend.project.review.dto.ReviewResponse;
import com.commitmate.backend.project.review.dto.ReviewTargetsResponse;
import com.commitmate.backend.project.review.dto.ReviewTargetsResponse.Status;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.team.dto.MyTeamResponse;
import com.commitmate.backend.team.dto.TeamMemberResponse;
import com.commitmate.backend.user.UserService;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.*;

/**
 * 팀원 평가 (B-8, 상세 설계 4장). 평가를 저장하고 받은 사람의 협업 온도를 바꾼다.
 *
 * <p>검사 순서 (다른 API와 같이 404 → 403 → 400 → 409)
 * <ol>
 *   <li>프로젝트 없음 404 PROJECT_001</li>
 *   <li>평가하는 사람이 팀원 아님 403 REVIEW_003</li>
 *   <li>내용: 자기 자신 400 REVIEW_004, 키워드 0개 400 REVIEW_005, 3개 초과 400 REVIEW_006</li>
 *   <li>평가받을 사람이 팀원 아님 400 REVIEW_007</li>
 *   <li>완료 전이거나 완료 후 14일 지남 409 REVIEW_001</li>
 *   <li>함께한 기간 7일 미만 409 REVIEW_008</li>
 *   <li>이미 평가함 409 REVIEW_002</li>
 * </ol>
 *
 * <p>다른 모듈(team, user)은 Repository가 아니라 Service로만 부른다 (상세 설계 6장).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReviewService {

    private final PeerReviewRepository reviewRepository;
    private final ProjectRepository projectRepository;
    private final TeamService teamService;
    private final UserService userService;
    private final Clock clock;

    /**
     * 평가를 남긴다. 평가 저장과 온도 반영이 한 트랜잭션이라 둘 중 하나만 되는 일은 없다.
     *
     * <p>순서: 평가 INSERT를 먼저 DB에 보낸다(saveAndFlush) → 그다음 온도 UPDATE.
     * 같은 평가가 동시에 두 번 들어와 둘 다 위 검사를 통과해도, 늦은 쪽은 INSERT에서 유니크 제약에 걸려
     * 409로 끝나고 온도도 한 번만 바뀐다.
     */
    @Transactional
    public ReviewResponse write(Long reviewerId, Long projectId, ReviewCreateRequest request) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ProjectException(ProjectErrorCode.PROJECT_NOT_FOUND));
        Map<Long, TeamMemberResponse> members = membersById(projectId);
        TeamMemberResponse reviewer = members.get(reviewerId);
        if (reviewer == null) {
            throw new ReviewException(ReviewErrorCode.NOT_TEAM_MEMBER);
        }

        PeerReview review = PeerReview.write(project, reviewerId, request.revieweeId(),
                request.praises(), request.regrets());   // 내용 규칙(자기 자신·키워드 개수)

        TeamMemberResponse reviewee = members.get(request.revieweeId());
        if (reviewee == null) {
            throw new ReviewException(ReviewErrorCode.REVIEWEE_NOT_MEMBER);
        }
        if (!isOpen(project)) {
            throw new ReviewException(ReviewErrorCode.REVIEW_CLOSED);
        }
        if (!ReviewRules.togetherLongEnough(reviewer.joinedAt(), reviewee.joinedAt(), project.getCompletedAt())) {
            throw new ReviewException(ReviewErrorCode.NOT_ENOUGH_TIME_TOGETHER);
        }
        if (reviewRepository.existsByProject_IdAndReviewerIdAndRevieweeId(projectId, reviewerId, reviewee.userId())) {
            throw new ReviewException(ReviewErrorCode.ALREADY_REVIEWED);
        }

        try {
            reviewRepository.saveAndFlush(review);
        } catch (DataIntegrityViolationException e) {
            // 위 exists 검사와 INSERT 사이에 같은 평가가 먼저 저장됨 (동시 제출). 트랜잭션은 롤백된다
            if (isDuplicateReview(e)) {
                throw new ReviewException(ReviewErrorCode.ALREADY_REVIEWED);
            }
            throw e;  // 다른 무결성 오류는 원인이 가려지지 않게 그대로 (ApplicationService와 같은 방식)
        }
        userService.adjustTemperature(reviewee.userId(), review.getDelta(), true);
        return ReviewResponse.from(review);
    }

    /** 평가하기 화면: 나를 뺀 팀원과 각자의 상태. 팀원이 아니면 403 REVIEW_003 */
    public ReviewTargetsResponse targets(Long userId, Long projectId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ProjectException(ProjectErrorCode.PROJECT_NOT_FOUND));
        Map<Long, TeamMemberResponse> members = membersById(projectId);
        TeamMemberResponse me = members.get(userId);
        if (me == null) {
            throw new ReviewException(ReviewErrorCode.NOT_TEAM_MEMBER);
        }

        Set<Long> reviewed = new HashSet<>(reviewRepository.findRevieweeIds(projectId, userId));
        Map<Long, String> names = userService.getNames(members.keySet());
        boolean open = isOpen(project);

        List<ReviewTargetsResponse.Target> targets = members.values().stream()
                .filter(m -> !m.userId().equals(userId))
                .map(m -> new ReviewTargetsResponse.Target(m.userId(), names.get(m.userId()), m.role(), m.leader(),
                        status(project, open, me, m, reviewed)))
                .toList();

        LocalDateTime completedAt = project.getCompletedAt();
        return new ReviewTargetsResponse(project.getId(), project.getTitle(), open,
                toOffset(completedAt),
                completedAt == null ? null : toOffset(ReviewRules.reviewDeadline(completedAt)),
                targets);
    }

    /**
     * 마이페이지 "평가할 팀원": 내가 팀원인 완료 프로젝트 중 평가 기간 안이고 아직 평가할 사람이 남은 것.
     * 마감이 가까운 순서.
     */
    public List<ReviewRequestResponse> requests(Long userId) {
        List<Long> completedIds = teamService.getMyTeams(userId).stream()
                .map(MyTeamResponse::project)
                .filter(p -> p.status() == ProjectStatus.COMPLETED)
                .map(MyTeamResponse.ProjectInfo::id)
                .toList();
        if (completedIds.isEmpty()) {
            return List.of();
        }

        Map<Long, Set<Long>> reviewedByProject = new HashMap<>();
        for (Object[] row : reviewRepository.findReviewedPairs(completedIds, userId)) {
            reviewedByProject.computeIfAbsent((Long) row[0], k -> new HashSet<>()).add((Long) row[1]);
        }

        List<ReviewRequestResponse> result = new ArrayList<>();
        for (Project project : projectRepository.findAllById(completedIds)) {
            if (!isOpen(project)) {
                continue;
            }
            Map<Long, TeamMemberResponse> members = membersById(project.getId());
            TeamMemberResponse me = members.get(userId);
            Set<Long> reviewed = reviewedByProject.getOrDefault(project.getId(), Set.of());
            int remaining = (int) members.values().stream()
                    .filter(m -> !m.userId().equals(userId))
                    .filter(m -> status(project, true, me, m, reviewed) == Status.REVIEWABLE)
                    .count();
            if (remaining > 0) {
                result.add(new ReviewRequestResponse(project.getId(), project.getTitle(),
                        toOffset(ReviewRules.reviewDeadline(project.getCompletedAt())), remaining));
            }
        }
        result.sort(Comparator.comparing(ReviewRequestResponse::reviewDeadline));
        return result;
    }

    // ───────────── 도우미 ─────────────

    /** 우리 유니크 제약(project, reviewer, reviewee) 위반인지. 예외가 겹겹이 감싸져 있어서 원인을 끝까지 따라간다 */
    static boolean isDuplicateReview(DataIntegrityViolationException e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException cve
                    && cve.getConstraintName() != null
                    // MySQL은 "peer_review.uk_..."처럼 테이블명을 붙이고 H2는 대문자로 줄 수 있어서 소문자 + contains
                    && cve.getConstraintName().toLowerCase().contains(PeerReview.UNIQUE_REVIEW)) {
                return true;
            }
        }
        return false;
    }

    private boolean isOpen(Project project) {
        return project.getStatus() == ProjectStatus.COMPLETED
                && ReviewRules.isWindowOpen(project.getCompletedAt(), LocalDateTime.now(clock));
    }

    private static Status status(Project project, boolean open, TeamMemberResponse me, TeamMemberResponse other,
                                 Set<Long> reviewed) {
        if (reviewed.contains(other.userId())) return Status.REVIEWED;
        if (!open) return Status.CLOSED;
        if (!ReviewRules.togetherLongEnough(me.joinedAt(), other.joinedAt(), project.getCompletedAt())) {
            return Status.TOO_SHORT;
        }
        return Status.REVIEWABLE;
    }

    /** 팀원(팀장 포함) userId → 팀원 정보. 팀장이 맨 앞, 나머지는 합류 순 (TeamService.getMembers 순서 유지) */
    private Map<Long, TeamMemberResponse> membersById(Long projectId) {
        Map<Long, TeamMemberResponse> byId = new LinkedHashMap<>();
        teamService.getMembers(projectId).forEach(m -> byId.put(m.userId(), m));
        return byId;
    }

    private OffsetDateTime toOffset(LocalDateTime time) {
        return time == null ? null : time.atZone(clock.getZone()).toOffsetDateTime();
    }
}
