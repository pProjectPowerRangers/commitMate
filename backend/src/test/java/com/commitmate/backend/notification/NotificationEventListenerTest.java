package com.commitmate.backend.notification;

import com.commitmate.backend.application.event.ApplicationApprovedEvent;
import com.commitmate.backend.application.event.ApplicationRejectedEvent;
import com.commitmate.backend.application.event.ApplicationSubmittedEvent;
import com.commitmate.backend.global.config.AsyncConfig;
import com.commitmate.backend.global.config.TimeConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * 이벤트(C-8) → 알림 (D-9). 진짜 리스너 + @Async + H2.
 *
 * <p>C-8의 ApplicationEventCommitTest가 "롤백되면 이벤트가 리스너에 안 간다"를 확인한다.
 * 여기서는 알림 쪽: 커밋되면 받는 사람에게 합의한 문구로 알림이 저장되고, 롤백되면 저장되지 않는지 본다.
 *
 * <p>@Transactional(NOT_SUPPORTED): 테스트 전체를 트랜잭션으로 묶으면 커밋이 없어서 AFTER_COMMIT이 안 돈다.
 * 이벤트는 TransactionTemplate 안에서 발행해 실제 서비스처럼 커밋·롤백시킨다. DB는 이 클래스 전용 H2(d9).
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:d9;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({TimeConfig.class, AsyncConfig.class, NotificationService.class, NotificationEventListener.class})
@DisplayName("이벤트 → 알림 (D-9 × C-8)")
class NotificationEventListenerTest {

    static final Long LEADER = 1L;
    static final Long APPLICANT = 2L;
    static final Duration WAIT = Duration.ofSeconds(5);

    @Autowired ApplicationEventPublisher publisher;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired NotificationRepository notificationRepository;

    @AfterEach
    void cleanUp() {
        notificationRepository.deleteAll();
    }

    /** 실제 서비스처럼 트랜잭션 안에서 발행하고 커밋한다 */
    void publishAndCommit(Object event) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> publisher.publishEvent(event));
    }

    /** @Async라 저장이 끝날 때까지 기다린다 */
    List<Notification> awaitNotifications(Long recipientId, int expected) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        List<Notification> found;
        do {
            found = notificationRepository.findTop50ByRecipientIdOrderByIdDesc(recipientId);
            if (found.size() >= expected) return found;
            Thread.sleep(20);
        } while (System.nanoTime() < deadline);
        return found;
    }

    @Test @DisplayName("새 지원 커밋 → 팀장에게 NEW_APPLICATION, 프로젝트·역할 굵게")
    void submitted() throws Exception {
        publishAndCommit(new ApplicationSubmittedEvent(10L, LEADER, 12L, "CommitMate", "백엔드"));

        List<Notification> leader = awaitNotifications(LEADER, 1);
        assertThat(leader).singleElement().satisfies(n -> {
            assertThat(n.getType()).isEqualTo(NotificationType.NEW_APPLICATION);
            assertThat(n.getMessage()).isEqualTo("**CommitMate**에 **백엔드** 역할 지원자가 있어요.");
            assertThat(n.getProjectId()).isEqualTo(12L);
            assertThat(n.isRead()).isFalse();
        });
    }

    @Test @DisplayName("승인 커밋 → 지원자에게 APPLICATION_APPROVED")
    void approved() throws Exception {
        publishAndCommit(new ApplicationApprovedEvent(10L, APPLICANT, 12L, "CommitMate"));

        assertThat(awaitNotifications(APPLICANT, 1)).singleElement().satisfies(n -> {
            assertThat(n.getType()).isEqualTo(NotificationType.APPLICATION_APPROVED);
            assertThat(n.getMessage()).isEqualTo("**CommitMate** 지원이 승인됐어요. 팀에 합류했어요!");
        });
    }

    @Test @DisplayName("거절 커밋 → 지원자에게 APPLICATION_REJECTED. 일괄 거절이면 다음 줄에 '모집이 마감됐어요.'")
    void rejected() throws Exception {
        publishAndCommit(new ApplicationRejectedEvent(10L, APPLICANT, 12L, "CommitMate", false));
        publishAndCommit(new ApplicationRejectedEvent(11L, APPLICANT, 13L, "Mate2", true));

        assertThat(awaitNotifications(APPLICANT, 2))
                .extracting(Notification::getType, Notification::getProjectId, Notification::getMessage)
                .containsExactlyInAnyOrder(
                        tuple(NotificationType.APPLICATION_REJECTED, 12L,
                                "**CommitMate** 지원이 아쉽게도 선정되지 않았어요."),
                        tuple(NotificationType.APPLICATION_REJECTED, 13L,
                                "**Mate2** 지원이 아쉽게도 선정되지 않았어요.\n모집이 마감됐어요."));
    }

    @Test @DisplayName("롤백된 승인 → 알림 없음 (뒤에 커밋된 다른 알림만 저장)")
    void rolledBackApprovalMakesNoNotification() throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            publisher.publishEvent(new ApplicationApprovedEvent(10L, APPLICANT, 12L, "롤백된 프로젝트"));
            throw new IllegalStateException("승인 도중 실패 (예: 정원 초과 409)");
        })).isInstanceOf(IllegalStateException.class);

        // 비동기라 "안 생겼다"를 바로 확인할 수 없어서, 뒤에 커밋된 알림이 도착할 때까지 기다린 뒤 본다
        publishAndCommit(new ApplicationApprovedEvent(20L, APPLICANT, 13L, "커밋된 프로젝트"));
        List<Notification> applicant = awaitNotifications(APPLICANT, 1);
        Thread.sleep(200);  // 혹시 롤백된 것이 늦게 저장되는 경우까지 잡으려고 조금 더 기다림

        assertThat(notificationRepository.findTop50ByRecipientIdOrderByIdDesc(APPLICANT))
                .extracting(Notification::getProjectId)
                .containsExactly(13L);
        assertThat(applicant).isNotEmpty();
    }

    @Test @DisplayName("트랜잭션 밖에서 발행한 이벤트는 AFTER_COMMIT이라 알림이 생기지 않는다")
    void publishedOutsideTransactionIsIgnored() throws Exception {
        publisher.publishEvent(new ApplicationApprovedEvent(10L, APPLICANT, 12L, "트랜잭션 밖"));
        publishAndCommit(new ApplicationApprovedEvent(20L, APPLICANT, 13L, "트랜잭션 안"));

        awaitNotifications(APPLICANT, 1);
        Thread.sleep(200);

        assertThat(notificationRepository.findTop50ByRecipientIdOrderByIdDesc(APPLICANT))
                .extracting(Notification::getProjectId)
                .containsExactly(13L);
    }
}
