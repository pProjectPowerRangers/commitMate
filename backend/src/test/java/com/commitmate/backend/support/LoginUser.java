package com.commitmate.backend.support;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

/**
 * 컨트롤러 테스트용 "N번 회원으로 로그인한 요청" 만들기.
 *
 * <p>진짜 JwtAuthenticationFilter가 토큰을 읽고 하는 일(SecurityContext에 회원 번호 Long을 넣기)을 그대로 흉내 낸다.
 * 그래서 컨트롤러의 {@code @AuthenticationPrincipal Long userId}에 이 번호가 들어간다.
 *
 * <p>보안 필터를 끈 테스트(@AutoConfigureMockMvc(addFilters = false))용이라 필터 없이 SecurityContext에 바로 넣는다.
 * (Spring Security 기본 도우미 authentication()은 필터가 꺼져 있으면 컨트롤러까지 전달되지 않음)
 * TestSecurityContextHolder는 테스트 메서드가 끝날 때마다 자동으로 비워져서 다음 테스트에 남지 않는다.
 *
 * <pre>mvc.perform(post("/api/applications/5/approve").with(loginAs(1)))</pre>
 */
public final class LoginUser {

    private LoginUser() {}

    public static RequestPostProcessor loginAs(long userId) {
        return request -> {
            SecurityContext context = SecurityContextHolder.createEmptyContext();   // ① 빈 "로그인 정보 상자"를 만든다
            context.setAuthentication(new UsernamePasswordAuthenticationToken(userId, null, List.of())); // ② 첫 칸에 회원 번호를 넣는다
            TestSecurityContextHolder.setContext(context);                           // ③ 테스트용 보관소에 넣는다
            return request;
        };
    }
}
