package com.commitmate.backend.team;

import com.commitmate.backend.global.exception.BusinessException;

public class TeamException extends BusinessException {

    public TeamException(TeamErrorCode errorCode) {
        super(errorCode);
    }
}