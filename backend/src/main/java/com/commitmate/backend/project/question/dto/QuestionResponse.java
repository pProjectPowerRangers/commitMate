package com.commitmate.backend.project.question.dto;

import java.time.OffsetDateTime;

/**
 * 질문 한 개. 시각은 다른 API처럼 "+09:00"까지 붙여서 내려간다.
 *
 * @param askerName  질문한 사람 이름 (탈퇴 등으로 없으면 null)
 * @param answer     팀장의 답, 아직이면 null
 * @param answeredAt 답한 시각, 아직이면 null
 */
public record QuestionResponse(
        Long questionId,
        String content,
        String askerName,
        OffsetDateTime createdAt,
        String answer,
        OffsetDateTime answeredAt
) {
}
