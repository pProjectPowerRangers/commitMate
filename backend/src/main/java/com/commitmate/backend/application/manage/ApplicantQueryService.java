package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.Application;
import com.commitmate.backend.application.ApplicationRepository;
import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.application.ApplyErrorCode;
import com.commitmate.backend.application.ApplyException;
import com.commitmate.backend.application.manage.dto.ApplicantDetailResponse;
import com.commitmate.backend.application.manage.dto.ApplicantListResponse;
import com.commitmate.backend.matching.*;
import com.commitmate.backend.project.ProjectRole;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.*;

/**
 * 지원자 목록·상세 조회 (C-4). 팀장 전용, 읽기만 한다.
 *
 * <p>흐름: 스냅샷(프로젝트·팀) 읽기 → 지원서와 지원자 기술 읽기 → 사람마다 C-1 계산기로 점수·기여도·추천 이유 → 정렬 → DTO
 *
 * <p>PENDING이 아닌 지원서(승인·거절)는 "합류하면"을 계산할 수 없어서
 * 기여도·커버리지 전/후·기술별 effect를 null로, fills를 false로 내린다 (applicants.md, PR #50 B 코멘트).
 * 승인된 사람은 이미 팀에 들어가 있어서 기여도를 계산하면 자기 자신과 비교하게 된다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)     // 조회만 함. 변경 감지(dirty checking)를 건너뛰어서 조금 가볍다
public class ApplicantQueryService {

    /** 팀장에게 보여 줄 수 있는 상태. CANCELED(지원자가 취소)는 목록에서 뺀다 */
    private static final Set<ApplicationStatus> VISIBLE = EnumSet.of(
            ApplicationStatus.PENDING, ApplicationStatus.APPROVED, ApplicationStatus.REJECTED);

    private final ProjectSnapshotLoader loader;
    private final ApplicationRepository applicationRepository;
    private final MatchingService matchingService;
    private final Clock clock;      // 서울 시간대 (TimeConfig). appliedAt에 +09:00을 붙일 때 쓴다

    public ApplicantListResponse list(Long leaderId, Long projectId, String sortParam, String statusParam) {
        ApplicantSort sort = ApplicantSort.from(sortParam);        // 틀리면 APPLY_015
        ApplicationStatus status = parseStatus(statusParam);       // 틀리면 APPLY_016
        ProjectSnapshot snap = loader.load(leaderId, projectId, "팀장만 지원자 목록을 볼 수 있습니다.");

        List<Application> applications = applicationRepository.findWithRoleByProject_IdAndStatus(projectId, status);
        Map<Long, ProjectSnapshot.Member> applicants = loadApplicants(applications);

        List<Evaluated> evaluated = applications.stream()
                .map(app -> evaluate(snap, app, applicants.get(app.getApplicantId())))
                .sorted(Comparator.comparing(Evaluated::ranked, sort.order()))
                .toList();

        Score teamCoverage = matchingService.coverage(snap.requirements(), snap.memberSkills());
        return new ApplicantListResponse(
                projectId,
                sort.value(),
                status,
                new ApplicantListResponse.TeamCoverage(teamCoverage.display(), isHundred(teamCoverage)),
                evaluated.stream().map(this::toCard).toList());
    }

    public ApplicantDetailResponse detail(Long leaderId, Long projectId, Long applicationId) {
        ProjectSnapshot snap = loader.load(leaderId, projectId, "팀장만 지원자 정보를 볼 수 있습니다.");
        Application app = applicationRepository.findById(applicationId)
                // 다른 프로젝트의 지원서이거나 취소된 지원서도 "없음"으로 본다 (남의 프로젝트 지원서 번호를 넣어 보는 것 방지)
                .filter(a -> a.getProject().getId().equals(projectId))
                .filter(a -> VISIBLE.contains(a.getStatus()))
                .orElseThrow(() -> new ApplyException(ApplyErrorCode.APPLICATION_NOT_FOUND));
        ProjectSnapshot.Member applicant = loadApplicants(List.of(app)).get(app.getApplicantId());
        Evaluated e = evaluate(snap, app, applicant);

        ApplicantDetailResponse.Coverage coverage = null;
        if (e.pending()) {
            List<Map<Long, Integer>> after = new ArrayList<>(snap.memberSkills());
            after.add(applicant.skills());
            coverage = new ApplicantDetailResponse.Coverage(
                    matchingService.coverage(snap.requirements(), snap.memberSkills()).display(),
                    matchingService.coverage(snap.requirements(), after).display());
        }

        ProjectRole role = app.getRole();
        return new ApplicantDetailResponse(
                app.getId(),
                new ApplicantDetailResponse.Applicant(applicant.userId(), applicant.nickname(), applicant.temperature(), applicant.reviewCount(),  // 협업 온도(B-8)
                        applicant.availability().weeklyHours(), applicant.githubUrl(), applicant.portfolioUrl(),   // 주당 시간·작업 이력 링크 (사용자 테스트 반영)
                        applicant.collabGoal(), applicant.meetingStyle()),                                          // 협업 방식 (사용자 테스트 반영)
                new ApplicantDetailResponse.Role(role.getId(), role.getRole().name(), RoleLabel.of(role.getRole()), role.remaining()),
                app.getStatus(),
                toOffset(app.getAppliedAt()),
                app.getMotivation(),
                e.match().total().display(),
                new ApplicantDetailResponse.Scores(
                        e.match().skill().display(), e.match().interest().display(), e.match().availability().display()),
                e.contributionDisplay(),
                coverage,
                e.insight().skills().stream()
                        .map(s -> new ApplicantDetailResponse.SkillRow(s.skillId(), s.name(), importance(s.mandatory()),
                                s.requiredLevel(), s.applicantLevel(), s.teamMaxLevel(), e.pending() ? s.effect() : null))
                        .toList(),
                e.insight().extraSkills().stream()
                        .map(x -> new ApplicantDetailResponse.ExtraSkill(x.skillId(), x.name(), x.level()))
                        .toList(),
                summary(e),
                e.insight().reasons().stream().map(Reason::sentence).toList(),
                e.insight().badges());
    }

    // ───────────── 계산 ─────────────

    /**
     * 지원자 한 명을 C-1 계산기로 평가한 결과.
     * contribution은 PENDING이고 팀 커버리지가 100 미만일 때만 있다.
     */
    private record Evaluated(Application app, ProjectSnapshot.Member applicant, boolean pending,
                             MatchingService.MatchBreakdown match, Optional<Score> contribution,
                             ApplicantInsight insight, ApplicantOrder.Ranked ranked) {

        Integer contributionDisplay() {
            return contribution.map(Score::display).orElse(null);
        }
    }

    /**
     * 지원자 한 명을 평가한다: 매칭 점수 + 기여도 + 추천 이유(배지·문구).
     *
     * <p>관심 분야가 점수까지 가는 흐름
     * <pre>
     * User.interests (enum WEB, GAME)
     *   → ProjectSnapshot.Member.of()      enum → 문자열("WEB"), 없으면 빈 Set (null 아님)
     *   → evaluate() 이 메서드             Candidate(기술, 가능 시간, 관심 분야)로 묶음
     *   → MatchingService.match()          기술 60% + 관심 분야 20% + 가능 시간 20%
     *       └ MatchingCalculator.interestMatch()  겹친 분야 수 ÷ 프로젝트 분야 수 × 100
     *   → MatchingService.insight()        하나라도 겹치면 "관심 분야가 겹쳐요" 이유
     * </pre>
     * 기여도(contribution)는 기술만 보므로 관심 분야와 무관하다.
     * 관심 분야는 fetch join 대신 batch fetch로 읽는다 (ApplicantUserRepository 주석).
     */
    private Evaluated evaluate(ProjectSnapshot snap, Application app, ProjectSnapshot.Member applicant) {
        MatchingService.Candidate candidate = new MatchingService.Candidate(
                applicant.skills(), applicant.availability(), applicant.interests());   // 관심 분야(#92 프로필)까지 넣어야 관심 분야 점수가 0이 아니다 (interests를 실제로 사용)
        boolean pending = app.isPending();

        MatchingService.MatchBreakdown match = matchingService.match(snap.criteria(), candidate);       // 공고의 분야 Set과 지원자 관심 분야 Set을 MatchingCalculator.interestMatch()로 넘겨서 관심 분야 점수를 받는다.
        Optional<Score> contribution = pending
                ? matchingService.contribution(snap.requirements(), snap.memberSkills(), applicant.skills())
                : Optional.empty();

        Map<Long, String> names = new HashMap<>(applicant.skillNames());   // 지원자 추가 보유 기술 이름
        names.putAll(snap.skillNames());                                    // 요구 기술 이름
        boolean roleFull = pending && app.getRole().isFull();               // 승인된 사람에게 "정원 초과"는 안 붙임
        ApplicantInsight insight = matchingService.insight(snap.criteria(), snap.memberSkills(), candidate, names, roleFull);

        ApplicantOrder.Ranked ranked = new ApplicantOrder.Ranked(app.getId(), contribution, match.total(), app.getAppliedAt());
        return new Evaluated(app, applicant, pending, match, contribution, insight, ranked);
    }

    // ───────────── DTO 변환 ─────────────

    private ApplicantListResponse.Card toCard(Evaluated e) {
        Application app = e.app();
        ProjectRole role = app.getRole();
        return new ApplicantListResponse.Card(
                app.getId(),
                new ApplicantListResponse.Applicant(e.applicant().userId(), e.applicant().nickname(), e.applicant().temperature(), e.applicant().reviewCount(),
                        e.applicant().availability().weeklyHours()),   // 주당 가능 시간 (사용자 테스트 반영)
                new ApplicantListResponse.Role(role.getId(), role.getRole().name(), RoleLabel.of(role.getRole())),
                app.getStatus(),
                toOffset(app.getAppliedAt()),
                e.match().total().display(),
                e.contributionDisplay(),
                summary(e),
                e.insight().badges());
    }

    /** PENDING이 아니면 fills를 전부 false (합류 효과를 계산하지 않으니 볼드도 없음) */
    private static ApplicantListResponse.Summary summary(Evaluated e) {
        ApplicantInsight.Summary s = e.insight().summary();
        return new ApplicantListResponse.Summary(
                s.requiredHave().stream()
                        .map(h -> new ApplicantListResponse.Have(h.name(), e.pending() && h.fills()))
                        .toList(),
                s.requiredMissing(),
                s.slotMatch());
    }

    // ───────────── 도우미 ─────────────

    /** 지원자 기술을 쿼리 한 번에 읽어서 userId → Member */
    private Map<Long, ProjectSnapshot.Member> loadApplicants(List<Application> applications) {
        List<Long> ids = applications.stream().map(Application::getApplicantId).distinct().toList();
        Map<Long, ProjectSnapshot.Member> byId = new HashMap<>();
        loader.loadMembers(ids).forEach(m -> byId.put(m.userId(), m));
        return byId;
    }

    private static ApplicationStatus parseStatus(String value) {
        if (value == null || value.isBlank()) return ApplicationStatus.PENDING;
        return VISIBLE.stream()
                .filter(s -> s.name().equalsIgnoreCase(value.strip()))
                .findFirst()
                .orElseThrow(() -> new ApplyException(ApplyErrorCode.INVALID_STATUS));
    }

    /** DB의 LocalDateTime(서울 시각) → "+09:00"이 붙은 시각 */
    private OffsetDateTime toOffset(LocalDateTime time) {
        return time.atZone(clock.getZone()).toOffsetDateTime();
    }

    static String importance(boolean mandatory) {
        return mandatory ? "REQUIRED" : "PREFERRED";
    }

    static boolean isHundred(Score score) {
        return score.compareTo(Score.HUNDRED) == 0;
    }
}
