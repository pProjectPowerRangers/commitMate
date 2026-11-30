package com.commitmate.backend.matching;

/**
 * 지원자 카드 배지 (docs/api/applicants.md 1장 "배지").
 *
 * <ul>
 *   <li>{@link #COVERED_BY_TEAM} "팀이 충족 중": 지원자가 요구 레벨에 못 미치는 필수 기술이 있지만, 그 기술들을 팀이 이미 전부 채움.
 *       하나라도 팀도 부족한 기술이 있으면 안 붙는다 (그 기술은 카드의 "필수 미보유" 태그로 보임)</li>
 *   <li>{@link #ROLE_FULL} "정원 초과": 지원한 역할 자리가 이미 다 참. 점수는 그대로 계산한다</li>
 * </ul>
 *
 * <p>"필수 기술 미보유" 배지(MISSING_REQUIRED)는 11/28 결정으로 삭제. 카드 summary.requiredMissing 태그와 같은 말이 반복돼서.
 */
// 지원자 카드 배지. 판정은 InsightCalculator.badges().
// 필수 기술만 보고, MISSING_REQUIRED가 있으면 COVERED_BY_TEAM은 생략
public enum ApplicantBadge {
    COVERED_BY_TEAM, ROLE_FULL
}
