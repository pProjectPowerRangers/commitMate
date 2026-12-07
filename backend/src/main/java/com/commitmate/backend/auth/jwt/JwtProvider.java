package com.commitmate.backend.auth.jwt;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * JWT 출입증을 발급하고 검사하는 도구
 * 토큰 안에는 "몇 번 회원인지"와 "언제까지 유효한지"만 넣는다. (비밀정보 X)
 */

@Component
public class JwtProvider {

    private final SecretKey key;
    private final long accessTokenValidityMs;

    public JwtProvider(@Value("${jwt.secret}") String secret,
                       @Value("${jwt.access-token-expiration-minutes}") long expirationMinutes) {
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        // HS256 방식은 키가 32바이트 이상이어야 안전
        if (keyBytes.length < 32) {
            throw new IllegalStateException("jwt.secret은 32바이트 이상이어야 합니다.");
        }
        this.key = Keys.hmacShaKeyFor(keyBytes);
        this.accessTokenValidityMs = expirationMinutes * 60 * 1000; // 분 → 밀리초
    }

    /** 로그인 성공 시 Access Token 만들기 */
    public String createAccessToken(Long userId) {
        Date now = new Date(); //현재 시각
        Date expiry = new Date(now.getTime() + accessTokenValidityMs);
        //토큰 만료 시각 계산

        return Jwts.builder()
                .subject(String.valueOf(userId)) // sub: 회원 번호 (문자열로 넣는 게 규칙)
                .issuedAt(now)                   // iat: 발급 시각
                .expiration(expiry)              // exp: 만료 시각
                .signWith(key)                   // 비밀 키로 도장 찍기
                .compact();                      // 최종 JWT 문자열 생성
    }

    /**
     * 토큰을 검사하고 회원 번호를 꺼낸다.
     */
    public Long getUserId(String token) {
        String subject = Jwts.parser()
                .verifyWith(key) // 이 키로 도장 확인
                .build()
                .parseSignedClaims(token) //검사 + 내용 꺼내기
                .getPayload()
                .getSubject();
        return Long.valueOf(subject);
    }
}
