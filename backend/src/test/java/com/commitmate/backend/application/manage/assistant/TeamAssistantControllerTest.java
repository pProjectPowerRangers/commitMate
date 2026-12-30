package com.commitmate.backend.application.manage.assistant;

import com.commitmate.backend.ai.draft.AiErrorCode;
import com.commitmate.backend.auth.jwt.JwtProvider;
import com.commitmate.backend.global.config.SecurityConfig;
import com.commitmate.backend.global.exception.BusinessException;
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

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 진짜 SecurityConfig로 로그인 검사까지 확인한다. 팀장 검사는 TeamBoardService 몫이라 ApplicantManageServiceTest에서 본다. */
@WebMvcTest(TeamAssistantController.class)
@Import({SecurityConfig.class, JwtProvider.class})
@TestPropertySource(properties = {
        "jwt.secret=test-only-jwt-secret-0123456789-abcdefghij",
        "jwt.access-token-expiration-minutes=30"
})
class TeamAssistantControllerTest {

    @Autowired MockMvc mvc;
    @Autowired JwtProvider jwtProvider;
    @MockitoBean TeamAssistantService teamAssistantService;

    private static MockHttpServletRequestBuilder ask(String question) {
        return post("/api/projects/12/assistant").contentType(MediaType.APPLICATION_JSON)
                .content("{\"question\":\"" + question + "\"}");
    }

    private String token() {
        return "Bearer " + jwtProvider.createAccessToken(1L);
    }

    @Test
    @DisplayName("로그인 안 하면 401이고 AI를 부르지 않는다")
    void needsLogin() throws Exception {
        mvc.perform(ask("우리 팀 어때?")).andExpect(status().isUnauthorized());

        verify(teamAssistantService, never()).ask(any(), any(), any());
    }

    @Test
    @DisplayName("토큰의 회원 번호로 묻고 답을 돌려준다")
    void ok() throws Exception {
        given(teamAssistantService.ask(1L, 12L, "우리 팀 어때?")).willReturn(new AssistantAnswer("좋아요.", List.of("팀 밸런스 확인"),
                List.of(new AssistantAnswer.Applicant(301, "김바다", "백엔드", 71, null, 75)), List.of()));

        mvc.perform(ask("우리 팀 어때?").header("Authorization", token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("좋아요."))
                .andExpect(jsonPath("$.steps[0]").value("팀 밸런스 확인"))
                .andExpect(jsonPath("$.applicants[0].applicationId").value(301));
    }

    @Test
    @DisplayName("질문이 너무 짧거나 길면 400")
    void invalid() throws Exception {
        mvc.perform(ask("?").header("Authorization", token())).andExpect(status().isBadRequest());
        mvc.perform(ask("가".repeat(201)).header("Authorization", token())).andExpect(status().isBadRequest());

        verify(teamAssistantService, never()).ask(any(), any(), any());
    }

    @Test
    @DisplayName("AI 실패는 503 AI_002, 켜짐 여부는 GET으로 안다")
    void failedAndAvailability() throws Exception {
        given(teamAssistantService.ask(1L, 12L, "우리 팀 어때?")).willThrow(new BusinessException(AiErrorCode.ASSISTANT_FAILED));

        mvc.perform(ask("우리 팀 어때?").header("Authorization", token()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_002"));
        mvc.perform(get("/api/projects/12/assistant").header("Authorization", token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
    }
}
