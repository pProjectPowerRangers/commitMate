package com.commitmate.backend.notification;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 인앱 알림 한 건 (D-9).
 *
 * <ul>
 *   <li>문장(message)은 만들 때 완성해서 저장한다. 나중에 프로젝트 제목이 바뀌어도 "그때 받은 알림"은 그대로 남는다</li>
 *   <li>받는 사람은 사용자 id만 들고 있다 (다른 모듈 엔티티를 직접 참조하지 않음. Application.applicantId와 같은 방식)</li>
 *   <li>projectId: 알림을 눌렀을 때 이동할 프로젝트. 화면이 종류에 따라 상세/관리 화면을 고른다</li>
 *   <li>읽음은 되돌리지 않는다 (읽지 않음으로 바꾸는 기능 없음)</li>
 * </ul>
 */
@Entity
@Table(name = "notification",
        // 상단 종의 "읽지 않은 수"를 30초마다 세므로, 받는 사람 + 읽음 여부로 바로 찾게 한다
        indexes = @Index(name = "idx_notification_recipient_read", columnList = "recipient_id, is_read"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notification {

    /** 알림 문장 최대 길이. 프로젝트 제목·이름이 길어도 들어가게 넉넉히 */
    public static final int MESSAGE_MAX_LENGTH = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recipient_id", nullable = false)
    private Long recipientId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private NotificationType type;

    @Column(nullable = false, length = MESSAGE_MAX_LENGTH)
    private String message;

    @Column(name = "project_id")
    private Long projectId;

    // read는 MySQL 예약어라 컬럼 이름을 is_read로 둔다
    @Column(name = "is_read", nullable = false)
    private boolean read;

    /** 서울 시간 (TimeConfig Clock으로 서비스가 넣어 준다) */
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private Notification(Long recipientId, NotificationType type, String message, Long projectId, LocalDateTime createdAt) {
        this.recipientId = recipientId;
        this.type = type;
        this.message = message;
        this.projectId = projectId;
        this.read = false;
        this.createdAt = createdAt;
    }

    public static Notification create(Long recipientId, NotificationType type, String message, Long projectId,
                                      LocalDateTime createdAt) {
        if (recipientId == null || type == null || message == null || message.isBlank() || createdAt == null) {
            throw new IllegalArgumentException("알림의 받는 사람·종류·문장·시각은 필수입니다.");
        }
        return new Notification(recipientId, type, truncate(message), projectId, createdAt);
    }

    /** 읽음 처리. 이미 읽었으면 아무 일도 없다 (같은 요청을 두 번 보내도 안전) */
    public void markRead() {
        this.read = true;
    }

    public boolean isOwnedBy(Long userId) {
        return recipientId.equals(userId);
    }

    /** 긴 제목 때문에 저장이 실패해서 알림이 통째로 사라지지 않게, 넘치면 잘라서 "…"을 붙인다 (code point 기준) */
    private static String truncate(String message) {
        if (message.codePointCount(0, message.length()) <= MESSAGE_MAX_LENGTH) {
            return message;
        }
        int end = message.offsetByCodePoints(0, MESSAGE_MAX_LENGTH - 1);
        return message.substring(0, end) + "…";
    }
}
