package com.commitmate.backend.application.manage.assistant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/projects/{projectId}/assistant 요청 */
public record AssistantQuestion(
        @NotBlank
        @Size(min = 2, max = 200, message = "질문을 2자 이상 200자 이내로 적어 주세요.")
        String question
) {
}
