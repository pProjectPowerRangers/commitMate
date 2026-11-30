package com.commitmate.backend.matching;

import java.util.*;

/**
 * 지원자 배지·추천 이유·기술별 효과 계산기 (C-1 완료 기준 "추천 이유·배지 생성"). 순수 자바, DB 없음.
 *
 * <p>입력은 {@link CoverageCalculator}와 같다: 요구 기술, 팀원(승인된 사람, 팀장 포함) 기술 맵, 지원자 기술 맵.
 * 여기에 화면용 기술 이름, 시간·관심 분야 정보, 역할 정원 여부를 더 받는다.
 *
 * <p>추천 이유 순서 = 팀장에게 중요한 순: 필수 충족 → 필수 보강 → 우대 충족 → 우대 보강 → 시간 → 관심 분야.
 * 같은 종류의 기술은 한 이유로 묶는다 (예: "우대 기술 충족: Docker·AWS").
 */
public class InsightCalculator {

    /**
     * @param reqs           요구 기술 (1개 이상)
     * @param members        승인된 팀원 기술 맵들 (팀장 포함)
     * @param applicant      지원자 기술 맵 (미보유 기술은 없음)
     * @param skillNames     기술 id → 화면 이름. 없으면 "#id"
     * @param project        프로젝트 기대 시간 H + 시간대
     * @param user           지원자 가능 시간 h + 시간대 (미입력이면 weeklyHours null)
     * @param projectField   프로젝트 분야. TODO(ProjectField): enum 전환 (이슈 #3)
     * @param interests      지원자 관심 분야
     * @param roleFull       지원한 역할 정원이 이미 다 찼는지
     */
    public ApplicantInsight analyze(List<SkillRequirement> reqs, List<Map<Long, Integer>> members,
                                    Map<Long, Integer> applicant, Map<Long, String> skillNames,
                                    Availability project, Availability user,
                                    String projectField, Set<String> interests, boolean roleFull) {
        if (reqs == null || reqs.isEmpty()) throw new IllegalArgumentException("at least one skill requirement");
        members.forEach(Levels::checkAll);
        Levels.checkAll(applicant);
        Map<Long, String> names = skillNames == null ? Map.of() : skillNames;

        List<ApplicantInsight.SkillComparison> skills = new ArrayList<>();
        for (SkillRequirement r : reqs) {
            int teamMax = members.stream().mapToInt(m -> m.getOrDefault(r.skillId(), 0)).max().orElse(0);
            int mine = applicant.getOrDefault(r.skillId(), 0);
            skills.add(new ApplicantInsight.SkillComparison(r.skillId(), names.getOrDefault(r.skillId(), "#" + r.skillId()),
                    r.mandatory(), r.requiredLevel(), mine, teamMax, SkillEffect.of(r.requiredLevel(), teamMax, mine)));
        }
        skills.sort(SKILL_ORDER);

        return new ApplicantInsight(skills, badges(skills, roleFull),
                reasons(skills, project, user, projectField, interests));
    }

    /** 필수 먼저 → 팀 충족도(teamMax / r, 최대 1) 낮은 것 먼저 → 이름. balance API와 같은 순서 */
    static final Comparator<ApplicantInsight.SkillComparison> SKILL_ORDER =
            Comparator.comparing((ApplicantInsight.SkillComparison s) -> !s.mandatory())
                    .thenComparingDouble(s -> Math.min(1.0, (double) s.teamMaxLevel() / s.requiredLevel()))
                    .thenComparing(ApplicantInsight.SkillComparison::name);

    private List<ApplicantBadge> badges(List<ApplicantInsight.SkillComparison> skills, boolean roleFull) {
        List<ApplicantBadge> out = new ArrayList<>();
        boolean missing = false, coveredByTeam = false;
        for (var s : skills) {
            if (!s.mandatory() || s.applicantLevel() >= s.requiredLevel()) continue;
            if (s.teamMaxLevel() >= s.requiredLevel()) coveredByTeam = true;
            else missing = true;
        }
        if (missing) out.add(ApplicantBadge.MISSING_REQUIRED);
        else if (coveredByTeam) out.add(ApplicantBadge.COVERED_BY_TEAM);
        if (roleFull) out.add(ApplicantBadge.ROLE_FULL);
        return out;
    }

    private List<Reason> reasons(List<ApplicantInsight.SkillComparison> skills, Availability project, Availability user,
                                 String projectField, Set<String> interests) {
        Map<Reason.Type, List<String>> bySkill = new EnumMap<>(Reason.Type.class);
        for (var s : skills) {
            if (s.effect() != SkillEffect.FILLS) continue;
            boolean reaches = s.applicantLevel() >= s.requiredLevel();
            Reason.Type t = s.mandatory()
                    ? (reaches ? Reason.Type.REQUIRED_FILLED : Reason.Type.REQUIRED_RAISED)
                    : (reaches ? Reason.Type.PREFERRED_FILLED : Reason.Type.PREFERRED_RAISED);
            bySkill.computeIfAbsent(t, k -> new ArrayList<>()).add(s.name());
        }
        List<Reason> out = new ArrayList<>();
        bySkill.forEach((t, names) -> out.add(new Reason(t, names))); // EnumMap → 선언 순서 = 중요한 순

        if (project != null && user != null && timeFits(project, user)) out.add(new Reason(Reason.Type.TIME_FIT, List.of()));
        if (projectField != null && interests != null && interests.contains(projectField))
            out.add(new Reason(Reason.Type.INTEREST_MATCH, List.of()));
        return out;
    }

    /** 주당 시간 h ≥ H 이고 시간대가 하나 이상 겹치면 true */
    private static boolean timeFits(Availability project, Availability user) {
        Integer H = project.weeklyHours(), h = user.weeklyHours();
        if (H == null || h == null || h < H) return false;
        return user.slots().stream().anyMatch(project.slots()::contains);
    }
}
