package com.commitmate.backend.project.question.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 팀장 답 달기 요청 */
public record AnswerRequest(
        @NotBlank(message = "답을 입력해 주세요")
        @Size(max = 300, message = "답은 300자 이내로 입력해 주세요")
        String answer
) {
}
