package com.commitmate.backend.auth.jwt;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * JwtProvider 단위 테스트. 스프링 없이 new로 직접 만들어서 빠르게 돈다.
 */
@DisplayName("JWT 발급·검사")
class JwtProviderTest {

    // 테스트용 키 (32바이트 이상)
    static final String SECRET = "test-secret-key-must-be-at-least-32-bytes!!";

    @Test
    @DisplayName("발급한 토큰에서 회원 번호를 다시 꺼낼 수 있다")
    void createAndRead() {
        JwtProvider provider = new JwtProvider(SECRET, 30);

        String token = provider.createAccessToken(7L);

        assertThat(provider.getUserId(token)).isEqualTo(7L);
    }

    @Test
    @DisplayName("만료된 토큰은 ExpiredJwtException")
    void expired() {
        // 유효 시간 -1분 = 만들자마자 이미 1분 전에 만료된 토큰
        JwtProvider provider = new JwtProvider(SECRET, -1);
        String token = provider.createAccessToken(7L);

        // () -> ... : "이 코드를 실행하면 예외가 나야 한다"
        assertThatThrownBy(() -> provider.getUserId(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    @DisplayName("다른 키로 만든 토큰(위조)은 JwtException")
    void forged() {
        JwtProvider provider = new JwtProvider(SECRET, 30);
        JwtProvider attacker = new JwtProvider("another-secret-key-also-at-least-32-bytes!!", 30);
        String forgedToken = attacker.createAccessToken(7L); // 다른 도장으로 찍은 출입증

        assertThatThrownBy(() -> provider.getUserId(forgedToken))
                .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("비밀 키가 32바이트보다 짧으면 만들 때 바로 실패 (서버 시작 실패)")
    void shortSecret() {
        assertThatThrownBy(() -> new JwtProvider("short", 30))
                .isInstanceOf(IllegalStateException.class);
    }
}