package com.commitmate.backend.auth;

import com.commitmate.backend.auth.jwt.JwtProvider;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserRepository;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import org.springframework.http.MediaType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A-6 보안 점검 (#28): 공격자가 보낼 법한 요청이 진짜 서버(보안 문 + 컨트롤러 + DB)에서 막히는지 확인한다.
 * 막혔다 = 401·403·405 JSON. 500이나 200이면 구멍이다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DisplayName("A-6 보안 점검")
class SecurityCheckTest {

    static final String PROTECTED_URL = "/api/users/me/profile";

    @Autowired
    MockMvc mvc;

    // 서버가 쓰는 것과 같은 비밀 키 (로컬은 application-local.yml, CI는 JWT_SECRET)
    @Value("${jwt.secret}")
    String secret;
    @Autowired
    UserRepository userRepository;

    // ───────── 1. 토큰 공격: 전부 401 AUTH_001 ─────────

    @Test
    @DisplayName("만료된 Access Token → 401 AUTH_001")
    void expiredToken() throws Exception {
        // 진짜 키로 서명했지만 유효 시간이 -1분이라 만들자마자 만료
        String expired = new JwtProvider(secret, -1).createAccessToken(1L);

        expectUnauthorized("Bearer " + expired);
    }

    @Test
    @DisplayName("모양은 진짜인데 다른 키로 서명한 토큰(위조) → 401 AUTH_001")
    void forgedToken() throws Exception {
        String forged = new JwtProvider("attacker-secret-key-0123456789-abcdefghij", 30).createAccessToken(1L);

        expectUnauthorized("Bearer " + forged);
    }

    @Test
    @DisplayName("서명 없는 토큰(alg: none) → 401 AUTH_001")
    void unsignedToken() throws Exception {
        // 헤더.내용. 처럼 서명 칸이 비어 있다. 옛 JWT 라이브러리가 통과시켜 문제가 됐던 공격
        String unsigned = base64Url("{\"alg\":\"none\"}") + "." + base64Url("{\"sub\":\"1\"}") + ".";

        expectUnauthorized("Bearer " + unsigned);
    }

    @Test
    @DisplayName("진짜 토큰이어도 'Bearer ' 없이 보내면 → 401 AUTH_001")
    void tokenWithoutBearer() throws Exception {
        String valid = new JwtProvider(secret, 30).createAccessToken(1L);

        expectUnauthorized(valid);
    }


    // ───────── 2. 남의 프로필 공격 ─────────

    @Test
    @DisplayName("남의 프로필 수정: PUT /api/users/{남의 번호} → 405 (수정 주소는 /me/profile뿐)")
    void cannotUpdateOthersProfile() throws Exception {
        User me = userRepository.save(new User("sec-me@test.com", "encoded", "나"));
        User other = userRepository.save(new User("sec-other@test.com", "encoded", "남"));

        mvc.perform(put("/api/users/" + other.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(me.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weeklyHours\": 1}"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    @DisplayName("남의 프로필 조회 → 200이지만 이메일·비밀번호는 응답에 없다")
    void othersProfileHidesPrivateFields() throws Exception {
        User me = userRepository.save(new User("sec-me@test.com", "encoded", "나"));
        User other = userRepository.save(new User("sec-other@test.com", "encoded", "남"));

        mvc.perform(get("/api/users/" + other.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(me.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("남"))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist());
    }


    /**
     * 보호된 주소에 이 Authorization 값을 보내면 401 AUTH_001이어야 한다.
     */
    private void expectUnauthorized(String authorization) throws Exception {
        mvc.perform(get(PROTECTED_URL).header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));
    }


    // 서버와 같은 키로 만든 진짜 토큰
    private String bearer(Long userId) {
        return "Bearer " + new JwtProvider(secret, 30).createAccessToken(userId);
    }

    // JWT는 각 칸을 Base64URL(패딩 = 없음)로 적는다
    private static String base64Url(String json) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }
}