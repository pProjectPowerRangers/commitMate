package com.commitmate.backend.project;

import lombok.Getter;

/**
 * 프로젝트 영역의 비즈니스 예외.
 * TODO(A 공통 예외 머지 후): 현서의 공통 BusinessException을 상속하도록 바꾸고 ProjectExceptionHandler는 삭제
 */
@Getter
public class ProjectException extends RuntimeException {

    private final ProjectErrorCode errorCode;

    public ProjectException(ProjectErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }
}
