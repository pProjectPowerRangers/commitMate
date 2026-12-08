package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.ApplicationRepository;
import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.application.manage.dto.BalanceResponse;
import com.commitmate.backend.matching.MatchingService;
import com.commitmate.backend.matching.Score;
import com.commitmate.backend.matching.ScoringWeights;
import com.commitmate.backend.matching.SkillRequirement;
import com.commitmate.backend.project.ProjectRole;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 팀 밸런스 조회 (C-4, docs/api/balance.md). 팀장 전용, 읽기만 한다.
 * "지금 팀(승인된 팀원 + 팀장)에 비어 있는 기술과 역할"을 보여 준다. 검토 중 지원자는 계산에 넣지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BalanceService {

    static final int MAX_SUGGESTIONS = 3;

    private final ProjectSnapshotLoader loader;
    private final ApplicationRepository applicationRepository;
    private final MatchingService matchingService;
    private final ScoringWeights weights;   // 필수 3·우대 1 (application.yml). 화면에 weight로 그대로 내려줌
    private final Clock clock;

    public BalanceResponse balance(Long leaderId, Long projectId) {
        ProjectSnapshot snap = loader.load(leaderId, projectId, "팀장만 팀 밸런스를 볼 수 있습니다.");

        BalanceResponse.Coverage coverage = null;
        List<BalanceResponse.SkillRow> skills = List.of();
        if (!snap.requirements().isEmpty()) {       // 요구 기술 0개면 계산기가 예외 → 명세대로 null·빈 배열
            Score score = matchingService.coverage(snap.requirements(), snap.memberSkills());
            coverage = new BalanceResponse.Coverage(score.display(), ApplicantQueryService.isHundred(score));
            skills = snap.requirements().stream()
                    .map(r -> skillRow(snap, r))
                    .sorted(SKILL_ORDER)
                    .toList();
        }

        List<BalanceResponse.RoleRow> roles = snap.project().getRoles().stream()
                .sorted(Comparator.comparing(ProjectRole::getId))        // 등록 순
                .map(r -> new BalanceResponse.RoleRow(r.getId(), r.getRole().name(), RoleLabel.of(r.getRole()),
                        r.getCapacity(), r.getFilled(), Math.max(0, r.remaining()), r.isFull() ? "FULL" : "OPEN"))
                .toList();

        return new BalanceResponse(
                projectId,
                coverage,
                skills,
                roles,
                snap.requirements().isEmpty() ? List.of() : suggestions(skills, roles),
                applicationRepository.countByProject_IdAndStatus(projectId, ApplicationStatus.PENDING),
                OffsetDateTime.now(clock));
    }

    /** 정렬: 필수 먼저 → 부족한 것 먼저(fulfillment 낮은 순 = MISSING → PARTIAL → FULFILLED) → 이름순 */
    static final Comparator<BalanceResponse.SkillRow> SKILL_ORDER =
            Comparator.comparing((BalanceResponse.SkillRow s) -> !"REQUIRED".equals(s.importance()))
                    .thenComparingInt(BalanceResponse.SkillRow::fulfillment)
                    .thenComparing(BalanceResponse.SkillRow::name);

    private BalanceResponse.SkillRow skillRow(ProjectSnapshot snap, SkillRequirement r) {
        // 이 기술을 가진 팀원 (레벨 높은 순). 팀원 레벨은 합산하지 않고 최고 레벨만 본다 (레벨 1 세 명 ≠ 레벨 3 한 명)
        List<BalanceResponse.CoveredBy> coveredBy = snap.members().stream()
                .filter(m -> m.skills().getOrDefault(r.skillId(), 0) > 0)
                .map(m -> new BalanceResponse.CoveredBy(m.userId(), m.nickname(), m.skills().get(r.skillId())))
                .sorted(Comparator.comparingInt(BalanceResponse.CoveredBy::level).reversed())
                .toList();
        int teamMax = coveredBy.isEmpty() ? 0 : coveredBy.get(0).level();
        // fulfillment = 100 × min(1, teamMax / required). 표시만 정수(HALF_UP), 2/3 = 66.67 → 67
        int fulfillment = Score.of(100L * Math.min(teamMax, r.requiredLevel()), r.requiredLevel()).display();
        String status = fulfillment >= 100 ? "FULFILLED" : teamMax == 0 ? "MISSING" : "PARTIAL";
        int weight = r.mandatory() ? weights.skillWeight().mandatory() : weights.skillWeight().preferred();
        return new BalanceResponse.SkillRow(r.skillId(), snap.nameOf(r.skillId()),
                ApplicantQueryService.importance(r.mandatory()), weight, r.requiredLevel(),
                teamMax, fulfillment, status, coveredBy);
    }

    /**
     * 부족 제안 문구 최대 3개. 우선순위: 필수 MISSING → 필수 PARTIAL → 남은 역할 → 우대 MISSING → 우대 PARTIAL.
     * 같은 묶음 안에서는 skills 정렬 순서(이미 부족한 것 먼저)를 따른다. 하나도 없으면 ALL_COVERED 하나.
     */
    static List<BalanceResponse.Suggestion> suggestions(List<BalanceResponse.SkillRow> skills,
                                                        List<BalanceResponse.RoleRow> roles) {
        List<BalanceResponse.Suggestion> out = new ArrayList<>();
        addSkills(out, skills, "REQUIRED", "MISSING");
        addSkills(out, skills, "REQUIRED", "PARTIAL");
        roles.stream().filter(r -> r.remaining() > 0).forEach(r -> out.add(new BalanceResponse.Suggestion(
                "ROLE_OPEN", r.roleId(), r.name() + " 자리가 " + r.remaining() + "개 남았어요.")));
        addSkills(out, skills, "PREFERRED", "MISSING");
        addSkills(out, skills, "PREFERRED", "PARTIAL");
        if (out.isEmpty()) {
            return List.of(new BalanceResponse.Suggestion("ALL_COVERED", null, "요구 기술과 모집 역할을 모두 채운 팀이에요."));
        }
        return out.subList(0, Math.min(MAX_SUGGESTIONS, out.size()));
    }

    private static void addSkills(List<BalanceResponse.Suggestion> out, List<BalanceResponse.SkillRow> skills,
                                  String importance, String status) {
        String label = "REQUIRED".equals(importance) ? "필수" : "우대";
        skills.stream()
                .filter(s -> s.importance().equals(importance) && s.status().equals(status))
                .forEach(s -> out.add("MISSING".equals(status)
                        ? new BalanceResponse.Suggestion("SKILL_MISSING", s.skillId(),
                                label + " 기술 " + s.name() + " 보유자가 팀에 없어요. 레벨 " + s.requiredLevel() + " 이상 지원자를 먼저 검토해 보세요.")
                        : new BalanceResponse.Suggestion("SKILL_PARTIAL", s.skillId(),
                                label + " 기술 " + s.name() + " 레벨이 부족해요 (팀 " + s.teamMaxLevel() + " / 요구 " + s.requiredLevel() + ").")));
    }
}
