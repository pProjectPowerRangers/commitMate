package com.commitmate.backend.application.event;

/**
 * 새 지원 또는 취소 후 재지원 → 팀장에게 알림 (C-8).
 * 발행: {@code ApplicationService.apply()}의 saveAndFlush 성공 뒤 (중복 지원 409로 롤백되면 리스너에 안 감).
 *
 * @param applicationId 지원서 id
 * @param leaderId      받는 사람 (프로젝트 팀장)
 * @param projectId     알림을 누르면 갈 프로젝트
 * @param projectTitle  발행 시점의 프로젝트 제목
 * @param roleLabel     지원한 역할의 한국어 이름 ("백엔드" 등, RoleLabel)
 */
public record ApplicationSubmittedEvent(
        Long applicationId, Long leaderId, Long projectId, String projectTitle, String roleLabel) {
}
