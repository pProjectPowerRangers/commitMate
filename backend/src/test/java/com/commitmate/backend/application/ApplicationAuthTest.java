package com.commitmate.backend.application;

import com.commitmate.backend.application.dto.ApplicationDecisionResponse;
import com.commitmate.backend.application.manage.ApplicantController;
import com.commitmate.backend.application.manage.ApplicantQueryService;
import com.commitmate.backend.application.manage.BalanceService;
import com.commitmate.backend.application.manage.dto.BalanceResponse;
import com.commitmate.backend.auth.jwt.JwtProvider;
import com.commitmate.backend.global.config.SecurityConfig;
import com.commitmate.backend.project.ProjectStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 지원·승인·조회 API가 "토큰 속 회원 번호"만 믿는지 확인 (#71 우주 리뷰).
 *
 * <p>다른 컨트롤러 테스트는 보안 필터를 끄지만(addFilters = false), 여기는 진짜 SecurityConfig + JwtProvider로
 * 토큰을 만들어 보안 문을 그대로 통과시킨다. 서비스는 가짜라 DB는 필요 없다.
 *
 * <p>핵심 시나리오: 2번 회원이 자기 토큰을 들고, 예전 방식처럼 X-User-Id: 1(팀장)을 끼워 넣는다
 * → 서버는 헤더를 무시하고 2번으로 처리 → 403 APPLY_014.
 */
@WebMvcTest(controllers = {ApplicationController.class, ApplicantController.class})
@Import({SecurityConfig.class, JwtProvider.class})  // 다른 테스트와 달리 진짜 보안 문(필터)을 켰음.
@TestPropertySource(properties = {
        "jwt.secret=test-only-jwt-secret-0123456789-abcdefghij",    // 32바이트 이상 (CI 값과 같은 형식)
        "jwt.access-token-expiration-minutes=30"
})
@DisplayName("지원·승인·조회 API 인증 (토큰 속 회원 번호만 사용)")
class ApplicationAuthTest {

    static final long LEADER = 1L;
    static final long OTHER = 2L;

    @Autowired MockMvc mvc;
    @Autowired JwtProvider jwtProvider;
    @MockitoBean ApplicationService applicationService;
    @MockitoBean ApplicantQueryService applicantQueryService;
    @MockitoBean BalanceService balanceService;

    String bearer(long userId) {
        return "Bearer " + jwtProvider.createAccessToken(userId);
    }

    @Test @DisplayName("토큰 없음 → 401 AUTH_001 (X-User-Id 헤더만으로는 못 들어옴)")
    void noToken() throws Exception {
        mvc.perform(get("/api/projects/12/balance").header("X-User-Id", LEADER))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));
        verify(balanceService, never()).balance(any(), any());
    }

    @Test @DisplayName("팀장 토큰 → 200, 서비스에는 토큰 속 번호(1)가 넘어간다")
    void leaderToken() throws Exception {
        given(balanceService.balance(LEADER, 12L)).willReturn(new BalanceResponse(12L,
                new BalanceResponse.Coverage(60, false), List.of(), List.of(), List.of(), 0, OffsetDateTime.now()));

        mvc.perform(get("/api/projects/12/balance").header(HttpHeaders.AUTHORIZATION, bearer(LEADER)))
                .andExpect(status().isOk());
        verify(balanceService).balance(LEADER, 12L);
    }

    @Test @DisplayName("밸런스: 남의 토큰 + 팀장 ID 헤더 → 헤더 무시, 403 APPLY_014")
    void balanceWithForgedHeader() throws Exception {
        given(balanceService.balance(eq(OTHER), any()))
                .willThrow(new ApplyException(ApplyErrorCode.NOT_LEADER, "팀장만 팀 밸런스를 볼 수 있습니다."));

        mvc.perform(get("/api/projects/12/balance")
                        .header(HttpHeaders.AUTHORIZATION, bearer(OTHER))
                        .header("X-User-Id", LEADER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("APPLY_014"));
        verify(balanceService, never()).balance(eq(LEADER), any());
    }

    @Test @DisplayName("지원자 목록: 남의 토큰 + 팀장 ID 헤더 → 403 APPLY_014")
    void applicantsWithForgedHeader() throws Exception                                                                      {
        given(applicantQueryService.list(eq(OTHER), any(), any(), any()))
                .willThrow(new ApplyException(ApplyErrorCode.NOT_LEADER, "팀장만 지원자 목록을 볼 수 있습니다."));

        mvc.perform(get("/api/projects/12/applicants")
                        .header(HttpHeaders.AUTHORIZATION, bearer(OTHER))
                        .header("X-User-Id", LEADER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("APPLY_014"));
        verify(applicantQueryService, never()).list(eq(LEADER), any(), any(), any());
    }

    @Test @DisplayName("승인: 남의 토큰 + 팀장 ID 헤더 → 403 APPLY_014 (C-3도 같은 방식)")
    void approveWithForgedHeader() throws Exception {
        given(applicationService.approve(eq(OTHER), any())).willThrow(new ApplyException(ApplyErrorCode.NOT_LEADER));
        given(applicationService.approve(eq(LEADER), any()))
                .willReturn(new ApplicationDecisionResponse(5L, ApplicationStatus.APPROVED, ProjectStatus.RECRUITING, 0));

        mvc.perform(post("/api/applications/5/approve")
                        .header(HttpHeaders.AUTHORIZATION, bearer(OTHER))
                        .header("X-User-Id", LEADER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("APPLY_014"));
        verify(applicationService, never()).approve(eq(LEADER), any());
    }

    @Test @DisplayName("가짜 토큰 → 401 AUTH_001")
    void fakeToken() throws Exception {
        mvc.perform(post("/api/applications/5/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer fake.token.value")
                        .header("X-User-Id", LEADER))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));
    }
}
