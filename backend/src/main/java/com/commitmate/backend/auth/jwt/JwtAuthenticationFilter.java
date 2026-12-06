package com.commitmate.backend.auth.jwt;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * 출입증 판독기 (모든 요청마다 한 번씩 실행됨)
 * 1) 헤더에서 "Authorization: Bearer {토큰}"을 꺼낸다
 * 2) 토큰이 진짜면 -> "이 요청은 N번 회원"이라고 SecurityContext에 기록
 * 3) 토큰이 없거나 가짜여도 여기서 막지 않음! -> 그냥 "로그인 안 한 사람"으로 다음 단계로 보냄
 *    막을지 말지는 SecurityConfig의 출입 규칙이 정함!
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtProvider jwtProvider;

    public JwtAuthenticationFilter(JwtProvider jwtProvider) {
        this. jwtProvider = jwtProvider;
    }

    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String token = resolveToken(request); //헤더에서 JWT 꺼냄

        if (token != null){ //토큰이 존재할 때만 JWT 검증을 진행하겠다.
            try {
                Long userId = jwtProvider.getUserId(token); //userId 추출, 가짜거나 만료면 여기서 예외

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(userId, null, List.of());
                /** Spring Security에게 현재 요청을 보낸 사용자가 누구인지 알려주는 객체
                 * userId : 인증된 사용자 정보
                 * null : 비밀번호와 같은 자격 증명 정보가 들어가는 자리.
                 * 이미 JWT 검증을 통해 인증 확인했기 때문에 여기서는 별도의 비번 전달하니 않는 것!
                 * List.of() : 권한 목록 (현재는 사용자 권한 따로 지정하지 않은 상태)
                 */
                SecurityContextHolder.getContext().setAuthentication(authentication);
                // 방금 만든 authentication 객체를 Spring Security에 등록

            } catch (JwtException | IllegalArgumentException e){ //ex) 만료된 토큰 -> JwtException 예외
                SecurityContextHolder.clearContext();
                // SecurityContext에 저장된 인증 정보 제거 ( 잘못된 토큰으로 인증된 사용자 정보가 남아있지 않도록 정리)
            }
        }

        filterChain.doFilter(request, response);
    }

    private String resolveToken(HttpServletRequest request){
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            return header.substring(BEARER_PREFIX.length());
        }
        return null;
    }
}
