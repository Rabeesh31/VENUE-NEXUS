package com.venuenexus.session.domain;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;

/**
 * Thrown when a requested session state change violates {@link SessionTransitions}
 * or loses an optimistic locking race.
 */
public class InvalidSessionTransitionException extends ApiException {

    public InvalidSessionTransitionException(String message) {
        super(ErrorCode.INVALID_TRANSITION, message);
    }

    public InvalidSessionTransitionException(String message, Throwable cause) {
        super(ErrorCode.INVALID_TRANSITION, message, cause);
    }
}
