package com.commitmate.backend.notification;

import com.commitmate.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 알림 영역 에러 코드. 응답 모양은 { "code": "NOTIFICATION_001", "message": "..." }.
 */
@Getter
@RequiredArgsConstructor
public enum NotificationErrorCode implements ErrorCode {

    NOTIFICATION_NOT_FOUND("NOTIFICATION_001", HttpStatus.NOT_FOUND, "알림을 찾을 수 없습니다."),
    NOT_RECIPIENT("NOTIFICATION_002", HttpStatus.FORBIDDEN, "내 알림만 읽음 처리할 수 있습니다.");

    private final String code;
    private final HttpStatus status;
    private final String message;
}
