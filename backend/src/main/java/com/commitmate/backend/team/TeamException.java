package com.commitmate.backend.team;

import lombok.Getter;

/**
 * 팀 영역의 비즈니스 예외.
 * TODO(A 공통 예외 머지 후): 현서의 공통 BusinessException을 상속하도록 바꾼다
 */
@Getter
public class TeamException extends RuntimeException {

    private final TeamErrorCode errorCode;

    public TeamException(TeamErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }
}
