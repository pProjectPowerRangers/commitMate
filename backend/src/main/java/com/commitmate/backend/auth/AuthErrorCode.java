package com.commitmate.backend.auth;

import com.commitmate.backend.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/** 인증, 토큰 영역 에러 코드 (AUTH_xxx) */
public enum AuthErrorCode implements ErrorCode {
    // 토큰이 없거나, 가짜거나, 만료됨 -> 프론트 재발급 시도
    UNAUTHORIZED("AUTH_001", HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    // 이메일이 없을 때와 비밀번호가 틀렸을 때 일부러 같은 메시지 (어느 쪽인지 알려주면 가입된 이메일을 알아낼 수 있음)
    LOGIN_FAILED("AUTH_002", HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
    // 로그인은 했지만 권한이 없음
    FORBIDDEN("AUTH_003", HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),
    INVALID_REFRESH_TOKEN("AUTH_004", HttpStatus.UNAUTHORIZED, "로그인이 만료되었습니다. 다시 로그인해 주세요.");

    private final String code;
    private final HttpStatus status;
    private final String message;

    AuthErrorCode(String code, HttpStatus status, String message) {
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

