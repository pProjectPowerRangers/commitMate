package com.commitmate.backend.ai.draft;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/ai/project-draft 요청. 최대 길이는 공고 소개 칸(ProjectCreateRequest.description)과 같다 */
public record ProjectDraftRequest(
        @NotBlank
        @Size(min = 10, max = 2000, message = "소개를 10자 이상 2000자 이내로 적어 주세요.")
        String description
) {
}
