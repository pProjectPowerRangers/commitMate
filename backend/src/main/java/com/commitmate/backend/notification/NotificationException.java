package com.commitmate.backend.notification;

import com.commitmate.backend.global.exception.BusinessException;

public class NotificationException extends BusinessException {

    public NotificationException(NotificationErrorCode errorCode) {
        super(errorCode);
    }
}
