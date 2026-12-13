package com.commitmate.backend.payment;

public enum PaymentStatus {
    READY,        // 주문만 만든 상태 (결제창을 열기 전)
    IN_PROGRESS,  // 토스에 승인을 요청하는 중. 같은 주문으로 온 두 번째 승인 요청을 여기서 막는다
    DONE,
    FAILED,
    CANCELED
}