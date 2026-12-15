package com.commitmate.backend.notification.dto;

import com.commitmate.backend.notification.Notification;
import com.commitmate.backend.notification.NotificationType;

import java.time.OffsetDateTime;
import java.time.ZoneId;

/** 알림 목록 한 줄 (D-9). GET /api/notifications */
public record NotificationResponse(
        Long notificationId,
        NotificationType type,
        String message,
        Long projectId,          // 이동할 프로젝트. 없으면 null
        boolean read,
        OffsetDateTime createdAt // "2026-12-11T14:10:00+09:00" (마이페이지와 같은 형식)
) {

    public static NotificationResponse of(Notification notification, ZoneId zone) {
        return new NotificationResponse(
                notification.getId(),
                notification.getType(),
                notification.getMessage(),
                notification.getProjectId(),
                notification.isRead(),
                notification.getCreatedAt().atZone(zone).toOffsetDateTime());
    }
}
