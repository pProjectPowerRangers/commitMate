package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.manage.dto.RecommendedProjectsResponse;
import com.commitmate.backend.project.ProjectController;
import com.commitmate.backend.project.ProjectManageService;
import com.commitmate.backend.project.ProjectService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static com.commitmate.backend.support.LoginUser.loginAs;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 홈 추천 API (C-11). ProjectController를 같이 띄워서 "/api/projects/recommended"가
 * "/api/projects/{projectId}"(상세)로 잘못 가지 않는지 본다.
 * 보안 필터는 끈다: 실제로도 SecurityConfig의 공개 패턴 {projectId}에 걸려 토큰 없이 컨트롤러까지 오므로, 401은 컨트롤러가 직접 낸다.
 */
@WebMvcTest({RecommendationController.class, ProjectController.class})
@AutoConfigureMockMvc(addFilters = false)
@DisplayName("홈 추천 API (C-11)")
class RecommendationControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean RecommendationService recommendationService;
    @MockitoBean ProjectService projectService;
    @MockitoBean ProjectManageService projectManageService;

    @Test @DisplayName("로그인: 200, 상세 API가 아니라 추천 API로 간다")
    void ok() throws Exception {
        given(recommendationService.recommend(7L)).willReturn(new RecommendedProjectsResponse(true, List.of()));

        mvc.perform(get("/api/projects/recommended").with(loginAs(7)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasSkills").value(true))
                .andExpect(jsonPath("$.projects").isArray());
        then(projectService).should(never()).getDetail(any());
    }

    @Test @DisplayName("토큰 없음: 401 AUTH_001")
    void anonymous() throws Exception {
        mvc.perform(get("/api/projects/recommended"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));
    }
}
