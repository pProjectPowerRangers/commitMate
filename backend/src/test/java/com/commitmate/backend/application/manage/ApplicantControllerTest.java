package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.application.ApplyErrorCode;
import com.commitmate.backend.application.ApplyException;
import com.commitmate.backend.application.manage.dto.ApplicantListResponse;
import com.commitmate.backend.application.manage.dto.BalanceResponse;
import com.commitmate.backend.matching.ApplicantBadge;
import com.commitmate.backend.project.ProjectErrorCode;
import com.commitmate.backend.project.ProjectException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static com.commitmate.backend.support.LoginUser.loginAs;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 지원자·밸런스 API 응답 모양과 에러 코드 (C-4). 서비스는 가짜, JSON 필드 이름·상태 코드·code만 본다.
 */
@WebMvcTest(ApplicantController.class)
@AutoConfigureMockMvc(addFilters = false) // #68 JWT SecurityConfig는 JwtProvider가 필요해서 Import 대신 보안 필터를 끄고 응답 모양·코드만 확인
@DisplayName("지원자·밸런스 API 응답 (C-4)")
class ApplicantControllerTest {

    static final OffsetDateTime AT = OffsetDateTime.of(2026, 11, 30, 14, 10, 0, 0, ZoneOffset.ofHours(9));

    @Autowired MockMvc mvc;
    @MockitoBean ApplicantQueryService applicantQueryService;
    @MockitoBean BalanceService balanceService;

    @Test @DisplayName("목록 200: 명세의 필드 이름, appliedAt은 +09:00, 기여도 null도 그대로")
    void listOk() throws Exception {
        var card = new ApplicantListResponse.Card(301L,
                new ApplicantListResponse.Applicant(41L, "지원자B", 36.5, 0, 10),
                new ApplicantListResponse.Role(22L, "FRONTEND", "프론트엔드"),
                ApplicationStatus.PENDING, AT, 47, null,
                new ApplicantListResponse.Summary(List.of(new ApplicantListResponse.Have("React", true)), List.of("Java"), true),
                List.of(ApplicantBadge.COVERED_BY_TEAM));
        given(applicantQueryService.list(1L, 12L, "match", null)).willReturn(new ApplicantListResponse(
                12L, "match", ApplicationStatus.PENDING, new ApplicantListResponse.TeamCoverage(60, false), List.of(card)));

        mvc.perform(get("/api/projects/12/applicants").param("sort", "match").with(loginAs(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sort").value("match"))
                .andExpect(jsonPath("$.teamCoverage.score").value(60))
                .andExpect(jsonPath("$.applicants[0].applicant.nickname").value("지원자B"))
                .andExpect(jsonPath("$.applicants[0].applicant.temperature").value(36.5))   // 협업 온도(B-8)
                .andExpect(jsonPath("$.applicants[0].applicant.reviewCount").value(0))     // 받은 평가 수(사용자 테스트 반영)
                .andExpect(jsonPath("$.applicants[0].role.name").value("프론트엔드"))
                .andExpect(jsonPath("$.applicants[0].appliedAt").value("2026-11-30T14:10:00+09:00"))
                .andExpect(jsonPath("$.applicants[0].contribution").isEmpty())
                .andExpect(jsonPath("$.applicants[0].summary.requiredHave[0].fills").value(true))
                .andExpect(jsonPath("$.applicants[0].badges[0]").value("COVERED_BY_TEAM"));
    }

    @Test @DisplayName("밸런스 200: coverage·suggestions·pendingApplicantCount")
    void balanceOk() throws Exception {
        given(balanceService.balance(1L, 12L)).willReturn(new BalanceResponse(12L,
                new BalanceResponse.Coverage(60, false), List.of(), List.of(),
                List.of(new BalanceResponse.Suggestion("ROLE_OPEN", 22L, "프론트엔드 자리가 1개 남았어요.")),
                2, AT));

        mvc.perform(get("/api/projects/12/balance").with(loginAs(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverage.fullyCovered").value(false))
                .andExpect(jsonPath("$.suggestions[0].type").value("ROLE_OPEN"))
                .andExpect(jsonPath("$.pendingApplicantCount").value(2))
                .andExpect(jsonPath("$.calculatedAt").value("2026-11-30T14:10:00+09:00"));
    }

    @Test @DisplayName("팀장 아님 → 403 APPLY_014")
    void notLeader() throws Exception {
        given(balanceService.balance(any(), any()))
                .willThrow(new ApplyException(ApplyErrorCode.NOT_LEADER, "팀장만 팀 밸런스를 볼 수 있습니다."));

        mvc.perform(get("/api/projects/12/balance").with(loginAs(2)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("APPLY_014"))
                .andExpect(jsonPath("$.message").value("팀장만 팀 밸런스를 볼 수 있습니다."));
    }

    @Test @DisplayName("잘못된 sort → 400 APPLY_015")
    void invalidSort() throws Exception {
        given(applicantQueryService.list(any(), any(), any(), any())).willThrow(new ApplyException(ApplyErrorCode.INVALID_SORT));

        mvc.perform(get("/api/projects/12/applicants").param("sort", "score").with(loginAs(1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("APPLY_015"));
    }

    @Test @DisplayName("없는 프로젝트 → 404 PROJECT_001 (B-1 에러 코드 그대로)")
    void projectNotFound() throws Exception {
        given(applicantQueryService.detail(any(), any(), any())).willThrow(new ProjectException(ProjectErrorCode.PROJECT_NOT_FOUND));

        mvc.perform(get("/api/projects/99/applicants/1").with(loginAs(1)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PROJECT_001"));
    }
}
