package com.commitmate.backend.mypage;

import com.commitmate.backend.application.ApplicationService;
import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.application.dto.MyApplicationResponse;
import com.commitmate.backend.auth.jwt.JwtProvider;
import com.commitmate.backend.global.config.SecurityConfig;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.team.dto.MyTeamResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 마이페이지 API (D-5). 진짜 SecurityConfig + JwtProvider로 토큰 검사까지 통과시키고, 서비스는 가짜.
 * 확인하는 것: 토큰 없으면 401, 토큰 속 회원 번호만 쓰고 X-User-Id는 무시, JSON 필드 이름과 +09:00 시각.
 */
@WebMvcTest(MyPageController.class)
@Import({SecurityConfig.class, JwtProvider.class, TimeConfig.class})
@TestPropertySource(properties = {
        "jwt.secret=test-secret-key-for-mypage-controller-test-32bytes",
        "jwt.access-token-expiration-minutes=30",
        "cors.allowed-origins=http://localhost:5173"})
@DisplayName("마이페이지 API (D-5)")
class MyPageControllerTest {

    static final OffsetDateTime AT = OffsetDateTime.of(2026, 12, 8, 14, 10, 0, 0, ZoneOffset.ofHours(9));

    @Autowired MockMvc mvc;
    @Autowired JwtProvider jwtProvider;
    @MockitoBean ProjectService projectService;
    @MockitoBean ApplicationService applicationService;
    @MockitoBean TeamService teamService;

    String bearer(long userId) {
        return "Bearer " + jwtProvider.createAccessToken(userId);
    }

    @Test @DisplayName("토큰 없음 → 401 AUTH_001 (X-User-Id만 보내도 마찬가지)")
    void unauthorized() throws Exception {
        mvc.perform(get("/api/users/me/applications").header("X-User-Id", 7))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));
        then(applicationService).should(never()).getMyApplications(anyLong());
    }

    @Test @DisplayName("내 지원 내역 200: 토큰 속 번호(7)로 조회하고 X-User-Id(1)는 무시")
    void myApplications() throws Exception {
        given(applicationService.getMyApplications(7L)).willReturn(List.of(new MyApplicationResponse(301L,
                new MyApplicationResponse.ProjectInfo(12L, "CommitMate", ProjectStatus.RECRUITING, LocalDate.of(2026, 12, 20)),
                SkillCategory.FRONTEND, ApplicationStatus.APPROVED, AT)));

        mvc.perform(get("/api/users/me/applications").header("Authorization", bearer(7)).header("X-User-Id", 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].applicationId").value(301))
                .andExpect(jsonPath("$[0].project.title").value("CommitMate"))
                .andExpect(jsonPath("$[0].project.status").value("RECRUITING"))
                .andExpect(jsonPath("$[0].project.deadline").value("2026-12-20"))
                .andExpect(jsonPath("$[0].role").value("FRONTEND"))
                .andExpect(jsonPath("$[0].status").value("APPROVED"))
                .andExpect(jsonPath("$[0].appliedAt").value("2026-12-08T14:10:00+09:00"));
    }

    @Test @DisplayName("소속 팀 200: 필드 이름, 서울 시간대로 조회")
    void myTeams() throws Exception {
        given(teamService.getMyTeams(any(), any())).willReturn(List.of(new MyTeamResponse(5L,
                new MyTeamResponse.ProjectInfo(12L, "CommitMate", ProjectStatus.CLOSED,
                        LocalDate.of(2026, 12, 21), LocalDate.of(2027, 1, 31)),
                SkillCategory.BACKEND, false, AT, 4)));

        mvc.perform(get("/api/users/me/teams").header("Authorization", bearer(7)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].teamId").value(5))
                .andExpect(jsonPath("$[0].project.status").value("CLOSED"))
                .andExpect(jsonPath("$[0].myRole").value("BACKEND"))
                .andExpect(jsonPath("$[0].leader").value(false))
                .andExpect(jsonPath("$[0].joinedAt").value("2026-12-08T14:10:00+09:00"))
                .andExpect(jsonPath("$[0].memberCount").value(4));
        then(teamService).should().getMyTeams(7L, TimeConfig.SEOUL);
    }

    @Test @DisplayName("내가 만든 프로젝트 200: 빈 목록이면 []")
    void myProjects() throws Exception {
        given(projectService.getMyProjects(7L)).willReturn(List.of());

        mvc.perform(get("/api/users/me/projects").header("Authorization", bearer(7)))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }
}
