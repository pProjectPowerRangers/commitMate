package com.commitmate.backend.payment.toss;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// 토스 실패 응답 모양: { "code": "...", "message": "..." }
@JsonIgnoreProperties(ignoreUnknown = true)
public record TossErrorResponse(
        String code,
        String message
) {
}