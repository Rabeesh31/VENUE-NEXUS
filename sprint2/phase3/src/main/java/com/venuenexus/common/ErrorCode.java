package com.venuenexus.common;

import org.springframework.http.HttpStatus;

/**
 * STAND-IN: replaced by team code on merge.
 *
 * <p>Standard API error codes and mapped HTTP statuses per Sprint 2 Phase 3 frozen decisions and A6.
 */
public enum ErrorCode {
    SESSION_NOT_ACTIVE(HttpStatus.FORBIDDEN),
    SESSION_EXPIRED(HttpStatus.UNAUTHORIZED),
    INVALID_TRANSITION(HttpStatus.CONFLICT),
    ACTIVE_SESSION_EXISTS(HttpStatus.CONFLICT),
    RESOURCE_OUT_OF_SERVICE(HttpStatus.CONFLICT),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND),
    SESSION_NOT_FOUND(HttpStatus.NOT_FOUND),
    FORBIDDEN(HttpStatus.FORBIDDEN),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED),
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus httpStatus;

    ErrorCode(HttpStatus httpStatus) {
        this.httpStatus = httpStatus;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
