package com.commitmate.backend.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * 임시 보안 설정. 인증(A-1)이 붙기 전까지 모든 요청을 열어 둔다.
 *
 * <p>build.gradle에 spring-boot-starter-security가 있어서, 설정이 하나도 없으면 모든 API가 401이 되고
 * POST는 CSRF 때문에 403이 난다. Swagger에서 등록 API를 확인하려면 이 설정이 필요하다.
 *
 * <p>TODO(A-1 머지 후): 현서의 SecurityConfig가 들어오면 이 파일은 삭제한다.
 * SecurityFilterChain이 두 개 있으면 충돌하므로, 현서가 이미 만들고 있다면 이 파일은 PR에서 빼고 현서 것에 맞춘다.
 */
@Configuration
public class TempSecurityConfig {

    @Bean
    public SecurityFilterChain tempSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }
}
