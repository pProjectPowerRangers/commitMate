package com.commitmate.backend.project;

import com.commitmate.backend.auth.jwt.JwtProvider;
import com.commitmate.backend.global.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 프로젝트 등록 API가 "토큰 속 회원 번호"로만 팀장을 정하는지 확인 (B-12).
 *
 * <p>ApplicationAuthTest와 같은 방식: 진짜 SecurityConfig + JwtProvider로 토큰을 만들어 보안 문을 그대로 통과시킨다.
 * 서비스는 가짜라 DB는 필요 없다.
 *
 * <p>핵심 시나리오: 1번 회원이 자기 토큰을 들고 예전 방식처럼 X-User-Id: 2를 끼워 넣는다
 * → 서버는 헤더를 무시하고 1번을 팀장으로 등록한다.
 */
@WebMvcTest(ProjectController.class)
@Import({SecurityConfig.class, JwtProvider.class})  // 다른 컨트롤러 테스트와 달리 진짜 보안 문(필터)을 켰음.
@TestPropertySource(properties = {
        "jwt.secret=test-only-jwt-secret-0123456789-abcdefghij",    // 32바이트 이상 (CI 값과 같은 형식)
        "jwt.access-token-expiration-minutes=30"
})
@DisplayName("프로젝트 등록 API 인증 (B-12)")
class ProjectCreateAuthTest {

    static final long LOGIN_USER = 1L;
    static final long OTHER = 2L;

    @Autowired MockMvc mvc;
    @Autowired JwtProvider jwtProvider;
    @MockitoBean ProjectService projectService;
    @MockitoBean ProjectManageService projectManageService;

    static final String CREATE_BODY = """
            {
              "title": "스터디 매칭 서비스",
              "description": "같이 만들 팀원을 구합니다",
              "fields": ["WEB"],
              "deadline": "2099-01-01",
              "startDate": "2099-01-02",
              "endDate": "2099-02-01",
              "weeklyHours": 10,
              "timeSlots": ["WEEKEND"],
              "leaderRole": "BACKEND",
              "roles": [{"role": "BACKEND", "capacity": 2}],
              "skills": [{"skillId": 1, "required": true}]
            }
            """;

    String bearer(long userId) {
        return "Bearer " + jwtProvider.createAccessToken(userId);
    }

    @Test @DisplayName("토큰 없음 → 401 AUTH_001 (X-User-Id 헤더만으로는 등록 못 함)")
    void noToken() throws Exception {
        mvc.perform(post("/api/projects").header("X-User-Id", OTHER)
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));

        verify(projectService, never()).create(any(), any());
    }

    @Test @DisplayName("토큰만 보내면 201, 토큰 속 회원(1)이 팀장으로 등록된다")
    void createWithToken() throws Exception {
        given(projectService.create(eq(LOGIN_USER), any())).willReturn(10L);

        mvc.perform(post("/api/projects").header(HttpHeaders.AUTHORIZATION, bearer(LOGIN_USER))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/projects/10"));

        verify(projectService).create(eq(LOGIN_USER), any());
    }

    @Test @DisplayName("X-User-Id: 2를 끼워 넣어도 무시하고 토큰 속 회원(1)으로 등록한다")
    void ignoresUserIdHeader() throws Exception {
        given(projectService.create(eq(LOGIN_USER), any())).willReturn(10L);

        mvc.perform(post("/api/projects").header(HttpHeaders.AUTHORIZATION, bearer(LOGIN_USER))
                        .header("X-User-Id", OTHER)
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated());

        verify(projectService).create(eq(LOGIN_USER), any());
        verify(projectService, never()).create(eq(OTHER), any());
    }
}
