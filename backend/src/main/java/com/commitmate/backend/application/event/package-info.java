/**
 * 지원·승인·거절 이벤트 (C-8). 알림(D-9, notification 패키지)이 승인 로직을 몰라도 동작하게 하는 연결 고리.
 *
 * <p>흐름: ApplicationService·ProjectApplicationsAdapter가 트랜잭션 안에서 {@code publishEvent} →
 * 알림 리스너가 {@code @TransactionalEventListener(AFTER_COMMIT)}로 커밋된 것만 받는다.
 * 롤백된 지원·승인·거절은 리스너에 도착하지 않는다.
 *
 * <p>규칙 (#104에서 우주와 합의)
 * <ul>
 *   <li>필드는 id·문자열 값만. 엔티티를 넘기면 리스너(@Async, 다른 스레드, 커밋 뒤)에서 LAZY 필드를 읽다가
 *       LazyInitializationException이 난다</li>
 *   <li>모든 이벤트에 applicationId: 로그·테스트에서 어느 지원서 알림인지 보려고, 나중에 중복 알림 막는 키</li>
 *   <li>projectTitle은 발행 시점 제목. 나중에 제목이 바뀌어도 이미 보낸 알림은 옛 제목 (받아들임)</li>
 *   <li>지원 취소는 알림 없음. 프로젝트 삭제 때 지워지는 검토 중 지원서도 알림 없음 (알려진 한계)</li>
 * </ul>
 */
package com.commitmate.backend.application.event;
