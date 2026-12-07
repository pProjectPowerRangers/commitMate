package com.commitmate.backend.auth.dto;

// 회원가입 응답 값 (비밀번호는 응답에 넣지 않음)
public record SignupResponse(Long userId, String email, String name) {
}
