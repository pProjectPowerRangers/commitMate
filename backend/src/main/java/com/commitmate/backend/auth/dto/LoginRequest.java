package com.commitmate.backend.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 로그인 요청 값. { "email": "a@b.com", "password": "abcd1234" }
 * 형식 검사(@Email, 8~20자)는 일부러 안 한다 → 틀리면 어차피 "이메일 또는 비밀번호가 올바르지 않습니다"
 */

public record LoginRequest (

    @NotBlank(message = "이메일을 입력해 주세요")
    String email,

    @NotBlank(message = "비밀번호를 입력해 주세요")
    String password
){}