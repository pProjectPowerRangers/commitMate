package com.commitmate.backend.application;

import lombok.Getter;

/**
 * 지원 영역의 비즈니스 예외. B-1의 ProjectException과 같은 모양.
 * TODO(A 공통 예외 머지 후): 공통 BusinessException을 상속하도록 바꾼다.
 */
@Getter
public class ApplyException extends RuntimeException {

    private final ApplyErrorCode errorCode;

    public ApplyException(ApplyErrorCode errorCode) {
        super(errorCode.getMessage());  // 기본 메시지 사용
        this.errorCode = errorCode;
    }

    /** 같은 코드지만 메시지를 상황에 맞게 바꿀 때 (예: "지금 501자") */
    public ApplyException(ApplyErrorCode errorCode, String message) {
        super(message);     // 상황에 맞게 바꾼 메시지 
        this.errorCode = errorCode;
    }
}
