package com.commitmate.backend.project.review;

import com.commitmate.backend.project.review.dto.ReviewResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static com.commitmate.backend.support.LoginUser.loginAs;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 평가·온도 API 응답 코드 (B-8). 서비스는 가짜, "요청 검사 + 예외 → HTTP 상태·code 변환"만 본다.
 */
@WebMvcTest(ReviewController.class)
@AutoConfigureMockMvc(addFilters = false)
@DisplayName("평가·온도 API 응답 코드 (B-8)")
class ReviewControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean ReviewService reviewService;
    @MockitoBean CollabTemperatureService temperatureService;

    static final String BODY = """
            { "revieweeId": 7, "praises": ["FINISHES_TASKS", "CLEAN_CODE"], "regrets": [] }
            """;

    @Test @DisplayName("평가 성공 → 201, 로그인한 회원이 평가자")
    void writeCreated() throws Exception {
        given(reviewService.write(eq(1L), eq(3L), any())).willReturn(new ReviewResponse(10L, 3L, 7L,
                List.of(new ReviewResponse.Keyword("FINISHES_TASKS", "맡은 일을 끝까지 해요")), List.of()));

        mvc.perform(post("/api/projects/3/reviews").with(loginAs(1))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reviewId").value(10))
                .andExpect(jsonPath("$.praises[0].label").value("맡은 일을 끝까지 해요"));
    }

    @Test @DisplayName("평가받을 사람이 없음 → 400, 서비스는 안 불린다")
    void missingReviewee() throws Exception {
        mvc.perform(post("/api/projects/3/reviews").with(loginAs(1))
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"praises\": [\"CLEAN_CODE\"] }"))
                .andExpect(status().isBadRequest());

        verify(reviewService, never()).write(any(), any(), any());
    }

    @Test @DisplayName("없는 키워드 이름 → 400 COMMON_001")
    void unknownKeyword() throws Exception {
        mvc.perform(post("/api/projects/3/reviews").with(loginAs(1))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY.replace("CLEAN_CODE", "NICE")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
    }

    @Test @DisplayName("이미 평가함 → 409 REVIEW_002, 팀원 아님 → 403 REVIEW_003")
    void errors() throws Exception {
        given(reviewService.write(eq(1L), eq(3L), any())).willThrow(new ReviewException(ReviewErrorCode.ALREADY_REVIEWED));
        given(reviewService.write(eq(2L), eq(3L), any())).willThrow(new ReviewException(ReviewErrorCode.NOT_TEAM_MEMBER));

        mvc.perform(post("/api/projects/3/reviews").with(loginAs(1))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REVIEW_002"));
        mvc.perform(post("/api/projects/3/reviews").with(loginAs(2))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REVIEW_003"));
    }

    @Test @DisplayName("프로필 온도는 보는 사람과 프로필 주인을 같이 넘긴다 (아쉬움은 본인에게만)")
    void temperature() throws Exception {
        mvc.perform(get("/api/users/5/temperature").with(loginAs(1)))
                .andExpect(status().isOk());

        verify(temperatureService).get(1L, 5L);
    }

    @Test @DisplayName("키워드 목록: 칭찬 10개(분류 포함), 아쉬움 8개, 종류별 최대 3개")
    void keywords() throws Exception {
        mvc.perform(get("/api/reviews/keywords").with(loginAs(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.praises.length()").value(10))
                .andExpect(jsonPath("$.praises[0].group").value("ATTITUDE"))
                .andExpect(jsonPath("$.regrets.length()").value(8))
                .andExpect(jsonPath("$.maxPerKind").value(3));
    }
}
