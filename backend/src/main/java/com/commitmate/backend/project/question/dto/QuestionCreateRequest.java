package com.commitmate.backend.project.question.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 질문 남기기 요청. 검사에 걸리면 공통 핸들러가 400 COMMON_001로 응답한다 */
public record QuestionCreateRequest(
        @NotBlank(message = "질문을 입력해 주세요")
        @Size(max = 300, message = "질문은 300자 이내로 입력해 주세요")
        String content
) {
}
