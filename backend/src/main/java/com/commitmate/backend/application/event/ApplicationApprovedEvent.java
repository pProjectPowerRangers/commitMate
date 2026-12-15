package com.commitmate.backend.application.event;

/**
 * 팀장이 승인함 → 지원자에게 알림 (C-8). 승인과 같은 트랜잭션에서 팀원 추가까지 끝난 뒤라 "팀에 합류했어요"가 사실.
 *
 * <p>발행: {@code ApplicationService.approveOnce()} 안. approve()는 SUPPORTS라 본문에 트랜잭션이 없어서
 * 거기서 발행하면 AFTER_COMMIT 리스너가 에러 없이 버린다. approveOnce()는 시도마다 새 트랜잭션이라
 * C-6 재시도 때 충돌로 롤백된 시도의 이벤트는 버려지고, 커밋된 시도의 것 하나만 나간다 (중복 알림 없음).
 *
 * @param applicationId 지원서 id
 * @param applicantId   받는 사람 (지원자)
 * @param projectId     알림을 누르면 갈 프로젝트
 * @param projectTitle  발행 시점의 프로젝트 제목
 */
public record ApplicationApprovedEvent(
        Long applicationId, Long applicantId, Long projectId, String projectTitle) {
}
