package com.commitmate.backend.user;

import com.commitmate.backend.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public  enum UserErrorCode implements ErrorCode {
    DUPLICATE_EMAIL("USER_001", HttpStatus.CONFLICT, "이미 가입된 이메일입니다.");
    // 프로필 PR에서 USER_NOT_FOUND 등을 여기에 추가할 예정

    private final String code;
    private final HttpStatus status;
    private final String message;

    UserErrorCode(String code, HttpStatus status, String message) {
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
