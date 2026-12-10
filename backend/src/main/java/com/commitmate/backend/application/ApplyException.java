package com.commitmate.backend.application;

import com.commitmate.backend.global.exception.BusinessException;

/**
 * 지원 영역의 비즈니스 예외. B-1의 ProjectException과 같은 모양.
 * 공통 BusinessException 상속 → GlobalExceptionHandler(#62)가 { code, message }로 응답한다.
 * (errorCode 필드와 getErrorCode()는 부모 BusinessException에 있음)
 */
public class ApplyException extends BusinessException {     // BusinessException의 한 종류로 만들면 공통 핸들러의 @ExceptionHandler(BusinessException.class)가 받아 준다.
                                                            // (예전처럼 RuntimeException이면 공통 핸들러가 몰라서 500이 났음 → 그래서 지원 전용 핸들러가 따로 있었음)
    public ApplyException(ApplyErrorCode errorCode) {
        super(errorCode);  // 기본 메시지 사용
    }

    /** 같은 코드지만 메시지를 상황에 맞게 바꿀 때 (예: "지금 501자") */
    public ApplyException(ApplyErrorCode errorCode, String message) {
        super(errorCode, message);     // 상황에 맞게 바꾼 메시지
    }
}
