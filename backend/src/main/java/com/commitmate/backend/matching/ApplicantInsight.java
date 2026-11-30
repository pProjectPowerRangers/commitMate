package com.commitmate.backend.matching;

import java.util.List;

/**
 * 지원자 한 명을 팀과 비교한 결과. 지원자 목록 카드(배지·추천 이유)와 상세 화면(기술별 막대)에 쓴다.
 *
 * @param skills  프로젝트 요구 기술별 비교. 정렬: 필수 먼저 → 팀이 부족한 것 먼저 → 이름
 * @param badges  카드 배지 (없으면 빈 목록)
 * @param reasons 추천 이유 전부, 중요한 순. 목록 카드에서 몇 개 보여줄지는 API(C-4)에서 자른다
 */
public record ApplicantInsight(List<SkillComparison> skills, List<ApplicantBadge> badges, List<Reason> reasons) {

    public ApplicantInsight {
        skills = List.copyOf(skills);
        badges = List.copyOf(badges);
        reasons = List.copyOf(reasons);
    }

    /**
     * 요구 기술 1개에 대한 지원자 vs 팀.
     *
     * @param applicantLevel 지원자 레벨, 없으면 0
     * @param teamMaxLevel   지금 팀(승인된 팀원) 최고 레벨, 없으면 0
     * @param effect         3색 막대 색 ({@link SkillEffect})
     */
    public record SkillComparison(long skillId, String name, boolean mandatory, int requiredLevel,
                                  int applicantLevel, int teamMaxLevel, SkillEffect effect) {}
}
