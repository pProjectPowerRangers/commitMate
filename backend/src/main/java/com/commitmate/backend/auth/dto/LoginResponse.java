package com.commitmate.backend.auth.dto;

/**
 * 로그인 응답 값.
 * { "accessToken": "eyJ...", "userId": 1, "name": "현서" }
 *
 * 프론트는 accessToken을 메모리에 들고 있다가, 이후 요청마다
 * Authorization: Bearer {accessToken} 헤더에 붙여 보낸다.
 * (Refresh Token은 다음 PR에서 httpOnly 쿠키로 따로 내려줄 예정)
 */

public record LoginResponse (String accessToken, Long userId, String name) {
}
