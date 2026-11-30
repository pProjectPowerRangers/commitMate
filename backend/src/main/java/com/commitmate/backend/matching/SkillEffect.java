package com.commitmate.backend.matching;

/**
 * 지원자 상세 화면의 기술별 3색 역량 막대 색. "이 사람이 들어오면 이 기술은 어떻게 되나"
 *
 * <p>판정 순서 (docs/api/applicants.md 2장)
 * <ol>
 *   <li>팀이 이미 요구 레벨 이상 (teamMax ≥ r) → {@link #ALREADY_COVERED}</li>
 *   <li>아니고, 지원자가 팀보다 높음 (applicant > teamMax) → {@link #FILLS} (팀 레벨이 올라감)</li>
 *   <li>그 외 → {@link #NO_GAIN} (팀도 부족한데 이 사람도 못 채움)</li>
 * </ol>
 * <p>예: 요구 2일 때 팀 3·지원자 4 → ALREADY_COVERED, 팀 0·지원자 2 → FILLS, 팀 1·지원자 1 → NO_GAIN
 */
public enum SkillEffect {
    FILLS, ALREADY_COVERED, NO_GAIN;

    static SkillEffect of(int requiredLevel, int teamMaxLevel, int applicantLevel) {
        if (teamMaxLevel >= requiredLevel) return ALREADY_COVERED;
        if (applicantLevel > teamMaxLevel) return FILLS;
        return NO_GAIN;
    }
}
