package com.venuenexus.common;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Collections;
import java.util.List;

/**
 * STAND-IN: replaced by Phase 1 {@code com.venuenexus.common.error.ApiError} on merge.
 *
 * <p>Standard error payload carrying {@code traceId} from MDC. Never includes secrets, tokens, or raw mobile numbers.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", timezone = "UTC")
        Instant timestamp,
        int status,
        String code,
        String message,
        String path,
        String traceId,
        List<FieldErrorDetail> details
) {
    public ApiError {
        details = details == null ? Collections.emptyList() : List.copyOf(details);
    }

    public static ApiError of(ErrorCode errorCode, String message, String traceId, String path) {
        return new ApiError(
                Instant.now(),
                errorCode.httpStatus().value(),
                errorCode.name(),
                message,
                path,
                traceId,
                Collections.emptyList()
        );
    }

    public static ApiError of(
            ErrorCode errorCode,
            String message,
            String traceId,
            String path,
            List<FieldErrorDetail> details
    ) {
        return new ApiError(
                Instant.now(),
                errorCode.httpStatus().value(),
                errorCode.name(),
                message,
                path,
                traceId,
                details
        );
    }

    public record FieldErrorDetail(String field, String issue) {
    }
}
