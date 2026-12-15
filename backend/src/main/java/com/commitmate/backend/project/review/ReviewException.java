package com.commitmate.backend.project.review;

import com.commitmate.backend.global.exception.BusinessException;

/** 협업 온도·팀원 평가 예외. BusinessException이라 GlobalExceptionHandler가 { code, message }로 바꿔 준다 */
public class ReviewException extends BusinessException {

    public ReviewException(ReviewErrorCode errorCode) {
        super(errorCode);
    }
}
