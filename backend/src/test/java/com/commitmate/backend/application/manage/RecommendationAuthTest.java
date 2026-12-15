package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.manage.dto.RecommendedProjectsResponse;
import com.commitmate.backend.auth.jwt.JwtProvider;
import com.commitmate.backend.global.config.SecurityConfig;
import com.commitmate.backend.project.ProjectController;
import com.commitmate.backend.project.ProjectManageService;
import com.commitmate.backend.project.ProjectService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 홈 추천 API의 출입 규칙을 진짜 SecurityConfig로 확인 (C-11, #112 현서 리뷰).
 *
 * <p>RecommendationControllerTest는 보안 필터를 꺼서 SecurityConfig 규칙을 못 본다.
 * 여기서는 ApplicationAuthTest처럼 진짜 필터 + JwtProvider로 토큰을 만든다. 서비스는 가짜라 DB는 필요 없다.
 * 상세 공개 패턴을 숫자({projectId:\d+})로 좁혔으므로 "/recommended"는 필터에서 401, "/1"은 계속 공개여야 한다.
 */
@WebMvcTest(controllers = {RecommendationController.class, ProjectController.class})
@Import({SecurityConfig.class, JwtProvider.class})
@TestPropertySource(properties = {
        "jwt.secret=test-only-jwt-secret-0123456789-abcdefghij",
        "jwt.access-token-expiration-minutes=30"
})
@DisplayName("홈 추천 API 출입 규칙 (진짜 SecurityConfig)")
class RecommendationAuthTest {

    @Autowired MockMvc mvc;
    @Autowired JwtProvider jwtProvider;
    @MockitoBean RecommendationService recommendationService;
    @MockitoBean ProjectService projectService;
    @MockitoBean ProjectManageService projectManageService;

    @Test @DisplayName("GET /api/projects/recommended 토큰 없음 → 필터가 401 AUTH_001 (컨트롤러까지 안 옴)")
    void recommendedNeedsToken() throws Exception {
        mvc.perform(get("/api/projects/recommended"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));
        verify(recommendationService, never()).recommend(any());
    }

    @Test @DisplayName("GET /api/projects/recommended 토큰 있음 → 200, 토큰 속 회원 번호로 추천")
    void recommendedWithToken() throws Exception {
        given(recommendationService.recommend(7L)).willReturn(new RecommendedProjectsResponse(true, List.of()));

        mvc.perform(get("/api/projects/recommended")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtProvider.createAccessToken(7L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasSkills").value(true));
    }

    @Test @DisplayName("GET /api/projects/1 토큰 없음 → 200 (상세는 계속 공개)")
    void detailStaysPublic() throws Exception {
        mvc.perform(get("/api/projects/1"))
                .andExpect(status().isOk());
        verify(projectService).getDetail(1L);
    }

    @Test @DisplayName("GET /api/projects 토큰 없음 → 200 (목록도 계속 공개)")
    void listStaysPublic() throws Exception {
        mvc.perform(get("/api/projects"))
                .andExpect(status().isOk());
    }
}
