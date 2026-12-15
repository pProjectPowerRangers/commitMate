package com.commitmate.backend.notification;

import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.notification.dto.NotificationResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 인앱 알림 저장·조회·읽음 (D-9). H2 + 진짜 저장소.
 *
 * <p>notify()는 REQUIRES_NEW라서 테스트 트랜잭션과 따로 커밋된다. 그래서 이 클래스는 테스트 트랜잭션을 끄고
 * 매 테스트 뒤에 직접 지운다 (다른 테스트에 알림이 남지 않게).
 */
@DataJpaTest
@Import({TimeConfig.class, NotificationService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("인앱 알림 (D-9)")
class NotificationServiceTest {

    static final Long ME = 7L;
    static final Long OTHER = 8L;

    @Autowired NotificationService notificationService;
    @Autowired NotificationRepository notificationRepository;
    @Autowired Clock clock;

    @AfterEach
    void cleanUp() {
        notificationRepository.deleteAll();
    }

    @Test @DisplayName("notify: 저장되고, 서울 시각 +09:00으로 내려간다")
    void notifySaves() {
        Long id = notificationService.notify(ME, NotificationType.APPLICATION_APPROVED, "'CommitMate' 지원이 승인됐어요.", 12L);

        List<NotificationResponse> mine = notificationService.getMyNotifications(ME);
        assertThat(mine).hasSize(1);
        NotificationResponse response = mine.get(0);
        assertThat(response.notificationId()).isEqualTo(id);
        assertThat(response.type()).isEqualTo(NotificationType.APPLICATION_APPROVED);
        assertThat(response.message()).isEqualTo("'CommitMate' 지원이 승인됐어요.");
        assertThat(response.projectId()).isEqualTo(12L);
        assertThat(response.read()).isFalse();
        assertThat(response.createdAt().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
    }

    @Test @DisplayName("목록: 내 알림만, 최근 것 먼저, 최대 50개")
    void listMineNewestFirstUpTo50() {
        IntStream.rangeClosed(1, 51).forEach(i -> notificationService.notify(ME, NotificationType.NEW_APPLICATION, "지원 " + i, 1L));
        notificationService.notify(OTHER, NotificationType.NEW_APPLICATION, "남의 알림", 1L);

        List<NotificationResponse> mine = notificationService.getMyNotifications(ME);

        assertThat(mine).hasSize(50);
        assertThat(mine.get(0).message()).isEqualTo("지원 51");
        assertThat(mine.get(49).message()).isEqualTo("지원 2");
        assertThat(mine).extracting(NotificationResponse::message).doesNotContain("남의 알림");
    }

    @Test @DisplayName("읽지 않은 수: 내 것 중 안 읽은 것만 센다. 읽음 처리하면 줄고, 두 번 해도 성공")
    void unreadCountAndMarkRead() {
        Long first = notificationService.notify(ME, NotificationType.NEW_APPLICATION, "a", 1L);
        notificationService.notify(ME, NotificationType.NEW_APPLICATION, "b", 1L);
        notificationService.notify(OTHER, NotificationType.NEW_APPLICATION, "c", 1L);
        assertThat(notificationService.countUnread(ME)).isEqualTo(2);

        notificationService.markRead(ME, first);
        notificationService.markRead(ME, first);    // 이미 읽음 → 예외 없음

        assertThat(notificationService.countUnread(ME)).isEqualTo(1);
        assertThat(notificationRepository.findById(first).orElseThrow().isRead()).isTrue();
    }

    @Test @DisplayName("전체 읽음: 목록 밖의 알림도 처리하고 반복 호출해도 다른 회원 알림은 유지한다")
    void markAllRead() {
        IntStream.rangeClosed(1, 51).forEach(i ->
                notificationService.notify(ME, NotificationType.NEW_APPLICATION, "지원 " + i, 1L));
        notificationService.notify(OTHER, NotificationType.NEW_APPLICATION, "남의 알림", 1L);
        notificationService.getMyNotifications(ME).forEach(n -> notificationService.markRead(ME, n.notificationId()));
        assertThat(notificationService.countUnread(ME)).isEqualTo(1);

        notificationService.markAllRead(ME);
        assertThat(notificationService.countUnread(ME)).isZero();
        notificationService.markAllRead(ME);
        assertThat(notificationService.getMyNotifications(ME)).hasSize(50).allMatch(NotificationResponse::read);
        assertThat(notificationService.countUnread(OTHER)).isEqualTo(1);
    }

    @Test @DisplayName("읽음 처리: 없으면 404 NOTIFICATION_001, 남의 알림이면 403 NOTIFICATION_002 (읽음으로 안 바뀜)")
    void markReadErrors() {
        Long others = notificationService.notify(OTHER, NotificationType.APPLICATION_REJECTED, "x", 1L);

        assertThatThrownBy(() -> notificationService.markRead(ME, 999_999L))
                .isInstanceOf(NotificationException.class)
                .extracting(e -> ((NotificationException) e).getErrorCode())
                .isEqualTo(NotificationErrorCode.NOTIFICATION_NOT_FOUND);
        assertThatThrownBy(() -> notificationService.markRead(ME, others))
                .isInstanceOf(NotificationException.class)
                .extracting(e -> ((NotificationException) e).getErrorCode())
                .isEqualTo(NotificationErrorCode.NOT_RECIPIENT);
        assertThat(notificationRepository.findById(others).orElseThrow().isRead()).isFalse();
    }

    @Test @DisplayName("문장이 255자(code point)를 넘으면 잘라서 '…'을 붙인다. 이모지도 반으로 잘리지 않음")
    void longMessageIsTruncated() {
        String longMessage = "😀".repeat(300);

        Notification notification = Notification.create(ME, NotificationType.NEW_APPLICATION, longMessage, 1L,
                LocalDateTime.now(clock));

        String saved = notification.getMessage();
        assertThat(saved.codePointCount(0, saved.length())).isEqualTo(Notification.MESSAGE_MAX_LENGTH);
        assertThat(saved).endsWith("😀…");
    }

    @Test @DisplayName("받는 사람·종류·문장이 비면 만들 수 없다")
    void requiredFields() {
        LocalDateTime now = LocalDateTime.now(clock);
        assertThatThrownBy(() -> Notification.create(null, NotificationType.NEW_APPLICATION, "a", 1L, now))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Notification.create(ME, NotificationType.NEW_APPLICATION, " ", 1L, now))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Notification.create(ME, null, "a", 1L, now))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
