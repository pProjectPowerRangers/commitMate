package com.commitmate.backend.payment.dto;

import jakarta.validation.constraints.NotBlank;

public record PaymentFailRequest(
        @NotBlank String orderId,
        String code
) {
}
