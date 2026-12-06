package com.commitmate.backend.global.exception;

/** 공통 에러 응답 형식 (상세 설계 2장). 예: { "code": "AUTH_001", "message": "로그인이 필요합니다." } */
public record ErrorResponse(String code, String message) {
}
