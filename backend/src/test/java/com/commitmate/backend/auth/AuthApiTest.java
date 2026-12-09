package com.commitmate.backend.auth;

import com.commitmate.backend.auth.jwt.JwtProvider;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 인증 통합 테스트: 서버 전체(보안 문 + 컨트롤러 + 서비스 + DB)를 띄워서 실제 요청처럼 확인한다.
 *
 * @SpringBootTest : 서버 전체를 띄움 (실제 DB 사용 → 로컬은 Docker MySQL, CI는 MySQL 서비스)
 * @AutoConfigureMockMvc : 진짜 HTTP 없이 요청을 흉내 내는 MockMvc 준비 (보안 문도 그대로 거침)
 * @Transactional : 테스트마다 DB 변경을 끝나고 되돌림 → 테스트끼리 서로 영향 없음
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DisplayName("인증 API (가입·로그인·재발급·로그아웃·보안 문)")
class AuthApiTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    RefreshTokenRepository refreshTokenRepository;
    @Autowired
    UserRepository userRepository;
    @Autowired
    PasswordEncoder passwordEncoder;
    @Autowired
    JwtProvider jwtProvider;

    static final String EMAIL = "auth-test@test.com";
    static final String PASSWORD = "abcd1234";

    // ───────── 도우미 ─────────

    // """ ... """ = 여러 줄 문자열. %s 자리에 formatted(...)의 값이 순서대로 들어간다
    private String signupBody(String email, String password, String name) {
        return """
                {"email": "%s", "password": "%s", "name": "%s"}
                """.formatted(email, password, name);
    }

    private String loginBody(String email, String password) {
        return """
                {"email": "%s", "password": "%s"}
                """.formatted(email, password);
    }

    /**
     * 기본 계정으로 가입
     */
    private void signup() throws Exception {
        mvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(EMAIL, PASSWORD, "테스터")))
                .andExpect(status().isCreated());
    }

    /**
     * 기본 계정으로 로그인 → 응답 통째로 (본문의 accessToken, 헤더의 쿠키를 꺼내 쓰려고)
     */
    private MvcResult login() throws Exception {
        return mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(EMAIL, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
    }

    /**
     * 기본 계정으로 로그인해서 accessToken만 꺼내기
     */
    private String loginAndGetToken() throws Exception {
        String responseJson = login().getResponse().getContentAsString();
        return JsonPath.read(responseJson, "$.accessToken"); // 응답 JSON에서 accessToken 칸만 꺼냄
    }

    /**
     * 응답의 Set-Cookie 헤더에서 refreshToken 값만 꺼낸다
     */
    private String refreshCookieValue(MvcResult result) {
        // 헤더 모양: "refreshToken=값; Path=/api/auth; Max-Age=...; Secure; HttpOnly; SameSite=Lax"
        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        String first = setCookie.split(";")[0];                                 // "refreshToken=값"
        return first.substring((AuthController.REFRESH_COOKIE + "=").length()); // "값"
    }

    /**
     * 요청에 붙일 재발급권 쿠키
     */
    private Cookie refreshCookie(String value) {
        return new Cookie(AuthController.REFRESH_COOKIE, value);
    }

    /**
     * 가입 + 로그인 → 재발급권 값
     */
    private String signupAndGetRefreshToken() throws Exception {
        signup();
        return refreshCookieValue(login());
    }

    // ───────── 회원가입 ─────────

    @Test
    @DisplayName("가입 성공 → 201, 비밀번호는 암호화되어 저장되고 응답에는 없다")
    void signupSuccess() throws Exception {
        mvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(EMAIL, PASSWORD, "테스터")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").exists())
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.password").doesNotExist());

        User saved = userRepository.findByEmail(EMAIL).orElseThrow();
        assertThat(saved.getPassword()).isNotEqualTo(PASSWORD);                     // 원래 비밀번호 그대로 저장 X
        assertThat(passwordEncoder.matches(PASSWORD, saved.getPassword())).isTrue(); // 암호화된 값과는 맞아야 함
    }

    @Test
    @DisplayName("대소문자만 다른 이메일로 또 가입 → 409 USER_001")
    void duplicateEmail() throws Exception {
        signup();

        mvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody("AUTH-TEST@test.com", PASSWORD, "다른사람")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_001"));
    }

    @Test
    @DisplayName("비밀번호에 숫자가 없음 → 400 COMMON_001")
    void weakPassword() throws Exception {
        mvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(EMAIL, "abcdefgh", "테스터")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
    }

    // ───────── 로그인 ─────────

    @Test
    @DisplayName("로그인 성공 → 토큰 안의 회원 번호 = 가입한 회원 번호")
    void loginSuccess() throws Exception {
        signup();

        String token = loginAndGetToken();

        Long userId = userRepository.findByEmail(EMAIL).orElseThrow().getId();
        assertThat(jwtProvider.getUserId(token)).isEqualTo(userId);
    }

    @Test
    @DisplayName("비밀번호 틀림 → 401 AUTH_002")
    void wrongPassword() throws Exception {
        signup();

        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(EMAIL, "wrong1234")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_002"));
    }

    @Test
    @DisplayName("없는 이메일 → 비밀번호 틀릴 때와 같은 401 AUTH_002")
    void unknownEmail() throws Exception {
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("nobody@test.com", PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_002"));
    }

    @Test
    @DisplayName("로그인 → httpOnly 재발급권 쿠키(Path=/api/auth)를 준다")
    void loginSetsRefreshCookie() throws Exception {
        signup();

        String setCookie = login().getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).contains("refreshToken=", "HttpOnly", "Path=/api/auth", "SameSite=Lax");
    }

    // ───────── 재발급 ─────────

    @Test
    @DisplayName("재발급 성공 → 200, 새 accessToken + 재발급권도 새 값으로 바뀜")
    void refreshSuccess() throws Exception {
        String oldToken = signupAndGetRefreshToken();

        MvcResult result = mvc.perform(post("/api/auth/refresh").cookie(refreshCookie(oldToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.name").value("테스터"))
                .andReturn();

        assertThat(refreshCookieValue(result)).isNotEqualTo(oldToken); // rotation 확인
    }

    @Test
    @DisplayName("이미 교체된 옛 재발급권 → 401 AUTH_004")
    void refreshWithOldToken() throws Exception {
        String oldToken = signupAndGetRefreshToken();

        // 한 번 재발급 → oldToken은 이제 무효
        mvc.perform(post("/api/auth/refresh").cookie(refreshCookie(oldToken)))
                .andExpect(status().isOk());

        // 같은 oldToken으로 또 → 401
        mvc.perform(post("/api/auth/refresh").cookie(refreshCookie(oldToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
    }

    @Test
    @DisplayName("쿠키 없이 재발급 → 401 AUTH_004")
    void refreshWithoutCookie() throws Exception {
        mvc.perform(post("/api/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
    }

    @Test
    @DisplayName("만료된 재발급권 → 401 AUTH_004")
    void refreshWithExpiredToken() throws Exception {
        String token = signupAndGetRefreshToken();

        // 14일을 기다릴 수 없으니, DB의 만료 시각을 1초 전으로 바꾼다
        // (테스트도 @Transactional이라 save() 없이 바뀐 값이 반영된다)
        RefreshToken saved = refreshTokenRepository.findByToken(token).orElseThrow();
        saved.rotate(token, LocalDateTime.now().minusSeconds(1));

        mvc.perform(post("/api/auth/refresh").cookie(refreshCookie(token)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
    }

    // ───────── 로그아웃 ─────────

    @Test
    @DisplayName("로그아웃 → 204, 쿠키 만료(Max-Age=0), DB에서 삭제, 그 값으로 재발급 불가")
    void logout() throws Exception {
        String token = signupAndGetRefreshToken();

        mvc.perform(post("/api/auth/logout").cookie(refreshCookie(token)))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        assertThat(refreshTokenRepository.findByToken(token)).isEmpty(); // DB에서 사라졌는지

        mvc.perform(post("/api/auth/refresh").cookie(refreshCookie(token)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
    }

    // ───────── 보안 문 ─────────

    @Test
    @DisplayName("토큰 없이 보호된 API → 401 AUTH_001")
    void noToken() throws Exception {
        mvc.perform(delete("/api/applications/1").header("X-User-Id", 1))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));
    }

    @Test
    @DisplayName("가짜 토큰 → 401 AUTH_001")
    void fakeToken() throws Exception {
        mvc.perform(delete("/api/applications/1")
                        .header("X-User-Id", 1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer fake.token.value"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));
    }

    @Test
    @DisplayName("진짜 토큰 → 보안 문 통과 (401이 아니면 통과. 지원서가 없어서 나는 업무 에러는 상관없음)")
    void validToken() throws Exception {
        signup();
        String token = loginAndGetToken();

        mvc.perform(delete("/api/applications/999999")
                        .header("X-User-Id", 1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(401));
    }

    @Test
    @DisplayName("공개 주소(프로젝트 상세)는 토큰 없이도 통과 → 401이 아니라 404 PROJECT_001")
    void publicEndpoint() throws Exception {
        mvc.perform(get("/api/projects/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PROJECT_001"));
    }

    // ───────── CORS ─────────

    @Test
    @DisplayName("CORS: 우리 프론트(localhost:5173)는 허용")
    void corsAllowed() throws Exception {
        mvc.perform(options("/api/projects")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }

    @Test
    @DisplayName("CORS: 모르는 사이트는 403")
    void corsRejected() throws Exception {
        mvc.perform(options("/api/projects")
                        .header("Origin", "http://evil.com")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }
}