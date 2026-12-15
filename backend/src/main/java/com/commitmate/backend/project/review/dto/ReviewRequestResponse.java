package com.commitmate.backend.project.review.dto;

import java.time.OffsetDateTime;

/**
 * 마이페이지 "평가할 팀원" 한 줄 (GET /api/users/me/review-requests).
 * 평가 기간 안이고 아직 평가하지 않은 팀원이 1명 이상 남은 완료 프로젝트만 나온다.
 *
 * @param remaining 지금 평가할 수 있는데 아직 안 한 팀원 수
 */
public record ReviewRequestResponse(
        Long projectId,
        String projectTitle,
        OffsetDateTime reviewDeadline,
        int remaining
) {
}
