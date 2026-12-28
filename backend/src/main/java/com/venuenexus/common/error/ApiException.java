package com.venuenexus.common.error;

import java.util.Collections;
import java.util.List;

/**
 * Base domain exception carrying platform ErrorCode and field details.
 */
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;
    private final List<ApiError.FieldErrorDetail> details;
    private final Integer attemptsRemaining;
    private final Long retryAfterSeconds;

    public ApiException(ErrorCode errorCode) {
        super(errorCode.getDefaultMessage());
        this.errorCode = errorCode;
        this.details = Collections.emptyList();
        this.attemptsRemaining = null;
        this.retryAfterSeconds = null;
    }

    public ApiException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
        this.details = Collections.emptyList();
        this.attemptsRemaining = null;
        this.retryAfterSeconds = null;
    }

    public ApiException(ErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
        this.details = Collections.emptyList();
        this.attemptsRemaining = null;
        this.retryAfterSeconds = null;
    }

    public ApiException(ErrorCode errorCode, String message, List<ApiError.FieldErrorDetail> details) {
        super(message);
        this.errorCode = errorCode;
        this.details = (details != null) ? List.copyOf(details) : Collections.emptyList();
        this.attemptsRemaining = null;
        this.retryAfterSeconds = null;
    }

    public ApiException(
            ErrorCode errorCode,
            String message,
            Integer attemptsRemaining,
            Long retryAfterSeconds) {
        super(message);
        this.errorCode = errorCode;
        this.details = Collections.emptyList();
        this.attemptsRemaining = attemptsRemaining;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public List<ApiError.FieldErrorDetail> getDetails() {
        return details;
    }

    public Integer getAttemptsRemaining() {
        return attemptsRemaining;
    }

    public Long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
