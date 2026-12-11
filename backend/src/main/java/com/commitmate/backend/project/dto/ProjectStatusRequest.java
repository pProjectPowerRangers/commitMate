package com.commitmate.backend.project.dto;

import com.commitmate.backend.project.ProjectStatus;
import jakarta.validation.constraints.NotNull;

/**
 * PATCH /api/projects/{id}/status 요청 (B-6).
 * 바꿀 수 있는 값: CLOSED(마감) · IN_PROGRESS(시작) · COMPLETED(완료). RECRUITING으로 되돌리기는 409 PROJECT_014.
 */
public record ProjectStatusRequest(
        @NotNull ProjectStatus status
) {
}
