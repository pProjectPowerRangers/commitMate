package com.commitmate.backend.application;

import com.commitmate.backend.application.dto.ApplicationDecisionResponse;
import com.commitmate.backend.global.config.SecurityConfig;
import com.commitmate.backend.project.ProjectErrorCode;
import com.commitmate.backend.project.ProjectException;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.team.TeamErrorCode;
import com.commitmate.backend.team.TeamException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 승인·거절 API 응답 코드 (C-3). ApplicationControllerTest(C-2)와 같은 방식: 서비스는 가짜, 상태 코드와 code만 본다.
 */
@WebMvcTest(ApplicationController.class)
// @WebMvcTest는 보안 설정을 자동으로 안 넣어 줌 → 직접 넣어야 '전부 허용'이 적용돼 401/403 없이 테스트됨
// (#56에서 TempSecurityConfig → SecurityConfig로 통합)
@Import(SecurityConfig.class)
@DisplayName("승인·거절 API 응답 코드 (C-3)")
class ApplicationDecisionControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean ApplicationService applicationService; // // 컨트롤러만 띄우고 서비스는 가짜 → DB 없이 "예외 → HTTP 상태·code 변환"만 확인

    @Test @DisplayName("승인 성공 → 200 + 새 상태·프로젝트 상태·자동 거절 수")
    void approveOk() throws Exception {
        given(applicationService.approve(1L, 5L))   // // approve(1L, 5L)가 호출되면 이 응답을 돌려주라고 가짜 서비스에 미리 정해 둠
                .willReturn(new ApplicationDecisionResponse(5L, ApplicationStatus.APPROVED, ProjectStatus.CLOSED, 2));

        mvc.perform(post("/api/applications/5/approve").header("X-User-Id", 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.applicationId").value(5))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.projectStatus").value("CLOSED"))
                .andExpect(jsonPath("$.autoRejectedCount").value(2));
    }

    @Test @DisplayName("거절 성공 → 200 REJECTED")
    void rejectOk() throws Exception {
        given(applicationService.reject(1L, 5L))
                .willReturn(new ApplicationDecisionResponse(5L, ApplicationStatus.REJECTED, ProjectStatus.RECRUITING, 0));

        mvc.perform(post("/api/applications/5/reject").header("X-User-Id", 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }

    @Test @DisplayName("팀장 아님 → 403 APPLY_014")
    void notLeader() throws Exception {
        // 서비스가 가짜라 헤더 값(2)이 팀장인지는 실제로 검사하지 않음. "NOT_LEADER 예외 → 403 APPLY_014" 변환만 확인
        given(applicationService.approve(any(), any())).willThrow(new ApplyException(ApplyErrorCode.NOT_LEADER));

        mvc.perform(post("/api/applications/5/approve").header("X-User-Id", 2))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("APPLY_014"));
    }

    @Test @DisplayName("정원 찬 역할 → 409 PROJECT_008 (B-1 에러 코드 그대로)")
    void roleFull() throws Exception {
        given(applicationService.approve(any(), any())).willThrow(new ProjectException(ProjectErrorCode.ROLE_FULL));

        mvc.perform(post("/api/applications/5/approve").header("X-User-Id", 1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROJECT_008"));
    }

    @Test @DisplayName("이미 처리된 지원서 → 409 APPLY_008")
    void notPending() throws Exception {
        given(applicationService.reject(any(), any()))
                .willThrow(new InvalidApplicationStateException(ApplicationStatus.APPROVED, "reject"));

        mvc.perform(post("/api/applications/5/reject").header("X-User-Id", 1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPLY_008"));
    }

    @Test @DisplayName("이미 팀원 → 409 TEAM_001")
    void alreadyMember() throws Exception {
        given(applicationService.approve(any(), any())).willThrow(new TeamException(TeamErrorCode.ALREADY_MEMBER));

        mvc.perform(post("/api/applications/5/approve").header("X-User-Id", 1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_001"));
    }

    // 두 팀장 요청이 동시에 같은 역할 정원을 바꾸면 @Version이 충돌 → 스프링 예외를 409로 바꾸는지 확인
    @Test @DisplayName("동시 승인으로 @Version 충돌 → 409 APPLY_009")
    void concurrentApprove() throws Exception {
        given(applicationService.approve(any(), any()))
                .willThrow(new ObjectOptimisticLockingFailureException("ProjectRole", 1L));

        mvc.perform(post("/api/applications/5/approve").header("X-User-Id", 1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPLY_009"));
    }

    // TODO(#68 후): JWT 붙으면 X-User-Id 헤더 대신 토큰 → 이 테스트는 "토큰 없음 → 401"로 바뀜
    @Test @DisplayName("X-User-Id 헤더 없음 → 400")
    void missingHeader() throws Exception {
        mvc.perform(post("/api/applications/5/approve"))
                .andExpect(status().isBadRequest());
    }
}
