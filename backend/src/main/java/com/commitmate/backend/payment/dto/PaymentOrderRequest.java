package com.commitmate.backend.payment.dto;

import jakarta.validation.constraints.NotNull;


public record PaymentOrderRequest(
        @NotNull Long projectId
) {
}