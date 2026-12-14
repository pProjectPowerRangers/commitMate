package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.ApplyErrorCode;
import com.commitmate.backend.application.ApplyException;
import com.commitmate.backend.application.manage.dto.ApplicantDetailResponse;
import com.commitmate.backend.application.manage.dto.ApplicantListResponse;
import com.commitmate.backend.application.manage.dto.MyMatchResponse;
import com.commitmate.backend.application.manage.dto.MyMatchResponse.Viewer;
import com.commitmate.backend.matching.ApplicantInsight;
import com.commitmate.backend.matching.MatchingService;
import com.commitmate.backend.matching.Reason;
import com.commitmate.backend.matching.Score;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 내 매칭 미리보기 (C-9). 로그인한 사용자를 "지금 지원했다고 치고" C-1 계산기로 평가한다.
 *
 * <p>계산은 지원자 상세(ApplicantQueryService.detail)와 같다: 같은 스냅샷, 같은 MatchingService.
 * 그래서 지원한 뒤 팀장이 보는 점수·기여도와 지원 전에 내가 본 숫자가 똑같다 (팀 구성이 그 사이 안 바뀌었다면).
 *
 * <p>이미 팀원(팀장 포함)이면 "합류하면"이 의미가 없다: 자기 자신과 비교하게 되어 기여도가 늘 0이 된다.
 * 그래서 나를 뺀 팀과 비교해 매칭 점수·기술 비교만 주고, 기여도·커버리지 전/후·3색 effect는 null로 내린다
 * (지원자 상세에서 승인된 사람을 다루는 방식과 같음).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MyMatchService {

    private final ProjectSnapshotLoader loader;
    private final ApplicantUserRepository userRepository;
    private final MatchingService matchingService;

    public MyMatchResponse myMatch(Long userId, Long projectId) {
        ProjectSnapshot snap = loader.loadPublic(projectId);                        // 1. 프로젝트 없으면 404 PROJECT_001
        if (!userRepository.existsById(userId)) {                                   // 2. 토큰의 회원이 DB에 없으면 404 APPLY_013
            throw new ApplyException(ApplyErrorCode.APPLICANT_NOT_FOUND);
        }
        ProjectSnapshot.Member me = loader.loadMembers(List.of(userId)).getFirst(); // 3. 내 기술·시간·관심 분야

        Viewer viewer = viewerOf(snap, userId);
        boolean candidate = viewer == Viewer.CANDIDATE;
        // 팀원이면 나를 뺀 팀과 비교 (안 빼면 "팀 최고 레벨"이 내 레벨이 되어 기술 비교가 무의미)
        List<Map<Long, Integer>> team = snap.members().stream()
                .filter(m -> !m.userId().equals(userId))
                .map(ProjectSnapshot.Member::skills)
                .toList();

        MatchingService.Candidate mine = new MatchingService.Candidate(me.skills(), me.availability(), me.interests());
        MatchingService.MatchBreakdown match = matchingService.match(snap.criteria(), mine);

        Score teamCoverage = matchingService.coverage(snap.requirements(), team);
        boolean fullyCovered = ApplicantQueryService.isHundred(teamCoverage);
        Optional<Score> contribution = candidate
                ? matchingService.contribution(snap.requirements(), team, me.skills())  // 팀이 이미 100이면 empty
                : Optional.empty();
        ApplicantDetailResponse.Coverage coverage = null;
        if (candidate) {
            List<Map<Long, Integer>> after = new ArrayList<>(team);
            after.add(me.skills());
            coverage = new ApplicantDetailResponse.Coverage(
                    teamCoverage.display(), matchingService.coverage(snap.requirements(), after).display());
        }

        Map<Long, String> names = new HashMap<>(me.skillNames());
        names.putAll(snap.skillNames());
        // roleFull = false: 아직 역할을 고르지 않았으므로 "정원 초과" 배지는 의미 없음 (배지는 응답에 넣지도 않는다)
        ApplicantInsight insight = matchingService.insight(snap.criteria(), team, mine, names, false);

        return new MyMatchResponse(
                projectId,
                viewer,
                !me.skills().isEmpty(),
                match.total().display(),
                new ApplicantDetailResponse.Scores(
                        match.skill().display(), match.interest().display(), match.availability().display()),
                contribution.map(Score::display).orElse(null),
                fullyCovered,
                coverage,
                insight.skills().stream()
                        .map(s -> new ApplicantDetailResponse.SkillRow(s.skillId(), s.name(),
                                ApplicantQueryService.importance(s.mandatory()), s.requiredLevel(), s.applicantLevel(),
                                s.teamMaxLevel(), candidate ? s.effect() : null))
                        .toList(),
                new ApplicantListResponse.Summary(
                        insight.summary().requiredHave().stream()
                                .map(h -> new ApplicantListResponse.Have(h.name(), candidate && h.fills()))
                                .toList(),
                        insight.summary().requiredMissing(),
                        insight.summary().slotMatch()),
                insight.reasons().stream().map(Reason::sentence).toList());
    }

    private static Viewer viewerOf(ProjectSnapshot snap, Long userId) {
        if (snap.project().isLeader(userId)) return Viewer.LEADER;
        boolean member = snap.members().stream().anyMatch(m -> m.userId().equals(userId));
        return member ? Viewer.MEMBER : Viewer.CANDIDATE;
    }
}
