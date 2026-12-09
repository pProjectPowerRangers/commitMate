package com.commitmate.backend.application;

import com.commitmate.backend.application.dto.ApplicationResponse;
import com.commitmate.backend.project.ProjectErrorCode;
import com.commitmate.backend.project.ProjectException;
import com.commitmate.backend.skill.SkillCategory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static com.commitmate.backend.support.LoginUser.loginAs;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ApplicationController.class)
@AutoConfigureMockMvc(addFilters = false)
@DisplayName("지원 API 응답 코드 (C-2)")
class ApplicationControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean ApplicationService applicationService;

    static final String BODY = """
            {"role": "BACKEND", "motivation": "동기"}
            """;

    @Test @DisplayName("지원 성공 → 201 + Location 헤더")
    void applyCreated() throws Exception {
        given(applicationService.apply(eq(2L), eq(10L), any())).willReturn(new ApplicationResponse(
                5L, 10L, SkillCategory.BACKEND, ApplicationStatus.PENDING, "동기", LocalDateTime.of(2026, 12, 2, 10, 0)));

        mvc.perform(post("/api/projects/10/applications").with(loginAs(2))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/applications/5"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test @DisplayName("이미 지원 → 409 APPLY_005")
    void duplicateConflict() throws Exception {
        given(applicationService.apply(any(), any(), any()))
                .willThrow(new ApplyException(ApplyErrorCode.ALREADY_APPLIED));

        mvc.perform(post("/api/projects/10/applications").with(loginAs(2))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPLY_005"));
    }

    @Test @DisplayName("프로젝트 없음 → 404 PROJECT_001 (B-1 에러 코드 그대로)")
    void projectNotFound() throws Exception {
        given(applicationService.apply(any(), any(), any()))
                .willThrow(new ProjectException(ProjectErrorCode.PROJECT_NOT_FOUND));

        mvc.perform(post("/api/projects/999/applications").with(loginAs(2))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PROJECT_001"));
    }

    @Test @DisplayName("동기 500자 초과 → 400 APPLY_011, 엔티티 메시지를 그대로 보여 줌")
    void motivationTooLong() throws Exception {
        given(applicationService.apply(any(), any(), any()))
                .willThrow(new ApplyException(ApplyErrorCode.INVALID_MOTIVATION, "지원 동기는 500자 이내로 입력해 주세요 (지금 501자)"));

        mvc.perform(post("/api/projects/10/applications").with(loginAs(2))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("APPLY_011"))
                .andExpect(jsonPath("$.message").value("지원 동기는 500자 이내로 입력해 주세요 (지금 501자)"));
    }

    @Test @DisplayName("역할 빠짐 → 400 COMMON_001, 메시지는 \"필드: 이유\" 모양 (@Valid)")
    void missingRole() throws Exception {
        mvc.perform(post("/api/projects/10/applications").with(loginAs(2))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motivation\": \"동기\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("role: ")));
    }

    @Test @DisplayName("JSON 문법 오류 → 400 COMMON_001 \"요청 형식이 올바르지 않습니다.\"")
    void brokenJson() throws Exception {
        mvc.perform(post("/api/projects/10/applications").with(loginAs(2))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andExpect(jsonPath("$.message").value("요청 형식이 올바르지 않습니다."));
    }

    @Test @DisplayName("없는 역할 이름(enum에 없는 값) → 400 COMMON_001")
    void unknownRole() throws Exception {
        mvc.perform(post("/api/projects/10/applications").with(loginAs(2))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"CHEF\", \"motivation\": \"동기\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
    }

    @Test @DisplayName("취소 성공 → 204")
    void cancelNoContent() throws Exception {
        mvc.perform(delete("/api/applications/5").with(loginAs(2)))
                .andExpect(status().isNoContent());
    }

    @Test @DisplayName("이미 처리된 지원서 취소 → 409 APPLY_008")
    void cancelNotPending() throws Exception {
        willThrow(new InvalidApplicationStateException(ApplicationStatus.APPROVED, "cancel"))
                .given(applicationService).cancel(2L, 5L);

        mvc.perform(delete("/api/applications/5").with(loginAs(2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPLY_008"))
                .andExpect(jsonPath("$.message").value("이미 처리된 지원서입니다."));
    }

    @Test @DisplayName("동시 수정(@Version 충돌) → 409 APPLY_009")
    void optimisticLock() throws Exception {
        willThrow(new ObjectOptimisticLockingFailureException(Application.class, 5L))
                .given(applicationService).cancel(2L, 5L);

        mvc.perform(delete("/api/applications/5").with(loginAs(2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPLY_009"));
    }

    @Test @DisplayName("IllegalArgumentException → 500 COMMON_004 (공통 규칙: 내부 안전장치가 터진 건 버그)")
    void illegalArgumentIsServerError() throws Exception {
        given(applicationService.apply(any(), any(), any()))
                .willThrow(new IllegalArgumentException("내부 계산 오류"));

        mvc.perform(post("/api/projects/10/applications").with(loginAs(2))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("COMMON_004"));
    }
}
