package com.venuenexus.common;

import org.springframework.http.HttpStatus;

/**
 * Standard API error codes and mapped HTTP statuses across Sprint 2 Phase 3 and Sprint 3 TRD §5.9.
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
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR),

    // Sprint 3 TRD §5.9 error codes
    PAYMENT_FAILED(HttpStatus.PAYMENT_REQUIRED),
    PAYMENT_IN_FLIGHT(HttpStatus.CONFLICT),
    ORDER_NOT_PAYABLE(HttpStatus.CONFLICT),
    WEBHOOK_SIGNATURE_INVALID(HttpStatus.UNAUTHORIZED),
    INVALID_ORDER_TRANSITION(HttpStatus.CONFLICT),
    REFUND_NOT_ALLOWED(HttpStatus.CONFLICT),
    REFUND_WINDOW_EXPIRED(HttpStatus.CONFLICT),
    REFUND_EXCEEDS_PAID(HttpStatus.UNPROCESSABLE_ENTITY),
    FEATURE_DISABLED(HttpStatus.FORBIDDEN),
    ORDER_VIEW_EXPIRED(HttpStatus.UNAUTHORIZED);

    private final HttpStatus httpStatus;

    ErrorCode(HttpStatus httpStatus) {
        this.httpStatus = httpStatus;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
