package com.venuenexus.session.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;

/**
 * Thrown when a requested {@code customer_session.state} transition is invalid or stale.
 */
public class InvalidSessionTransitionException extends ApiException {

    public InvalidSessionTransitionException(String message) {
        super(ErrorCode.INVALID_TRANSITION, message);
    }

    public InvalidSessionTransitionException(String message, Throwable cause) {
        super(ErrorCode.INVALID_TRANSITION, message, cause);
    }
}
