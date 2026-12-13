package com.commitmate.backend.payment;

import com.commitmate.backend.global.exception.BusinessException;

public class PaymentException extends BusinessException {

    public PaymentException(PaymentErrorCode errorCode) {
        super(errorCode);
    }
    public PaymentException(PaymentErrorCode errorCode, String message) {
        super(errorCode, message);
    }
}