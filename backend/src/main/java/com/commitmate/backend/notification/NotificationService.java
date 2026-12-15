package com.commitmate.backend.notification;

import com.commitmate.backend.notification.dto.NotificationResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 인앱 알림 (D-9): 만들기, 내 알림 보기, 읽지 않은 수, 읽음 처리.
 *
 * <p>알림을 "언제" 만드는지는 이 클래스가 모른다. 지원·승인·거절 이벤트(C-8)를 받는 리스너가
 * {@link #notify}를 부른다 → {@link NotificationEventListener} 참고.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final Clock clock;

    /**
     * 알림 한 건을 저장한다.
     *
     * <p>REQUIRES_NEW: 이 메서드는 승인 트랜잭션이 커밋된 "뒤"(AFTER_COMMIT)에 불린다.
     * 그 시점에도 끝난 트랜잭션이 스레드에 남아 있을 수 있어서, 기본값(REQUIRED)이면 거기에 끼어들어
     * INSERT가 커밋되지 않고 사라진다. 그래서 항상 새 트랜잭션에서 저장한다.
     * 알림 저장이 실패해도 이미 커밋된 승인에는 영향이 없다.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Long notify(Long recipientId, NotificationType type, String message, Long projectId) {
        Notification notification = Notification.create(recipientId, type, message, projectId, LocalDateTime.now(clock));
        return notificationRepository.save(notification).getId();
    }

    /** 내 알림 최근 50개, 최근 것 먼저 (읽은 것 포함) */
    public List<NotificationResponse> getMyNotifications(Long userId) {
        return notificationRepository.findTop50ByRecipientIdOrderByIdDesc(userId).stream()
                .map(notification -> NotificationResponse.of(notification, clock.getZone()))
                .toList();
    }

    /** 상단 종에 표시할 읽지 않은 수. 화면이 30초마다 부른다 */
    public long countUnread(Long userId) {
        return notificationRepository.countByRecipientIdAndReadFalse(userId);
    }

    /** 최근 50개 목록 밖에 있는 알림까지 한 번에 읽음 처리한다. */
    @Transactional
    public void markAllRead(Long userId) {
        notificationRepository.markAllRead(userId);
    }

    /**
     * 내 알림을 읽음 처리한다. 이미 읽었으면 그대로 성공.
     *
     * @throws NotificationException 없으면 404, 내 알림이 아니면 403
     */
    @Transactional
    public void markRead(Long userId, Long notificationId) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new NotificationException(NotificationErrorCode.NOTIFICATION_NOT_FOUND));
        if (!notification.isOwnedBy(userId)) {
            throw new NotificationException(NotificationErrorCode.NOT_RECIPIENT);
        }
        notification.markRead();    // 변경 감지로 UPDATE
    }
}
