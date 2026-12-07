package com.commitmate.backend.auth;

import com.commitmate.backend.global.exception.BusinessException;

public class AuthException extends BusinessException {
    public AuthException(AuthErrorCode errorCode) {
        super(errorCode);
    }
}
