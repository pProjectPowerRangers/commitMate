package com.commitmate.backend.notification;

import com.commitmate.backend.notification.dto.NotificationResponse;
import com.commitmate.backend.notification.dto.UnreadCountResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 인앱 알림 (D-9). 로그인 필요, 사용자는 토큰(JWT 필터가 넣은 번호)으로 정해진다.
 */
@Tag(name = "Notification", description = "인앱 알림")
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @Operation(summary = "내 알림 목록", description = "최근 50개, 최근 것 먼저. 읽은 알림 포함.")
    @GetMapping
    public List<NotificationResponse> myNotifications(@Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return notificationService.getMyNotifications(userId);
    }

    @Operation(summary = "읽지 않은 알림 수", description = "상단 종 배지용. 화면이 30초마다 부른다.")
    @GetMapping("/unread-count")
    public UnreadCountResponse unreadCount(@Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return new UnreadCountResponse(notificationService.countUnread(userId));
    }

    @Operation(summary = "내 알림 전체 읽음 처리", description = "최근 50개 이전 알림 포함. 읽지 않은 알림이 없어도 204.")
    @PatchMapping("/read-all")
    public ResponseEntity<Void> markAllRead(@Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        notificationService.markAllRead(userId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "알림 읽음 처리", description = "이미 읽은 알림이어도 204. 없으면 404, 남의 알림이면 403.")
    @PatchMapping("/{notificationId}/read")
    public ResponseEntity<Void> markRead(@Parameter(hidden = true) @AuthenticationPrincipal Long userId,
                                         @PathVariable Long notificationId) {
        notificationService.markRead(userId, notificationId);
        return ResponseEntity.noContent().build();
    }
}
