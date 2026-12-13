package com.commitmate.backend.notification;

import com.commitmate.backend.auth.jwt.JwtProvider;
import com.commitmate.backend.global.config.SecurityConfig;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.notification.dto.NotificationResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 인앱 알림 API (D-9). 진짜 SecurityConfig + JwtProvider로 토큰 검사까지 통과시키고, 서비스는 가짜.
 * 확인하는 것: 토큰 없으면 401, 토큰 속 회원 번호만 쓰고 X-User-Id는 무시, JSON 필드 이름, 에러 코드.
 */
@WebMvcTest(NotificationController.class)
@Import({SecurityConfig.class, JwtProvider.class, TimeConfig.class})
@TestPropertySource(properties = {
        "jwt.secret=test-secret-key-for-notification-controller-test-32bytes",
        "jwt.access-token-expiration-minutes=30",
        "cors.allowed-origins=http://localhost:5173"})
@DisplayName("인앱 알림 API (D-9)")
class NotificationControllerTest {

    static final OffsetDateTime AT = OffsetDateTime.of(2026, 12, 11, 14, 10, 0, 0, ZoneOffset.ofHours(9));

    @Autowired MockMvc mvc;
    @Autowired JwtProvider jwtProvider;
    @MockitoBean NotificationService notificationService;

    String bearer(long userId) {
        return "Bearer " + jwtProvider.createAccessToken(userId);
    }

    @Test @DisplayName("토큰 없음 → 401 AUTH_001 (X-User-Id만 보내도 마찬가지)")
    void unauthorized() throws Exception {
        mvc.perform(get("/api/notifications/unread-count").header("X-User-Id", 7))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));
        then(notificationService).should(never()).countUnread(anyLong());
    }

    @Test @DisplayName("목록 200: 토큰 속 번호(7)로 조회하고 X-User-Id(1)는 무시, 필드 이름과 +09:00 시각")
    void list() throws Exception {
        given(notificationService.getMyNotifications(7L)).willReturn(List.of(new NotificationResponse(
                31L, NotificationType.APPLICATION_APPROVED, "'CommitMate' 지원이 승인됐어요.", 12L, false, AT)));

        mvc.perform(get("/api/notifications").header("Authorization", bearer(7)).header("X-User-Id", 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].notificationId").value(31))
                .andExpect(jsonPath("$[0].type").value("APPLICATION_APPROVED"))
                .andExpect(jsonPath("$[0].message").value("'CommitMate' 지원이 승인됐어요."))
                .andExpect(jsonPath("$[0].projectId").value(12))
                .andExpect(jsonPath("$[0].read").value(false))
                .andExpect(jsonPath("$[0].createdAt").value("2026-12-11T14:10:00+09:00"));
    }

    @Test @DisplayName("읽지 않은 수 200: { count }")
    void unreadCount() throws Exception {
        given(notificationService.countUnread(7L)).willReturn(3L);

        mvc.perform(get("/api/notifications/unread-count").header("Authorization", bearer(7)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(3));
    }

    @Test @DisplayName("읽음 처리 204: 토큰 속 번호로 처리")
    void markRead() throws Exception {
        mvc.perform(patch("/api/notifications/31/read").header("Authorization", bearer(7)))
                .andExpect(status().isNoContent());
        then(notificationService).should().markRead(7L, 31L);
    }

    @Test @DisplayName("전체 읽음: 토큰 없으면 401, 로그인하면 토큰 속 회원만 처리하고 204")
    void markAllRead() throws Exception {
        mvc.perform(patch("/api/notifications/read-all").header("X-User-Id", 1))
                .andExpect(status().isUnauthorized());
        then(notificationService).should(never()).markAllRead(anyLong());

        mvc.perform(patch("/api/notifications/read-all").header("Authorization", bearer(7)).header("X-User-Id", 1))
                .andExpect(status().isNoContent());
        then(notificationService).should().markAllRead(7L);
    }

    @Test @DisplayName("읽음 처리: 남의 알림 → 403 NOTIFICATION_002, 없음 → 404 NOTIFICATION_001")
    void markReadErrors() throws Exception {
        willThrow(new NotificationException(NotificationErrorCode.NOT_RECIPIENT))
                .given(notificationService).markRead(7L, 40L);
        willThrow(new NotificationException(NotificationErrorCode.NOTIFICATION_NOT_FOUND))
                .given(notificationService).markRead(7L, 41L);

        mvc.perform(patch("/api/notifications/40/read").header("Authorization", bearer(7)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_002"));
        mvc.perform(patch("/api/notifications/41/read").header("Authorization", bearer(7)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_001"));
    }
}
