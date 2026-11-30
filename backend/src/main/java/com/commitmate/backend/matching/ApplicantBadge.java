package com.commitmate.backend.matching;

/**
 * 지원자 카드 배지 (docs/api/applicants.md 1장).
 *
 * <ul>
 *   <li>{@link #MISSING_REQUIRED} "필수 기술 미보유": 지원자가 요구 레벨에 못 미치는 필수 기술이 있고, 팀도 그 기술이 아직 부족</li>
 *   <li>{@link #COVERED_BY_TEAM} "팀이 충족 중": 지원자가 못 미치는 필수 기술이 있지만 팀이 이미 전부 채움.
 *       MISSING_REQUIRED가 붙으면 같이 붙이지 않는다 (경고가 더 중요)</li>
 *   <li>{@link #ROLE_FULL} "정원 초과": 지원한 역할 자리가 이미 다 참. 점수는 그대로 계산한다</li>
 * </ul>
 */
public enum ApplicantBadge {
    MISSING_REQUIRED, COVERED_BY_TEAM, ROLE_FULL
}
