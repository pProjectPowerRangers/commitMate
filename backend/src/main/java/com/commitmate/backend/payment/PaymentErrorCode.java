package com.commitmate.backend.payment;

import com.commitmate.backend.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum PaymentErrorCode implements ErrorCode {
    NOT_PROJECT_LEADER("PAY_001", HttpStatus.FORBIDDEN, "팀장만 상단 노출을 결제할 수 있습니다."),
    PAYMENT_NOT_FOUND("PAY_002", HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."),
    AMOUNT_MISMATCH("PAY_003", HttpStatus.BAD_REQUEST, "결제 금액이 주문 금액과 다릅니다."),
    ALREADY_PROCESSED("PAY_004", HttpStatus.CONFLICT, "이미 처리 중이거나 끝난 주문입니다."),
    NOT_RECRUITING("PAY_005", HttpStatus.CONFLICT, "모집 중인 공고만 상단 노출할 수 있습니다."),
    CONFIRM_REJECTED("PAY_006", HttpStatus.BAD_REQUEST, "결제 승인이 거절됐습니다."),
    TOSS_UNAVAILABLE("PAY_007", HttpStatus.BAD_GATEWAY, "결제사 응답을 받지 못했습니다. 잠시 후 결제 내역을 확인해 주세요."),
    NOT_ORDER_OWNER("PAY_008",HttpStatus.FORBIDDEN, "내가 만든 주문만 결제할 수 있습니다."),
    APPLY_FAILED("PAY_009", HttpStatus.INTERNAL_SERVER_ERROR, "상단 노출을 반영하지 못해 결제 취소를 요청했습니다. 결제 내역을 확인해 주세요.");

    private final String code;
    private final HttpStatus status;
    private final String message;

    PaymentErrorCode(String code, HttpStatus status, String message) {
        this.code = code;
        this.status = status;
        this.message = message;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public HttpStatus getStatus() {
        return status;
    }

    @Override
    public String getMessage() {
        return message;
    }
}