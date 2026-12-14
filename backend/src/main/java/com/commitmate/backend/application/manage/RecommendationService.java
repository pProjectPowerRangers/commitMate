package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.ApplyErrorCode;
import com.commitmate.backend.application.ApplyException;
import com.commitmate.backend.application.manage.dto.RecommendedProjectsResponse;
import com.commitmate.backend.matching.ApplicantInsight;
import com.commitmate.backend.matching.MatchingService;
import com.commitmate.backend.matching.Reason;
import com.commitmate.backend.matching.Score;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.dto.ProjectSearchCondition;
import com.commitmate.backend.project.dto.ProjectSummaryResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 홈 "나에게 맞는 프로젝트" (C-11, 최소안). 모집 중 프로젝트마다 "내가 합류하면 기여도"를 계산해서 상위 5개.
 *
 * <p>계산은 C-9 내 매칭 미리보기와 같다 (같은 스냅샷, 같은 MatchingService) → 추천 카드의 숫자와
 * 상세 화면 미리보기 숫자가 같다.
 *
 * <p>순서: 기여도 높은 순 → 매칭 점수 높은 순 → 마감 빠른 순 → id. 기여도가 null(팀이 이미 요구 기술을 다 채움)이면 맨 뒤.
 * 내가 팀장이거나 이미 팀원인 프로젝트는 뺀다.
 *
 * <p>최소안의 한계 (12/21 발표 전 범위): 후보는 최근 등록 {@value #CANDIDATE_LIMIT}개까지만 본다.
 * 프로젝트마다 스냅샷을 따로 읽어서 쿼리 수가 후보 수에 비례한다 (RecommendationServiceTest에서 측정, docs/api/recommended.md).
 * 후보가 많아지면 팀원 기술을 한 번에 읽는 쿼리로 바꾸거나 결과를 캐시한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecommendationService {

    /** 화면에 보여 줄 개수 (티켓 완료 기준 "상위 5개") */
    static final int TOP = 5;
    /** 계산해 볼 후보 수의 상한. 시드·시연 데이터(수십 개)는 전부 들어온다 */
    static final int CANDIDATE_LIMIT = 50;

    /** 기여도 내림차순(null은 맨 뒤) → 매칭 점수 내림차순 → 마감 빠른 순 → id */
    static final Comparator<Scored> ORDER = Comparator
            .comparing((Scored s) -> s.contribution().orElse(null), Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(Scored::match, Comparator.reverseOrder())
            .thenComparing(s -> s.summary().deadline())
            .thenComparing(s -> s.summary().id());

    private final ProjectService projectService;
    private final ProjectSnapshotLoader loader;
    private final ApplicantUserRepository userRepository;
    private final MatchingService matchingService;

    /** 프로젝트 하나를 나와 비교한 결과 */
    record Scored(ProjectSummaryResponse summary, Score match, Optional<Score> contribution, String reason) {}

    public RecommendedProjectsResponse recommend(Long userId) {
        if (!userRepository.existsById(userId)) {
            throw new ApplyException(ApplyErrorCode.APPLICANT_NOT_FOUND);       // 토큰 회원이 DB에 없음 404
        }
        ProjectSnapshot.Member me = loader.loadMembers(List.of(userId)).getFirst();
        MatchingService.Candidate mine = new MatchingService.Candidate(me.skills(), me.availability(), me.interests());

        // 목록 화면의 "모집 중만"과 같은 조건 (모집 중 + 마감일 안 지남), 최근 등록 순
        List<ProjectSummaryResponse> candidates = projectService.search(
                new ProjectSearchCondition(null, null, null, true), PageRequest.of(0, CANDIDATE_LIMIT)).content();

        List<RecommendedProjectsResponse.Item> top = candidates.stream()
                .map(summary -> score(summary, userId, me, mine))
                .flatMap(Optional::stream)                  // 내 프로젝트·이미 팀원인 프로젝트는 빠짐
                .sorted(ORDER)
                .limit(TOP)
                .map(s -> new RecommendedProjectsResponse.Item(s.summary(), s.match().display(),
                        s.contribution().map(Score::display).orElse(null), s.reason()))
                .toList();
        return new RecommendedProjectsResponse(!me.skills().isEmpty(), top);
    }

    private Optional<Scored> score(ProjectSummaryResponse summary, Long userId, ProjectSnapshot.Member me,
                                   MatchingService.Candidate mine) {
        ProjectSnapshot snap = loader.loadPublic(summary.id());
        boolean alreadyIn = snap.members().stream().anyMatch(m -> m.userId().equals(userId));  // 팀장도 팀원 목록에 있음
        if (alreadyIn) return Optional.empty();

        MatchingService.MatchBreakdown match = matchingService.match(snap.criteria(), mine);
        Optional<Score> contribution = matchingService.contribution(snap.requirements(), snap.memberSkills(), me.skills());

        Map<Long, String> names = new HashMap<>(me.skillNames());
        names.putAll(snap.skillNames());
        ApplicantInsight insight = matchingService.insight(snap.criteria(), snap.memberSkills(), mine, names, false);
        String reason = insight.reasons().stream().findFirst().map(Reason::sentence).orElse(null);
        return Optional.of(new Scored(summary, match.total(), contribution, reason));
    }
}
