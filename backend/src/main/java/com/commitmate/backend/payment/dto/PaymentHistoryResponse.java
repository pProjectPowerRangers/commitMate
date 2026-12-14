package com.commitmate.backend.payment.dto;

import com.commitmate.backend.payment.Payment;
import com.commitmate.backend.payment.PaymentStatus;

import java.time.LocalDateTime;

public record PaymentHistoryResponse(
        String orderId,
        Long projectId,
        String projectTitle,
        int amount,
        PaymentStatus status,
        LocalDateTime approvedAt, // DONE일 때만 값이 있다
        LocalDateTime createdAt
) {
    public static PaymentHistoryResponse of(Payment payment, String projectTitle) {
        return new PaymentHistoryResponse(payment.getOrderId(), payment.getProjectId(), projectTitle,
                payment.getAmount(), payment.getStatus(), payment.getApprovedAt(), payment.getCreatedAt());
    }
}