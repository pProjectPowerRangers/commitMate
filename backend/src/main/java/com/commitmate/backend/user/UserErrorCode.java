package com.commitmate.backend.user;

import com.commitmate.backend.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum UserErrorCode implements ErrorCode {
    DUPLICATE_EMAIL("USER_001", HttpStatus.CONFLICT, "이미 가입된 이메일입니다."), // 가입할 때 이메일 중복 → 409
    DUPLICATE_SKILL("USER_002", HttpStatus.BAD_REQUEST, "같은 기술을 두 번 등록할 수 없습니다."),// 같은 기술 두 번 → 400
    USER_NOT_FOUND("USER_003", HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다."), // 없는 회원 번호로 조회 → 404
    SKILL_NOT_FOUND("USER_004", HttpStatus.BAD_REQUEST, "없는 기술이 포함돼 있습니다."); // 마스터 목록에 없는 기술 번호 → 400 (사용자가 잘못 보낸 값)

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
