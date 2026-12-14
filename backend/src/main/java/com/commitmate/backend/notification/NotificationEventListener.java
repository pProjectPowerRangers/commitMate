package com.commitmate.backend.notification;

import com.commitmate.backend.application.event.ApplicationApprovedEvent;
import com.commitmate.backend.application.event.ApplicationRejectedEvent;
import com.commitmate.backend.application.event.ApplicationSubmittedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 지원·승인·거절 이벤트(C-8, docs/api/application-events.md)를 받아 알림을 만든다 (D-9).
 * 이벤트 이름·필드·문구는 #104에서 서연과 합의했다.
 *
 * <ul>
 *   <li>{@code @TransactionalEventListener(AFTER_COMMIT)}: 커밋된 뒤에만 실행 →
 *       롤백된 지원·승인·거절에는 알림이 생기지 않는다</li>
 *   <li>{@code @Async}: 다른 스레드에서 실행 → 알림이 느리거나 실패해도 승인 응답에 영향이 없다
 *       ({@link com.commitmate.backend.global.config.AsyncConfig}). 실패는 로그로만 남는다</li>
 *   <li>저장은 {@link NotificationService#notify}가 새 트랜잭션(REQUIRES_NEW)으로 한다</li>
 *   <li>이벤트에는 id·문자열 값만 있어서 다른 스레드에서 읽어도 LAZY 문제가 없다</li>
 *   <li>지원 취소·프로젝트 삭제는 알림 없음 (합의, 알려진 한계)</li>
 * </ul>
 *
 * <p>문장의 {@code **굵게**}는 화면이 굵은 글씨로, 줄바꿈은 줄을 바꿔 보여 준다.
 */
@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    private final NotificationService notificationService;

    /** 새 지원(취소 후 재지원 포함) → 팀장 */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSubmitted(ApplicationSubmittedEvent event) {
        notificationService.notify(event.leaderId(), NotificationType.NEW_APPLICATION, submittedMessage(event),
                event.projectId());
    }

    /** 승인 → 지원자 */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApproved(ApplicationApprovedEvent event) {
        notificationService.notify(event.applicantId(), NotificationType.APPLICATION_APPROVED, approvedMessage(event),
                event.projectId());
    }

    /** 거절(정원 충족·프로젝트 마감에 따른 일괄 거절 포함) → 지원자 */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRejected(ApplicationRejectedEvent event) {
        notificationService.notify(event.applicantId(), NotificationType.APPLICATION_REJECTED, rejectedMessage(event),
                event.projectId());
    }

    // ===== 알림 문구 (#104 합의). 테스트에서 바로 확인하려고 static으로 둔다 =====

    /** "**CommitMate**에 **백엔드** 역할 지원자가 있어요." */
    static String submittedMessage(ApplicationSubmittedEvent event) {
        return "**%s**에 **%s** 역할 지원자가 있어요.".formatted(event.projectTitle(), event.roleLabel());
    }

    /** "**CommitMate** 지원이 승인됐어요. 팀에 합류했어요!" */
    static String approvedMessage(ApplicationApprovedEvent event) {
        return "**%s** 지원이 승인됐어요. 팀에 합류했어요!".formatted(event.projectTitle());
    }

    /** "**CommitMate** 지원이 아쉽게도 선정되지 않았어요." + 일괄 거절이면 다음 줄에 "모집이 마감됐어요." */
    static String rejectedMessage(ApplicationRejectedEvent event) {
        String message = "**%s** 지원이 아쉽게도 선정되지 않았어요.".formatted(event.projectTitle());
        return event.bulkRejected() ? message + "\n모집이 마감됐어요." : message;
    }
}
