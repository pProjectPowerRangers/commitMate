package com.commitmate.backend.collab;

import com.commitmate.backend.auth.jwt.JwtProvider;
import com.commitmate.backend.collab.dto.AttendanceResponse;
import com.commitmate.backend.collab.dto.LinkCategoryRequest;
import com.commitmate.backend.collab.dto.LinkCategoryResponse;
import com.commitmate.backend.collab.dto.LinkRequest;
import com.commitmate.backend.collab.dto.LinkResponse;
import com.commitmate.backend.collab.dto.MeetingCreateRequest;
import com.commitmate.backend.global.config.SecurityConfig;
import com.commitmate.backend.global.config.TimeConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 협업 공간 API. 진짜 SecurityConfig + JwtProvider로 토큰 검사까지 통과시키고, 서비스는 가짜.
 * 확인하는 것: 토큰 없으면 401, 토큰 속 회원 번호를 쓰는지, 상태 코드와 JSON 모양, 입력 검사 400.
 */
@WebMvcTest(WorkspaceController.class)
@Import({SecurityConfig.class, JwtProvider.class, TimeConfig.class})
@TestPropertySource(properties = {
        "jwt.secret=test-secret-key-for-workspace-controller-test-32b",
        "jwt.access-token-expiration-minutes=30",
        "cors.allowed-origins=http://localhost:5173"})
@DisplayName("협업 공간 API")
class WorkspaceControllerTest {

    @Autowired MockMvc mvc;
    @Autowired JwtProvider jwtProvider;
    @MockitoBean WorkspaceService workspaceService;
    @MockitoBean TeamMeetingService meetingService;
    @MockitoBean LinkCategoryService linkCategoryService;

    String bearer(long userId) {
        return "Bearer " + jwtProvider.createAccessToken(userId);
    }

    @Test @DisplayName("토큰 없음 → 401")
    void unauthorized() throws Exception {
        mvc.perform(get("/api/workspaces")).andExpect(status().isUnauthorized());
        then(workspaceService).should(never()).getMyWorkspaces(anyLong());
    }

    @Test @DisplayName("모임 추가 201·하루 삭제 204, 첫 날짜가 없으면 400")
    void meetings() throws Exception {
        mvc.perform(post("/api/workspaces/12/meetings").header("Authorization", bearer(7))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstDate\":\"2027-01-14\",\"startHour\":19,\"endHour\":21,\"weekly\":true}"))
                .andExpect(status().isCreated());
        then(meetingService).should().create(12L, 7L, new MeetingCreateRequest(LocalDate.of(2027, 1, 14), 19, 21, true));

        mvc.perform(delete("/api/workspaces/12/meetings/3?skipDate=2027-01-12").header("Authorization", bearer(7)))
                .andExpect(status().isNoContent());
        then(meetingService).should().remove(12L, 3L, 7L, LocalDate.of(2027, 1, 12));

        mvc.perform(post("/api/workspaces/12/meetings").header("Authorization", bearer(7))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"startHour\":19,\"endHour\":21,\"weekly\":true}"))
                .andExpect(status().isBadRequest());
    }

    @Test @DisplayName("링크 추가 201: 토큰 속 번호로 추가하고 만든 링크를 돌려준다")
    void addLink() throws Exception {
        given(workspaceService.addLink(12L, 7L, new LinkRequest("GitHub 저장소", "https://github.com/a/b", 5L)))
                .willReturn(new LinkResponse(3L, "GitHub 저장소", "https://github.com/a/b", 5L, 7L));

        mvc.perform(post("/api/workspaces/12/links").header("Authorization", bearer(7))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"GitHub 저장소\",\"url\":\"https://github.com/a/b\",\"categoryId\":5}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(3))
                .andExpect(jsonPath("$.title").value("GitHub 저장소"));
    }

    @Test @DisplayName("카테고리 만들기 201, 삭제 204, 이름이 비었거나 20자를 넘으면 400")
    void linkCategories() throws Exception {
        given(linkCategoryService.add(12L, 7L, new LinkCategoryRequest("발표 자료"))).willReturn(new LinkCategoryResponse(5L, "발표 자료"));
        mvc.perform(post("/api/workspaces/12/link-categories").header("Authorization", bearer(7))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"발표 자료\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(5));
        mvc.perform(delete("/api/workspaces/12/link-categories/5").header("Authorization", bearer(7)))
                .andExpect(status().isNoContent());
        then(linkCategoryService).should().delete(12L, 5L, 7L);

        for (String name : List.of(" ", "가".repeat(21))) {
            mvc.perform(put("/api/workspaces/12/link-categories/5").header("Authorization", bearer(7))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\"}"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test @DisplayName("제목이 비어 있으면 400 COMMON_001, 서비스는 부르지 않는다")
    void blankTitle() throws Exception {
        mvc.perform(post("/api/workspaces/12/links").header("Authorization", bearer(7))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\" \",\"url\":\"https://github.com/a/b\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        then(workspaceService).should(never()).addLink(anyLong(), anyLong(), any());
    }

    @Test @DisplayName("팀원이 아니면 403 COLLAB_001")
    void notMember() throws Exception {
        given(workspaceService.checkIn(12L, 9L)).willThrow(new CollabException(CollabErrorCode.NOT_TEAM_MEMBER));

        mvc.perform(post("/api/workspaces/12/attendance").header("Authorization", bearer(9)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COLLAB_001"));
    }

    @Test @DisplayName("체크인 200: 날짜와 +09:00 시각")
    void checkIn() throws Exception {
        given(workspaceService.checkIn(12L, 7L)).willReturn(new AttendanceResponse.Record(7L, LocalDate.of(2026, 12, 17),
                OffsetDateTime.of(2026, 12, 17, 13, 5, 0, 0, ZoneOffset.ofHours(9))));

        mvc.perform(post("/api/workspaces/12/attendance").header("Authorization", bearer(7)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-12-17"))
                .andExpect(jsonPath("$.checkedAt").value("2026-12-17T13:05:00+09:00"));
    }

    @Test @DisplayName("링크 삭제 204, 가능 시간 저장 204")
    void noContent() throws Exception {
        mvc.perform(delete("/api/workspaces/12/links/3").header("Authorization", bearer(7)))
                .andExpect(status().isNoContent());
        mvc.perform(put("/api/workspaces/12/availability/me").header("Authorization", bearer(7))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slots\":\"" + "0".repeat(105) + "\"}"))
                .andExpect(status().isNoContent());
        then(workspaceService).should().deleteLink(12L, 3L, 7L);
    }
}
