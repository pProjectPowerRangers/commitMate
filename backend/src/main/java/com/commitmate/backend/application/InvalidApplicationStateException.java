package com.commitmate.backend.application;

/**
 * 지금 상태에서 할 수 없는 동작을 요청했을 때 던지는 예외.
 *
 * <p>예: 이미 취소된 지원서를 팀장이 승인하려 함 (팀장 화면이 새로고침 전인 경우).
 * 컨트롤러 단계에서 409 Conflict로 바꿀 예정 (전역 예외 처리는 아직 레포에 없음).
 */
public class InvalidApplicationStateException extends RuntimeException {

    private final ApplicationStatus currentStatus; // 요청 당시 지원서 상태
    private final String action;                   // 하려던 동작 이름 (cancel, approve, reject, reapply)

    public InvalidApplicationStateException(ApplicationStatus currentStatus, String action) {
        super("지원서가 " + currentStatus + " 상태라서 " + action + " 할 수 없습니다");
        this.currentStatus = currentStatus;
        this.action = action;
    }

    public ApplicationStatus getCurrentStatus() { return currentStatus; }
    public String getAction() { return action; }
}
