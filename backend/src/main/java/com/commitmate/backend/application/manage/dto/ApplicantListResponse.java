package com.commitmate.backend.application.manage.dto;

import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.matching.ApplicantBadge;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * GET /api/projects/{projectId}/applicants 응답 (docs/api/applicants.md 1절, mock/applicants-sample.json).
 * 숫자는 화면 표시용 정수(HALF_UP). 정렬은 서버가 반올림 전 값으로 끝내서 내려준다.
 *
 * @param sort   실제 적용된 정렬 (contribution·match·date)
 * @param status 실제 적용된 상태 필터
 */
public record ApplicantListResponse(
        Long projectId,
        String sort,
        ApplicationStatus status,
        TeamCoverage teamCoverage,
        List<Card> applicants
) {

    /** 현재 팀 커버리지. fullyCovered는 반올림 전 정확한 값이 100일 때만 true */
    public record TeamCoverage(int score, boolean fullyCovered) {}

    /** 지원자 카드 한 장 */
    public record Card(
            Long applicationId,
            Applicant applicant,
            Role role,
            ApplicationStatus status,
            OffsetDateTime appliedAt,       // "2026-11-30T14:10:00+09:00" 처럼 시간대까지 붙여서 내려감
            int matchScore,
            Integer contribution,           // 팀 커버리지 100이거나 PENDING이 아니면 null → int가 아니라 Integer
            Summary summary,
            List<ApplicantBadge> badges
    ) {}

    /**
     * 지원자. nickname은 A의 User.name (닉네임 필드가 따로 생기면 바꿈).
     * temperature = 협업 온도(B-8, 0~99℃). 표시만 하고 매칭 점수엔 안 넣는다. 사용자 정보가 없으면 null
     * reviewCount = 받은 평가 수. 온도와 함께 보여 준다(사용자 테스트 반영). 사용자 정보가 없으면 null
     */
    public record Applicant(Long userId, String nickname, Double temperature, Integer reviewCount,
                            Integer weeklyHours) {}   // weeklyHours = 주당 가능 시간(사용자 테스트 반영). 프로필을 안 채웠으면 null

    /** 지원한 역할. code = BACKEND 같은 enum 값, name = 화면용 한국어 */
    public record Role(Long roleId, String code, String name) {}

    /**
     * 카드의 기술 요약 태그 3칸.
     * requiredHave: 필수 기술 중 요구 레벨 이상 (fills=true면 이 사람이 팀의 빈칸을 채움 → 볼드)
     * requiredMissing: 필수 기술 중 요구 레벨 미만 (미보유 포함)
     * slotMatch: 선호 시간대가 하나라도 겹침
     */
    public record Summary(List<Have> requiredHave, List<String> requiredMissing, boolean slotMatch) {}

    public record Have(String name, boolean fills) {}
}
