package com.commitmate.backend.payment.dto;

import com.commitmate.backend.payment.Payment;
import com.commitmate.backend.payment.PaymentStatus;

import java.time.LocalDateTime;

public record PaymentConfirmResponse(
        String orderId,
        PaymentStatus status,
        int amount,
        Long projectId,
        LocalDateTime boostedUntil // 결과 화면에 "OO까지 상단 노출" 표시용
) {
    public static PaymentConfirmResponse of(Payment payment, LocalDateTime boostedUntil) {
        return new PaymentConfirmResponse(payment.getOrderId(), payment.getStatus(),
                payment.getAmount(), payment.getProjectId(), boostedUntil);
    }
}