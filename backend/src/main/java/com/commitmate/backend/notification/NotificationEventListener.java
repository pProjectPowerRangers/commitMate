package com.commitmate.backend.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 지원·승인·거절 이벤트(C-8)를 받아 알림을 만든다 (D-9).
 *
 * <h2>지금 상태: 이벤트 연결 전</h2>
 * C-8(#39)의 "이벤트 이름과 필드"가 아직 서연과 합의되지 않아서, 이벤트를 받는 메서드는 아래에 주석으로만 둔다.
 * 합의되면 이벤트 클래스 이름·필드만 맞춰서 주석을 풀면 된다. 알림 저장·조회·읽음 처리·화면은 이미 동작한다.
 *
 * <h2>이미 정해진 것 (기획·D 약속)</h2>
 * <ul>
 *   <li>{@code @TransactionalEventListener(phase = AFTER_COMMIT)}: 커밋된 뒤에만 실행 →
 *       롤백된 승인에는 알림이 생기지 않는다</li>
 *   <li>{@code @Async}: 다른 스레드에서 실행 → 알림이 느리거나 실패해도 승인 응답에 영향이 없다
 *       ({@link com.commitmate.backend.global.config.AsyncConfig})</li>
 *   <li>저장은 {@link NotificationService#notify}가 새 트랜잭션(REQUIRES_NEW)으로 한다</li>
 *   <li>받는 사람: 새 지원 → 팀장, 승인·거절 → 지원자</li>
 * </ul>
 *
 * <h2>[합의 필요] 서연(C-8)과 정할 것</h2>
 * 한 줄에 하나씩 적었다. PR에서 해당 줄에 "찬성" 또는 "이렇게 바꾸면 좋겠다"를 달아 주면 된다.
 * 문구(추천 5~8)는 아래 주석 코드 안에 있다. **굵게**는 화면이 굵은 글씨로 보여 준다.
 * <ul>
 *   <li>[추천 1] 이벤트 이름 (내 추천): ApplicationSubmittedEvent / ApplicationApprovedEvent / ApplicationRejectedEvent</li>
 *   <li>[추천 2] 이벤트 필드 (내 추천): 받는 사람 id, 프로젝트 id·제목, (새 지원만) 역할 한국어 이름, (거절만) 일괄 거절 여부</li>
 *   <li>[추천 3] 모집이 끝나 일괄 거절된 지원자에게도 알림을 보낸다 (내 추천). 정원 충족(승인·프로젝트 수정)뿐 아니라
 *       프로젝트 마감(팀장 직접 마감·마감일 자동 마감)에 따른 일괄 거절도 똑같이. 이벤트에 "일괄 거절인지" 필드가 필요하다</li>
 *   <li>[추천 4] 취소 후 재지원도 새 지원과 같은 알림을 보낸다 (내 추천). 재지원 때도 같은 이벤트를 발행해 주면 된다</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    private final NotificationService notificationService;

    // ===== [합의 필요] C-8 이벤트가 생기면 주석을 푼다. 이벤트 이름·필드는 초안 =====
    //
    // /** 새 지원(재지원 포함) → 팀장 */
    // @Async
    // @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    // public void onSubmitted(ApplicationSubmittedEvent event) {
    //     notificationService.notify(event.leaderId(), NotificationType.NEW_APPLICATION,
    //             // [추천 5] 새 지원 문구 (내 추천): "**CommitMate**에 **백엔드** 역할 지원자가 있어요."
    //             "**%s**에 **%s** 역할 지원자가 있어요.".formatted(event.projectTitle(), event.roleName()),
    //             event.projectId());
    // }
    //
    // /** 승인 → 지원자 */
    // @Async
    // @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    // public void onApproved(ApplicationApprovedEvent event) {
    //     notificationService.notify(event.applicantId(), NotificationType.APPLICATION_APPROVED,
    //             // [추천 6] 승인 문구 (내 추천): "**CommitMate** 지원이 승인됐어요. 팀에 합류했어요!"
    //             "**%s** 지원이 승인됐어요. 팀에 합류했어요!".formatted(event.projectTitle()),
    //             event.projectId());
    // }
    //
    // /** 거절(정원 충족·프로젝트 마감에 따른 일괄 거절 포함) → 지원자 */
    // @Async
    // @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    // public void onRejected(ApplicationRejectedEvent event) {
    //     // [추천 7] 거절 문구 (내 추천): "**CommitMate** 지원이 아쉽게도 선정되지 않았어요."
    //     String message = "**%s** 지원이 아쉽게도 선정되지 않았어요.".formatted(event.projectTitle());
    //     if (event.bulkRejected()) {
    //         // [추천 8] 일괄 거절 (내 추천, 정원 충족·프로젝트 마감 모두): 거절 문구 아래 줄에 "모집이 마감됐어요." 추가
    //         message += "\n모집이 마감됐어요.";
    //     }
    //     notificationService.notify(event.applicantId(), NotificationType.APPLICATION_REJECTED, message, event.projectId());
    // }
}
