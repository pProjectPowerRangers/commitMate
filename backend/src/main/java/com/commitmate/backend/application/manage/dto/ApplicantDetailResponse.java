package com.commitmate.backend.application.manage.dto;

import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.matching.ApplicantBadge;
import com.commitmate.backend.matching.SkillEffect;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * GET /api/projects/{projectId}/applicants/{applicationId} 응답 (docs/api/applicants.md 2절, mock/applicant-detail-sample.json).
 * 목록 카드의 필드 + 동기, 점수 내역, 커버리지 전/후, 기술별 3색 막대, 추천 이유 문장.
 */
public record ApplicantDetailResponse(
        Long applicationId,
        Applicant applicant,
        Role role,
        ApplicationStatus status,
        OffsetDateTime appliedAt,
        String motivation,
        int matchScore,
        Scores scores,
        Integer contribution,               // 팀 100이거나 PENDING이 아니면 null
        Coverage coverage,                  // PENDING이 아니면 null
        List<SkillRow> skills,
        List<ExtraSkill> extraSkills,
        ApplicantListResponse.Summary summary,
        List<String> reasons,
        List<ApplicantBadge> badges
) {

    /** temperature = 협업 온도(B-8, 0~99℃). 사용자 정보가 없으면 null */
    public record Applicant(Long userId, String nickname, Double temperature) {}

    /** remaining = 그 역할 남은 자리 */
    public record Role(Long roleId, String code, String name, int remaining) {}

    /** 매칭 점수 내역 (모두 0~100). 합친 값은 최상위 matchScore */
    public record Scores(int skill, int interest, int availability) {}

    /** 지금 팀 커버리지 → 이 사람이 합류하면 */
    public record Coverage(int before, int after) {}

    /**
     * 요구 기술 한 줄. importance = REQUIRED·PREFERRED.
     * effect = 3색 역량 막대 색 (FILLS·ALREADY_COVERED·NO_GAIN), PENDING이 아니면 null
     */
    public record SkillRow(Long skillId, String name, String importance, int requiredLevel,
                           int applicantLevel, int teamMaxLevel, SkillEffect effect) {}

    /** 프로젝트가 요구하지 않은 보유 기술. 표시만, 점수 미반영 */
    public record ExtraSkill(Long skillId, String name, int level) {}
}
