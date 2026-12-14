package com.commitmate.backend.payment.dto;

import com.commitmate.backend.payment.Payment;
import com.commitmate.backend.payment.PaymentPolicy;

// 프론트가 토스 결제창을 열 때 그대로 넘기는 값
public record PaymentOrderResponse(
        String orderId,
        String orderName,
        int amount
) {
    public static PaymentOrderResponse from(Payment payment) {
        return new PaymentOrderResponse(payment.getOrderId(), PaymentPolicy.BOOST_ORDER_NAME, payment.getAmount());
    }
}