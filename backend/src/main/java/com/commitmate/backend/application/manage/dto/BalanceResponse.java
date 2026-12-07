package com.commitmate.backend.application.manage.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * GET /api/projects/{projectId}/balance 응답 (docs/api/balance.md 2절, mock/balance-sample.json).
 * 기준 팀원 = 승인된 팀원(팀장 포함). 검토 중 지원자는 계산에 넣지 않는다.
 *
 * @param coverage 요구 기술이 0개면 null (정상 등록에선 불가, 시드·옛 데이터 대비)
 */
public record BalanceResponse(
        Long projectId,
        Coverage coverage,
        List<SkillRow> skills,
        List<RoleRow> roles,
        List<Suggestion> suggestions,
        long pendingApplicantCount,
        OffsetDateTime calculatedAt
) {

    /** score = 표시값(정확한 값이 100 미만이면 최대 99), fullyCovered = 반올림 전 정확한 값이 100 */
    public record Coverage(int score, boolean fullyCovered) {}

    /**
     * 요구 기술별 충족 현황. 정렬: 필수 먼저 → 부족한 것 먼저 → 이름순.
     * fulfillment = 100 × min(1, teamMaxLevel / requiredLevel), status = FULFILLED(100)·PARTIAL(1~99)·MISSING(0)
     */
    public record SkillRow(Long skillId, String name, String importance, int weight, int requiredLevel,
                           int teamMaxLevel, int fulfillment, String status, List<CoveredBy> coveredBy) {}

    /** 이 기술을 가진 팀원 (레벨 높은 순) */
    public record CoveredBy(Long userId, String nickname, int level) {}

    /** 역할별 충원 현황 (등록 순). status = OPEN·FULL */
    public record RoleRow(Long roleId, String code, String name, int capacity, int filled, int remaining, String status) {}

    /**
     * 부족 제안 (최대 3개). type = SKILL_MISSING·SKILL_PARTIAL·ROLE_OPEN·ALL_COVERED,
     * targetId = skillId 또는 roleId (ALL_COVERED면 null), message = 화면에 그대로 표시
     */
    public record Suggestion(String type, Long targetId, String message) {}
}
