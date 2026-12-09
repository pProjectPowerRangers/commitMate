package com.commitmate.backend.application;

import com.commitmate.backend.global.exception.BusinessException;

/**
 * 지금 상태에서 할 수 없는 동작을 요청했을 때 던지는 예외.
 *
 * <p>예: 이미 취소된 지원서를 팀장이 승인하려 함 (팀장 화면이 새로고침 전인 경우).
 * 공통 BusinessException 상속 + APPLY_008 → GlobalExceptionHandler가 409로 응답한다.
 * 응답 메시지는 APPLY_008 기본 문구("이미 처리된 지원서입니다.") 그대로라서 프론트(마이페이지 취소 토스트) 영향 없음.
 * 어떤 상태에서 무엇을 하려 했는지는 테스트·디버깅용으로 필드에 남겨 둔다.
 */
public class InvalidApplicationStateException extends BusinessException {   // extends RuntimeException → extends BusinessException

    private final ApplicationStatus currentStatus; // 요청 당시 지원서 상태
    private final String action;                   // 하려던 동작 이름 (cancel, approve, reject, reapply)

    public InvalidApplicationStateException(ApplicationStatus currentStatus, String action) {   // 이 예외는 언제 던져도 항상 409 APPLY_008이라서 코드를 여기서 정해 둔다.
                                                                                                // → 던지는 쪽(Application.java, ApplicationService.java)은 에러 코드를 몰라도 되고, 고칠 필요도 없었다.
        super(ApplyErrorCode.APPLICATION_NOT_PENDING);
        this.currentStatus = currentStatus;
        this.action = action;
    }
    public ApplicationStatus getCurrentStatus() { return currentStatus; }
    public String getAction() { return action; }
}
