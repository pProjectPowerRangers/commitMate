package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.ApplyErrorCode;
import com.commitmate.backend.application.ApplyException;
import com.commitmate.backend.application.manage.dto.ApplicantDetailResponse;
import com.commitmate.backend.application.manage.dto.ApplicantListResponse;
import com.commitmate.backend.application.manage.dto.MyMatchResponse;
import com.commitmate.backend.matching.SkillEffect;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static com.commitmate.backend.support.LoginUser.loginAs;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 내 매칭 미리보기 API 응답 모양 (C-9). 서비스는 가짜, JSON 필드 이름·상태 코드만 본다.
 * 로그인 필수(401)는 SecurityConfig 규칙이라 여기선 보안 필터를 끈다 (ApplicantControllerTest와 같은 이유).
 */
@WebMvcTest(MyMatchController.class)
@AutoConfigureMockMvc(addFilters = false)
@DisplayName("내 매칭 미리보기 API 응답 (C-9)")
class MyMatchControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean MyMatchService myMatchService;

    @Test @DisplayName("200: viewer·matchScore·scores·contribution·coverage·skills·reasons")
    void ok() throws Exception {
        given(myMatchService.myMatch(7L, 12L)).willReturn(new MyMatchResponse(12L, MyMatchResponse.Viewer.CANDIDATE,
                true, 47, new ApplicantDetailResponse.Scores(55, 0, 72), 100, false,
                new ApplicantDetailResponse.Coverage(60, 100),
                List.of(new ApplicantDetailResponse.SkillRow(3L, "React", "REQUIRED", 2, 3, 0, SkillEffect.FILLS)),
                new ApplicantListResponse.Summary(List.of(new ApplicantListResponse.Have("React", true)), List.of("Java"), true),
                List.of("팀에 없는 React를 채워요")));

        mvc.perform(get("/api/projects/12/my-match").with(loginAs(7)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewer").value("CANDIDATE"))
                .andExpect(jsonPath("$.hasSkills").value(true))
                .andExpect(jsonPath("$.matchScore").value(47))
                .andExpect(jsonPath("$.scores.availability").value(72))
                .andExpect(jsonPath("$.contribution").value(100))
                .andExpect(jsonPath("$.teamFullyCovered").value(false))
                .andExpect(jsonPath("$.coverage.after").value(100))
                .andExpect(jsonPath("$.skills[0].effect").value("FILLS"))
                .andExpect(jsonPath("$.summary.requiredMissing[0]").value("Java"))
                .andExpect(jsonPath("$.reasons[0]").value("팀에 없는 React를 채워요"));
    }

    @Test @DisplayName("팀장이 보면 contribution·coverage가 null로 그대로 나간다")
    void leaderNulls() throws Exception {
        given(myMatchService.myMatch(1L, 12L)).willReturn(new MyMatchResponse(12L, MyMatchResponse.Viewer.LEADER,
                true, 80, new ApplicantDetailResponse.Scores(80, 100, 60), null, false, null, List.of(),
                new ApplicantListResponse.Summary(List.of(), List.of(), true), List.of()));

        mvc.perform(get("/api/projects/12/my-match").with(loginAs(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewer").value("LEADER"))
                .andExpect(jsonPath("$.contribution").isEmpty())
                .andExpect(jsonPath("$.coverage").isEmpty());
    }

    @Test @DisplayName("회원 없음 → 404 APPLY_013")
    void userNotFound() throws Exception {
        given(myMatchService.myMatch(9L, 12L)).willThrow(new ApplyException(ApplyErrorCode.APPLICANT_NOT_FOUND));

        mvc.perform(get("/api/projects/12/my-match").with(loginAs(9)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("APPLY_013"));
    }
}
