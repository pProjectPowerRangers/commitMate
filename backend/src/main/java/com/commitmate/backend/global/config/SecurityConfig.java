package com.commitmate.backend.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * 임시 보안 설정. 인증(A-1)이 붙기 전까지 모든 요청을 열어 둔다.
 *
 * <p>build.gradle에 spring-boot-starter-security가 있어서, 설정이 하나도 없으면 모든 API가 401이 되고
 * POST는 CSRF 때문에 403이 난다. Swagger에서 API를 확인하려면 이 설정이 필요하다.
 *
 * <p>SecurityFilterChain은 이 파일 하나만 둔다. 두 개가 되면 서버가 뜰 때 충돌한다.
 * (B-1의 TempSecurityConfig와 D-1의 헬스체크 설정을 여기로 합침)
 *
 * <p>TODO(A-1): 현서의 JWT 설정으로 이 파일을 교체한다. 이때 /actuator/health permitAll은 꼭 남긴다
 * (EC2 배포 헬스체크가 인증 없이 호출한다).
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health").permitAll() // 배포 헬스체크 (JWT 이후에도 유지)
                        .anyRequest().permitAll());                       // JWT 전까지 임시로 전부 허용
        return http.build();
    }
}
