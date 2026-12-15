package com.commitmate.backend.application;

import com.commitmate.backend.project.ProjectController;
import com.commitmate.backend.project.ProjectManageService;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.ProjectStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static com.commitmate.backend.support.LoginUser.loginAs;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-6: 프로젝트 수정·상태 변경(ProjectController)에서 @Version 충돌이 나도 500이 아니라 409 APPLY_009로 나가는지.
 *
 * <p>수정·마감이 승인·거절과 겹치면 ProjectRole·Application의 @Version이 충돌할 수 있다.
 * 이 예외를 409로 바꾸는 ApplicationExceptionHandler가 application 패키지에만 적용되면
 * 공통 핸들러의 Exception.class에 걸려 500이 된다 → 범위에 ProjectController를 넣었다.
 */
@WebMvcTest(ProjectController.class)
@AutoConfigureMockMvc(addFilters = false)
@DisplayName("C-6 프로젝트 API의 낙관적 락 충돌 → 409")
class ApplicationExceptionHandlerScopeTest {

    @Autowired MockMvc mvc;
    @MockitoBean ProjectService projectService;
    @MockitoBean ProjectManageService projectManageService;

    @Test @DisplayName("상태 변경 중 @Version 충돌 → 409 APPLY_009")
    void changeStatusConflict() throws Exception {
        given(projectManageService.changeStatus(any(), any(), any()))
                .willThrow(new ObjectOptimisticLockingFailureException(Application.class, 1L));

        mvc.perform(patch("/api/projects/3/status").with(loginAs(1))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"" + ProjectStatus.CLOSED + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPLY_009"));
    }
}
