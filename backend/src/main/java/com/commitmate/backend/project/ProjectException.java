package com.commitmate.backend.project;

import com.commitmate.backend.global.exception.BusinessException;

/**
 * 프로젝트 영역의 비즈니스 예외.
 * 공통 BusinessException 상속 → GlobalExceptionHandler가 자동으로 처리
 * (errorCode 필드와 getErrorCode()는 부모 BusinessException에 있음)
 */
public class ProjectException extends BusinessException {

    public ProjectException(ProjectErrorCode errorCode) {
        super(errorCode);
    }
}
