package com.commitmate.backend.matching;

import java.util.List;

/**
 * 지원자 한 명을 팀과 비교한 결과. 로직 없는 불변 상자, {@link InsightCalculator}가 만든다.
 * 필드는 docs/api/applicants.md 와 1:1.
 *
 * @param summary     목록 카드 태그 (필수 보유 · 시간대 일치 · 필수 미보유)
 * @param badges      목록 카드 배지 (없으면 빈 목록)
 * @param skills      상세: 요구 기술별 비교 (3색 막대). 정렬 = 필수 먼저 → 팀이 부족한 것 먼저 → 이름
 * @param extraSkills 상세: 프로젝트가 요구하지 않은 지원자 보유 기술. 표시만, 점수 미반영. 레벨 높은 순 → 이름
 * @param reasons     상세: 추천 이유 전부, 중요한 순
 */
public record ApplicantInsight(Summary summary, List<ApplicantBadge> badges, List<SkillComparison> skills,
                               List<ExtraSkill> extraSkills, List<Reason> reasons) {

    public ApplicantInsight {
        badges = List.copyOf(badges);
        skills = List.copyOf(skills);
        extraSkills = List.copyOf(extraSkills);
        reasons = List.copyOf(reasons);
    }

    /**
     * 요구 기술 1개에 대한 지원자 vs 팀 (명세 skills[]).
     *
     * @param applicantLevel 지원자 레벨, 없으면 0
     * @param teamMaxLevel   지금 팀(승인된 팀원, 지원자 제외) 최고 레벨, 없으면 0
     * @param effect         3색 막대 색 ({@link SkillEffect}). 지원서가 PENDING이 아니면 API(C-4)에서 null로 내보낸다
     */
    public record SkillComparison(long skillId, String name, boolean mandatory, int requiredLevel,
                                  int applicantLevel, int teamMaxLevel, SkillEffect effect) {}

    /**
     * 목록 카드 태그 (명세 summary). 순서는 skills와 같은 기술 정렬.
     *
     * @param requiredHave    필수 기술 중 지원자 레벨 ≥ 요구 레벨
     * @param requiredMissing 필수 기술 중 지원자 레벨 < 요구 레벨 (미보유 포함), 기술 이름
     * @param slotMatch       선호 시간대가 프로젝트와 하나라도 겹치면 true (주당 시간은 안 봄)
     */
    public record Summary(List<Have> requiredHave, List<String> requiredMissing, boolean slotMatch) {
        public Summary {
            requiredHave = List.copyOf(requiredHave);
            requiredMissing = List.copyOf(requiredMissing);
        }
    }

    /** @param fills 이 기술의 effect가 FILLS면 true → 화면 볼드 */
    public record Have(String name, boolean fills) {}

    /** 요구 기술이 아닌 지원자 보유 기술 (명세 extraSkills[]) */
    public record ExtraSkill(long skillId, String name, int level) {}
}

/**
 * 내 이해를 돕기 위한 구조 정리
 * MatchingService.insight(...)        ← (나중에 C-4 지원자 API가 부를 입구)
 *    └ InsightCalculator.analyze(...)   ← 계산
 *         └ new ApplicantInsight(skills, badges, reasons)   ← 결과 상자 만들어서 돌려줌
 */