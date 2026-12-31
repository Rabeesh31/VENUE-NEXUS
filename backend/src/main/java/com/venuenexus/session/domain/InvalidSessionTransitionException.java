package com.venuenexus.session.domain;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;

/**
 * Thrown when a requested session state change violates {@link SessionTransitions}
 * or loses an optimistic locking race.
 */
public class InvalidSessionTransitionException extends ApiException {

    public InvalidSessionTransitionException(String message) {
        super(ErrorCode.SESSION_CANNOT_CLOSE, message);
    }

    public InvalidSessionTransitionException(String message, Throwable cause) {
        super(ErrorCode.SESSION_CANNOT_CLOSE, message, cause);
    }
}
