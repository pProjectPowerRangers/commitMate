package com.commitmate.backend.payment.toss;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true) // 여기 없는 칸이 와도 에러 내지 않게
public record TossConfirmResponse(
        String paymentKey,
        String orderId,
        String status,
        int totalAmount,
        String approvedAt // 예: "2026-12-14T15:30:00+09:00"
) {
}