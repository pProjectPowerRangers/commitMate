package com.commitmate.backend.collab;

import com.commitmate.backend.global.exception.BusinessException;

public class CollabException extends BusinessException {

    public CollabException(CollabErrorCode errorCode) {
        super(errorCode);
    }
}
