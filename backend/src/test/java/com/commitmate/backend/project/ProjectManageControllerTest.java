package com.commitmate.backend.project;

import com.commitmate.backend.project.dto.ProjectStatusResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static com.commitmate.backend.support.LoginUser.loginAs;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 수정·삭제·상태 변경 API 응답 코드 (B-6). ApplicationDecisionControllerTest와 같은 방식:
 * 서비스는 가짜, "예외 → HTTP 상태·code 변환"과 요청 검사만 본다.
 *
 * <p>요청자는 X-User-Id 헤더가 아니라 로그인 정보(@AuthenticationPrincipal)로 정한다 (#93 리뷰).
 * 보안 필터를 끈 테스트라 support/LoginUser의 loginAs(n)으로 "n번 회원 로그인"을 흉내 낸다.
 */
@WebMvcTest(ProjectController.class)
@AutoConfigureMockMvc(addFilters = false)
@DisplayName("프로젝트 수정·삭제·상태 변경 API 응답 코드 (B-6)")
class ProjectManageControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean ProjectService projectService;
    @MockitoBean ProjectManageService projectManageService;

    static final String UPDATE_BODY = """
            {
              "title": "새 제목",
              "description": "새 설명",
              "fields": ["WEB"],
              "deadline": "2099-01-01",
              "startDate": "2099-01-02",
              "endDate": "2099-02-01",
              "weeklyHours": 10,
              "timeSlots": ["WEEKEND"],
              "roles": [{"role": "BACKEND", "capacity": 2}],
              "skills": [{"skillId": 1, "required": true}]
            }
            """;

    @Test @DisplayName("수정 성공 → 200")
    void updateOk() throws Exception {
        mvc.perform(put("/api/projects/3").with(loginAs(1))
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isOk());

        verify(projectManageService).update(eq(1L), eq(3L), any());
    }

    @Test @DisplayName("X-User-Id 헤더로 남의 번호를 보내도 무시하고 로그인한 회원으로 처리한다")
    void ignoresUserIdHeader() throws Exception {
        mvc.perform(delete("/api/projects/3").with(loginAs(1)).header("X-User-Id", 2))
                .andExpect(status().isNoContent());

        verify(projectManageService).delete(1L, 3L);   // 헤더의 2가 아니라 로그인한 1번
    }

    @Test @DisplayName("수정: 제목 비었음 → 400, 서비스는 안 불린다")
    void updateInvalid() throws Exception {
        mvc.perform(put("/api/projects/3").with(loginAs(1))
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY.replace("새 제목", " ")))
                .andExpect(status().isBadRequest());

        verify(projectManageService, never()).update(any(), any(), any());
    }

    @Test @DisplayName("수정: 사용 중인 역할 삭제 → 409 PROJECT_016")
    void updateRoleInUse() throws Exception {
        given(projectManageService.update(any(), any(), any()))
                .willThrow(new ProjectException(ProjectErrorCode.ROLE_IN_USE));

        mvc.perform(put("/api/projects/3").with(loginAs(1))
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROJECT_016"));
    }

    @Test @DisplayName("삭제 성공 → 204")
    void deleteOk() throws Exception {
        mvc.perform(delete("/api/projects/3").with(loginAs(1)))
                .andExpect(status().isNoContent());

        verify(projectManageService).delete(1L, 3L);
    }

    @Test @DisplayName("삭제: 팀원 있음 → 409 PROJECT_013")
    void deleteHasMembers() throws Exception {
        willThrow(new ProjectException(ProjectErrorCode.HAS_MEMBERS)).given(projectManageService).delete(any(), any());

        mvc.perform(delete("/api/projects/3").with(loginAs(1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROJECT_013"));
    }

    @Test @DisplayName("삭제: 팀장 아님 → 403 PROJECT_012")
    void deleteNotLeader() throws Exception {
        willThrow(new ProjectException(ProjectErrorCode.NOT_LEADER)).given(projectManageService).delete(any(), any());

        mvc.perform(delete("/api/projects/3").with(loginAs(2)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PROJECT_012"));
    }

    @Test @DisplayName("상태 변경 성공 → 200 + 새 상태·자동 거절 수")
    void changeStatusOk() throws Exception {
        given(projectManageService.changeStatus(1L, 3L, ProjectStatus.CLOSED))
                .willReturn(new ProjectStatusResponse(3L, ProjectStatus.CLOSED, 2));

        mvc.perform(patch("/api/projects/3/status").with(loginAs(1))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"CLOSED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectId").value(3))
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.autoRejectedCount").value(2));
    }

    @Test @DisplayName("상태 변경: 순서 안 맞음 → 409 PROJECT_014")
    void changeStatusInvalid() throws Exception {
        given(projectManageService.changeStatus(any(), any(), any()))
                .willThrow(new ProjectException(ProjectErrorCode.INVALID_STATUS_TRANSITION));

        mvc.perform(patch("/api/projects/3/status").with(loginAs(1))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"IN_PROGRESS\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROJECT_014"));
    }

    @Test @DisplayName("상태 변경: status 없음 → 400")
    void changeStatusMissing() throws Exception {
        mvc.perform(patch("/api/projects/3/status").with(loginAs(1))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }
}
