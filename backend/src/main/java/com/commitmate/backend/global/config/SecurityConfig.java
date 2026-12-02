package com.commitmate.backend.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

import static org.springframework.security.config.Customizer.withDefaults;

/**
 * 임시 보안 설정 (D-1).
 * 배포 헬스체크(/actuator/health)만 인증 없이 열고, 나머지는 Spring Security 기본 동작을 유지한다.
 * JWT 인증(A 담당)이 들어오면 이 파일을 그 설정으로 교체하면 된다. 헬스체크 permitAll만 남겨주세요.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health").permitAll()
                        .anyRequest().authenticated())
                .httpBasic(withDefaults())
                .formLogin(withDefaults());
        return http.build();
    }
}
