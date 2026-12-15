package com.commitmate.backend.project;

import java.time.LocalDateTime;

/**
 * 팀장이 프로젝트를 완료함 (B-6 상태 변경 → B-8 협업 온도).
 *
 * <p>발행: {@code ProjectManageService.changeStatus(COMPLETED)} 안, 완료 처리와 같은 트랜잭션.
 * 받는 쪽: {@code project.review.CollabTemperatureService} — 팀원 전원 온도 +0.2.
 * 같은 트랜잭션에서 받으므로 온도 반영이 실패하면 완료도 같이 롤백된다 (완료됐는데 보너스가 빠지는 일이 없다).
 * 나중에 "평가 요청 알림"(D-9)도 이 이벤트를 AFTER_COMMIT으로 받으면 된다.
 *
 * <p>C-8 이벤트 규칙과 같이 id·값만 담는다 (엔티티를 넘기면 다른 스레드에서 LAZY 필드를 못 읽는다).
 *
 * @param projectId   완료된 프로젝트
 * @param completedAt 완료 시각 (평가 기간 14일의 시작)
 */
public record ProjectCompletedEvent(Long projectId, LocalDateTime completedAt) {
}
