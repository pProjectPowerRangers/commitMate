package com.commitmate.backend.notification.dto;

/** 읽지 않은 알림 수 (D-9). GET /api/notifications/unread-count → { "count": 3 } */
public record UnreadCountResponse(long count) {
}
