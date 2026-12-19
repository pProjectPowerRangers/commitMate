package com.commitmate.backend.global.config;

import com.commitmate.backend.auth.AuthErrorCode;
import com.commitmate.backend.auth.jwt.JwtAuthenticationFilter;
import com.commitmate.backend.auth.jwt.JwtProvider;
import com.commitmate.backend.global.exception.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.util.List;

/**
 * 보안 문 설정. (TempSecurityConfig를 대체)
 * <p>
 * 우리 방식: 로그인 상태를 서버 세션이 아니라 JWT 토큰으로 확인한다.
 * → 세션·CSRF·폼 로그인·httpBasic은 전부 끈다. (모두 "세션 + 서버가 만든 로그인 화면" 방식용 기능)
 */
@Configuration
public class SecurityConfig {

    private final JwtProvider jwtProvider;
    private final String[] allowedOrigins; // CORS 허용 프론트 주소들

    public SecurityConfig(JwtProvider jwtProvider,
                          @Value("${cors.allowed-origins}") String[] allowedOrigins) {
        this.jwtProvider = jwtProvider;
        this.allowedOrigins = allowedOrigins;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // ── 1. 안 쓰는 기능 끄기 ──
                .csrf(csrf -> csrf.disable())          // CSRF: 세션 쿠키 방식 공격 대비용. 토큰 헤더 방식이라 불필요
                .httpBasic(basic -> basic.disable())   // 브라우저 기본 로그인 팝업 끄기
                .formLogin(form -> form.disable())     // 스프링 기본 로그인 화면 끄기
                .sessionManagement(session ->          // 세션 안 만들기: 매 요청을 토큰으로만 판단
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                // ── 2. CORS: 아래 corsConfigurationSource()의 규칙 사용 ──
                .cors(Customizer.withDefaults())

                // ── 3. 출입 규칙 (위에서부터 순서대로 검사, 먼저 걸린 규칙 적용) ──
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/**").permitAll()                       // 가입·로그인
                        .requestMatchers("/swagger-ui/**", "/v3/api-docs/**").permitAll()  // Swagger 화면
                        .requestMatchers("/actuator/health").permitAll()                   // 배포 헬스체크 (우주 #56)
                        // 서버 안의 Prometheus가 로그인 없이 수집한다. 엔드포인트는 prod 프로필에서만 열리고(application-prod.yml),
                        // 외부 차단은 네트워크로 한다: 8080은 127.0.0.1에만 열려 있고 Nginx는 /actuator를 넘기지 않는다 (docs/monitoring.md)
                        .requestMatchers("/actuator/prometheus").permitAll()
                        .requestMatchers("/error").permitAll()                             // 스프링 기본 에러 주소
                        // 프로젝트 목록·상세 조회는 로그인 없이 구경 가능
                        // ("/api/projects/**" 전체로 열면 나중에 생길 "지원자 목록" 같은 GET까지 열려서 일부러 2개만)
                        // {projectId:\\d+}: 숫자만. 그냥 {projectId}면 "/api/projects/recommended" 같은 글자 주소도 공개로 열린다 (C-11 #112 현서 리뷰)
                        .requestMatchers(HttpMethod.GET, "/api/projects", "/api/projects/{projectId:\\d+}").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/projects/{projectId:\\d+}/questions").permitAll()   // 공고 지원 전 질문 목록 (사용자 테스트 반영)
                        .requestMatchers(HttpMethod.GET, "/api/skills").permitAll()           // 기술 목록·검색 (프로젝트 목록 필터가 로그인 없이 씀)
                        .anyRequest().authenticated())                                     // 나머지는 전부 출입증 필수

                // ── 4. 막혔을 때 응답을 { code, message }로 ──
                //      (여기는 Controller 전이라 GlobalExceptionHandler가 못 잡는다 → 직접 응답을 쓴다)
                .exceptionHandling(exception -> exception
                        // 출입증 없음·가짜·만료 → 401
                        .authenticationEntryPoint((request, response, e) ->
                                writeError(response, AuthErrorCode.UNAUTHORIZED))
                        // 출입증은 있는데 권한 부족 → 403 (지금은 역할 규칙이 없어서 거의 안 쓰임)
                        .accessDeniedHandler((request, response, e) ->
                                writeError(response, AuthErrorCode.FORBIDDEN)))

                // ── 5. 출입증 판독기를 스프링 기본 로그인 필터 "앞"에 끼우기 ──
                .addFilterBefore(new JwtAuthenticationFilter(jwtProvider),
                        UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * CORS 규칙.
     * 브라우저는 "다른 주소(5173 → 8080)"로 요청할 때 서버가 허락했는지 먼저 확인한다.
     * 허락 안 하면 서버가 응답해도 브라우저가 프론트 코드에 안 넘겨준다.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of(allowedOrigins));                              // 허락할 프론트 주소
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));                                         // Authorization 등 모든 요청 헤더 허용
        config.setExposedHeaders(List.of("Location"));                                  // 201 응답의 Location 헤더를 프론트가 읽을 수 있게
        config.setAllowCredentials(true);                                               // 쿠키 주고받기 허용 (PR ③ Refresh 쿠키용)
        config.setMaxAge(3600L);                                                        // 허락 결과를 브라우저가 1시간 기억

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config); // /api로 시작하는 주소에 이 규칙 적용
        return source;
    }

    /**
     * 401·403 응답을 직접 { "code": "...", "message": "..." } JSON으로 쓴다
     */
    private static void writeError(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        response.setStatus(errorCode.getStatus().value());   // 401 또는 403
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");              // 한글 메시지 깨짐 방지
        // 우리 에러 코드·메시지에는 따옴표가 없어서 문자열로 직접 만들어도 안전
        String json = "{\"code\":\"" + errorCode.getCode() + "\",\"message\":\"" + errorCode.getMessage() + "\"}";
        response.getWriter().write(json);
    }
}