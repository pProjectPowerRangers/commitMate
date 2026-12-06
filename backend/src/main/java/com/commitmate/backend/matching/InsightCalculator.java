package com.commitmate.backend.matching;

import java.util.*;

/**
 * 지원자 카드 태그·배지, 상세 화면 3색 효과·추가 기술·추천 이유 계산기 (C-1 "추천 이유·배지 생성"). 순수 자바, DB 없음.
 *
 * <p>순서: ① 요구 기술마다 비교표(skills)를 만들고 → ② 그 표를 재료로 summary·badges·reasons를 만든다.
 * 레벨은 ①에서 한 번만 계산한다.
 */
public class InsightCalculator {

    /**
     * 지원자 1명을 팀과 비교해서 기술별 3색 효과·배지·추천 이유를 만든다.
     *
     * <p>입력은 3묶음
     * <ul>
     *   <li>기술: reqs, members, applicant, skillNames</li>
     *   <li>시간·분야: project, user, projectFields, interests</li>
     *   <li>역할: roleFull</li>
     * </ul>
     *
     * @param reqs         프로젝트 요구 기술 (1개 이상, 없으면 예외)
     * @param members      승인된 팀원(팀장 포함) 기술 맵 목록. 기술 id → 레벨 1~4
     * @param applicant    지원자 기술 맵. 없는 기술은 넣지 않음 (= 0레벨)
     * @param skillNames   기술 id → 화면 이름. 없으면 "#id"로 표시
     * @param project      프로젝트 1인당 기대 시간 H + 시간대
     * @param user         지원자 가능 시간 h + 시간대 (미입력이면 weeklyHours null)
     * @param projectFields 프로젝트 분야 1~3개. TODO(ProjectField): enum 전환 (이슈 #3)
     * @param interests    지원자 관심 분야. 프로젝트 분야와 하나라도 겹치면 INTEREST_MATCH 이유
     * @param roleFull     지원한 역할 정원이 이미 찼는지 → true면 ROLE_FULL 배지
     * @return 기술별 비교표 + 배지 + 추천 이유 (ApplicantInsight)
     * @throws IllegalArgumentException 요구 기술이 없거나 레벨이 1~4 밖일 때
     */
    // 입구. 기술별 비교표를 만들고, 배지·이유는 아래 메서드에 맡김.
    public ApplicantInsight analyze(List<SkillRequirement> reqs, List<Map<Long, Integer>> members,
                                    Map<Long, Integer> applicant, Map<Long, String> skillNames,
                                    Availability project, Availability user,
                                    Set<String> projectFields, Set<String> interests, boolean roleFull) {   // 프로젝트 분야 1~3개라 Set
        if (reqs == null || reqs.isEmpty()) throw new IllegalArgumentException("at least one skill requirement");
        members.forEach(Levels::checkAll);
        Levels.checkAll(applicant);
        Map<Long, String> names = skillNames == null ? Map.of() : skillNames;

        // ① 요구 기술마다 한 줄: 지원자 레벨, 팀 최고 레벨, 3색 효과
        List<ApplicantInsight.SkillComparison> skills = new ArrayList<>();
        for (SkillRequirement r : reqs) {   // 기술: reqs 요구 기술 / members 팀원들 기술 맵 / applicant 지원자 기술 맵 / skillNames id→이름
            int teamMax = members.stream().mapToInt(m -> m.getOrDefault(r.skillId(), 0)).max().orElse(0);
            int mine = applicant.getOrDefault(r.skillId(), 0);
            skills.add(new ApplicantInsight.SkillComparison(r.skillId(), nameOf(names, r.skillId()),
                    r.mandatory(), r.requiredLevel(), mine, teamMax, SkillEffect.of(r.requiredLevel(), teamMax, mine)));
        }
        skills.sort(SKILL_ORDER);

        // ② 비교표를 재료로 나머지
        boolean slotMatch = project != null && user != null && overlaps(project, user);
        return new ApplicantInsight(summary(skills, slotMatch), badges(skills, roleFull), skills,
                extraSkills(reqs, applicant, names), reasons(skills, project, user, projectFields, interests));
    }

    /** 필수 먼저 → 팀 충족도(teamMax / r, 최대 1) 낮은 것 먼저 → 이름. balance API와 같은 순서 */
    static final Comparator<ApplicantInsight.SkillComparison> SKILL_ORDER =
            Comparator.comparing((ApplicantInsight.SkillComparison s) -> !s.mandatory())
                    .thenComparingDouble(s -> Math.min(1.0, (double) s.teamMaxLevel() / s.requiredLevel()))
                    .thenComparing(ApplicantInsight.SkillComparison::name);

    /** 목록 카드 태그: 필수 기술을 지원자가 요구 레벨 이상(보유) / 미만(미보유)으로 나눈다. 보유 중 FILLS는 볼드 */
    private ApplicantInsight.Summary summary(List<ApplicantInsight.SkillComparison> skills, boolean slotMatch) {
        List<ApplicantInsight.Have> have = new ArrayList<>();   // 가지고 있는 필수 기술
        List<String> missing = new ArrayList<>();               // 부족한 필수 기술
        for (var s : skills) {      // 앞서 만든 기술별 비교표를 한 줄씩 꺼냄
            if (!s.mandatory()) continue; // 우대 기술은 건너뜀 (카드에는 필수 기술만)
            // 지원자 레벨 >= 요구 레벨: have, 아니면: missing, have에 들어가는 두번째 값 = 이 기술이 팀에 없던걸 채워주는가 (FILLS)
            if (s.applicantLevel() >= s.requiredLevel()) have.add(new ApplicantInsight.Have(s.name(), s.effect() == SkillEffect.FILLS));
            else missing.add(s.name());
        }
        return new ApplicantInsight.Summary(have, missing, slotMatch);  // 두 목록&시간대 일치 여부를 돌려줌.
    }

    /**
     * 필수 기술 중 지원자가 요구 미만인 것만 본다. 그런 기술이 있고 전부 팀이 채우고 있으면 COVERED_BY_TEAM.
     * 하나라도 팀도 부족하면 배지 없음 (카드의 "필수 미보유" 태그로 보임). 정원이 찼으면 ROLE_FULL 추가
     */
    private List<ApplicantBadge> badges(List<ApplicantInsight.SkillComparison> skills, boolean roleFull) {
        List<ApplicantBadge> out = new ArrayList<>();
        boolean shortAny = false;       // 지원자가 부족한 필수 기술이 하나라도 있나?
        boolean teamCoversAll = true;   // 그 부족한 기술을 팀이 전부 채우고 있나? + shortAny가 true일 때만 의미 있음 (부족한 게 없으면 true로 남지만 배지는 안 붙음)
        for (var s : skills) {
            if (!s.mandatory() || s.applicantLevel() >= s.requiredLevel()) continue; // 우대거나 지원자가 이미 충족 → 배지와 무관 (부족한 필수 기술인 경우)
            shortAny = true;    // 부족한거 찾음
            if (s.teamMaxLevel() < s.requiredLevel()) teamCoversAll = false;    // 팀도 그거 충족 못시켜주면 false로
        }
        if (shortAny && teamCoversAll) out.add(ApplicantBadge.COVERED_BY_TEAM);
        if (roleFull) out.add(ApplicantBadge.ROLE_FULL);    // 정원초과
        return out;
    }

    /** 요구 기술이 아닌 지원자 보유 기술. 레벨 높은 순 → 이름 */
    private List<ApplicantInsight.ExtraSkill> extraSkills(List<SkillRequirement> reqs, Map<Long, Integer> applicant,
                                                         Map<Long, String> names) {
        Set<Long> required = new HashSet<>();
        reqs.forEach(r -> required.add(r.skillId()));   // 요구 기술 하나하나(r)에 대해 화살표 뒤를 실행하라는 뜻
        return applicant.entrySet().stream()
                .filter(e -> !required.contains(e.getKey()))    // 요구 기술에 없는 것만 남김
                .map(e -> new ApplicantInsight.ExtraSkill(e.getKey(), nameOf(names, e.getKey()), e.getValue()))
                .sorted(Comparator.comparingInt(ApplicantInsight.ExtraSkill::level).reversed()
                        .thenComparing(ApplicantInsight.ExtraSkill::name))      // 레벨 높은 순(reversed가 뒤집기), 같으면 이름순으로 정렬
                .toList();
    }

    /**
     * 상세 화면 추천 이유. FILLS인 기술만 이유로 (필수/우대 × 요구 이상/미만 → 4종류, 같은 종류는 묶음).
     * 그 뒤 시간·관심 분야가 맞으면 추가. EnumMap이라 Type 선언 순서 = 이유 순서
     */
    private List<Reason> reasons(List<ApplicantInsight.SkillComparison> skills, Availability project, Availability user,
                                 Set<String> projectFields, Set<String> interests) {
        Map<Reason.Type, List<String>> bySkill = new EnumMap<>(Reason.Type.class);  // EnumMap은 꺼낼 때 Type 선언 순서(필수 충족 → 필수 보강 → 우대 충족 → …)대로 나옴. 그래서 따로 정렬 필요 X.
        for (var s : skills) {
            if (s.effect() != SkillEffect.FILLS) continue;      // FILLS가 아니면 건너뛰고 다음 기술로
            boolean reaches = s.applicantLevel() >= s.requiredLevel();
            Reason.Type t = s.mandatory()
                    ? (reaches ? Reason.Type.REQUIRED_FILLED : Reason.Type.REQUIRED_RAISED)
                    : (reaches ? Reason.Type.PREFERRED_FILLED : Reason.Type.PREFERRED_RAISED);  // 4칸 표로 만듦 (필수/우대, 요구 레벨 도달/못미침(그래도 팀보단 높음))
            bySkill.computeIfAbsent(t, k -> new ArrayList<>()).add(s.name());
        }
        List<Reason> out = new ArrayList<>();
        bySkill.forEach((t, names) -> out.add(new Reason(t, names)));

        if (project != null && user != null && timeFits(project, user)) out.add(new Reason(Reason.Type.TIME_FIT, List.of()));
        // 관심 분야 점수가 0보다 크면(= 하나라도 겹치면) 이유로 보여줌. 몇 개 겹쳤는지는 점수(interest)에 이미 나옴
        if (projectFields != null && interests != null && projectFields.stream().anyMatch(interests::contains)) // 프로젝트 분야를 하나씩 꺼내 보다가 지원자 관심 분야에 하나라도 있으면 바로 true.
            out.add(new Reason(Reason.Type.INTEREST_MATCH, List.of()));     // true면 추천 이유 목록(out)에 "관심 분야가 프로젝트와 겹쳐요"를 추가
        return out;
    }

    /** 주당 시간 h ≥ H 이고 시간대가 하나 이상 겹칠 때만 true. 미입력이면 false */
    private static boolean timeFits(Availability project, Availability user) {
        Integer H = project.weeklyHours(), h = user.weeklyHours();
        if (H == null || h == null || h < H) return false;
        return overlaps(project, user);
    }

    /** 시간대가 하나라도 겹치나 (주당 시간은 안 봄) */
    private static boolean overlaps(Availability project, Availability user) {
        return user.slots().stream().anyMatch(project.slots()::contains);
    }

    private static String nameOf(Map<Long, String> names, long id) {
        return names.getOrDefault(id, "#" + id);
    }
}
