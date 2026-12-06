package com.commitmate.backend.global.exception;

public class BusinessException extends RuntimeException{
    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode){
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    /**
     * 같은 에러 코드지만 메시지를 상황에 맞게 바꿀 때.
     * 예) new ApplyException(INVALID_MOTIVATION, "지원 동기는 500자 이내로 입력해 주세요 (지금 501자)")
     */
    public BusinessException(ErrorCode errorCode, String message) {
        super(message); // 바꾼 메시지
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode(){
        return errorCode;
    }
}
