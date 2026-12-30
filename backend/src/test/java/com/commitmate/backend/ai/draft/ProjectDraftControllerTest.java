package com.commitmate.backend.ai.draft;

import com.commitmate.backend.auth.jwt.JwtProvider;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.SecurityConfig;
import com.commitmate.backend.global.exception.BusinessException;
import com.commitmate.backend.skill.SkillCategory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 진짜 SecurityConfig를 켜서 로그인 검사까지 확인한다. 서비스는 가짜라 AI도 DB도 필요 없다. */
@WebMvcTest(ProjectDraftController.class)
@Import({SecurityConfig.class, JwtProvider.class})
@TestPropertySource(properties = {
        "jwt.secret=test-only-jwt-secret-0123456789-abcdefghij",
        "jwt.access-token-expiration-minutes=30"
})
class ProjectDraftControllerTest {

    private static final String DESCRIPTION = "동아리 일정과 출석을 관리하는 웹을 만들고 싶어요";

    @Autowired MockMvc mvc;
    @Autowired JwtProvider jwtProvider;
    @MockitoBean ProjectDraftService projectDraftService;

    private static MockHttpServletRequestBuilder draft(String description) {
        return post("/api/ai/project-draft").contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"" + description + "\"}");
    }

    private String token() {
        return "Bearer " + jwtProvider.createAccessToken(1L);
    }

    @Test
    @DisplayName("로그인 안 하면 401이고 AI를 부르지 않는다 (남이 무료 한도를 쓰지 못하게)")
    void needsLogin() throws Exception {
        mvc.perform(draft(DESCRIPTION)).andExpect(status().isUnauthorized());

        verify(projectDraftService, never()).draft(any());
    }

    @Test
    @DisplayName("초안 200")
    void ok() throws Exception {
        given(projectDraftService.draft(DESCRIPTION)).willReturn(new ProjectDraftResponse(List.of(ProjectField.WEB),
                List.of(new ProjectDraftResponse.Role(SkillCategory.BACKEND, 2)),
                List.of(new ProjectDraftResponse.Skill(1L, "Java", true, 2)), LocalDate.of(2027, 1, 8), null, null));

        mvc.perform(draft(DESCRIPTION).header("Authorization", token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields[0]").value("WEB"))
                .andExpect(jsonPath("$.roles[0].role").value("BACKEND"))
                .andExpect(jsonPath("$.skills[0].skillId").value(1))
                .andExpect(jsonPath("$.deadline").value("2027-01-08"));
    }

    @Test
    @DisplayName("소개가 너무 짧으면 400이고 AI를 부르지 않는다")
    void tooShort() throws Exception {
        mvc.perform(draft("웹").header("Authorization", token())).andExpect(status().isBadRequest());

        verify(projectDraftService, never()).draft(any());
    }

    @Test
    @DisplayName("AI 실패는 503 AI_001")
    void failed() throws Exception {
        given(projectDraftService.draft(DESCRIPTION)).willThrow(new BusinessException(AiErrorCode.DRAFT_FAILED));

        mvc.perform(draft(DESCRIPTION).header("Authorization", token()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_001"));
    }

    @Test
    @DisplayName("켜져 있는지 알려 준다")
    void availability() throws Exception {
        given(projectDraftService.enabled()).willReturn(true);

        mvc.perform(get("/api/ai/project-draft").header("Authorization", token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));
    }
}
