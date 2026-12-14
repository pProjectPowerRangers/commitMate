package com.commitmate.backend.application.event;

/**
 * 거절 → 지원자에게 알림 (C-8).
 *
 * <ul>
 *   <li>bulkRejected = false: 팀장이 직접 거절 ({@code ApplicationService.reject()})</li>
 *   <li>bulkRejected = true: 모집 마감으로 남은 검토 중 지원서를 한꺼번에 거절. 네 경우 모두 project.close() 다음이라
 *       "모집이 마감됐어요" 문구가 사실이다 → 마지막 자리 승인({@code ApplicationService.rejectRemainingPending()}),
 *       수정으로 정원 충족·직접 마감·자정 자동 마감({@code ProjectApplicationsAdapter.rejectPending()})</li>
 * </ul>
 *
 * @param applicationId 지원서 id
 * @param applicantId   받는 사람 (지원자)
 * @param projectId     알림을 누르면 갈 프로젝트
 * @param projectTitle  발행 시점의 프로젝트 제목
 * @param bulkRejected  모집 마감에 따른 일괄 거절이면 true
 */
public record ApplicationRejectedEvent(
        Long applicationId, Long applicantId, Long projectId, String projectTitle, boolean bulkRejected) {
}
