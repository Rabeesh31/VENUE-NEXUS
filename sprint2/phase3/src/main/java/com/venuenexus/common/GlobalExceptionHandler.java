package com.venuenexus.common;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.ArrayList;
import java.util.List;

/**
 * STAND-IN: replaced by Phase 1 {@code com.venuenexus.common.error.GlobalExceptionHandler} on merge.
 *
 * <p>Maps exceptions to {@link ApiError} responses with {@code traceId} from MDC and safe messages.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApiException(ApiException ex, HttpServletRequest request) {
        ErrorCode code = ex.getErrorCode();
        ApiError body = ApiError.of(code, ex.getMessage(), currentTraceId(), request.getRequestURI());
        return ResponseEntity.status(code.httpStatus()).body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<ApiError.FieldErrorDetail> fieldErrors = new ArrayList<>();
        for (FieldError err : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.add(new ApiError.FieldErrorDetail(err.getField(), err.getDefaultMessage()));
        }
        ApiError body = ApiError.of(
                ErrorCode.VALIDATION_ERROR,
                "Request validation failed",
                currentTraceId(),
                request.getRequestURI(),
                fieldErrors
        );
        return ResponseEntity.status(ErrorCode.VALIDATION_ERROR.httpStatus()).body(body);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraintViolation(
            ConstraintViolationException ex,
            HttpServletRequest request
    ) {
        List<ApiError.FieldErrorDetail> details = ex.getConstraintViolations().stream()
                .map(v -> new ApiError.FieldErrorDetail(v.getPropertyPath().toString(), v.getMessage()))
                .toList();
        ApiError body = ApiError.of(
                ErrorCode.VALIDATION_ERROR,
                "Request constraint violation",
                currentTraceId(),
                request.getRequestURI(),
                details
        );
        return ResponseEntity.status(ErrorCode.VALIDATION_ERROR.httpStatus()).body(body);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        ApiError body = ApiError.of(
                ErrorCode.FORBIDDEN,
                "Access denied",
                currentTraceId(),
                request.getRequestURI()
        );
        return ResponseEntity.status(ErrorCode.FORBIDDEN.httpStatus()).body(body);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiError> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        ApiError body = ApiError.of(
                ErrorCode.UNAUTHORIZED,
                "Authentication required",
                currentTraceId(),
                request.getRequestURI()
        );
        return ResponseEntity.status(ErrorCode.UNAUTHORIZED.httpStatus()).body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception at path={} type={}", request.getRequestURI(), ex.getClass().getSimpleName(), ex);
        ApiError body = ApiError.of(
                ErrorCode.INTERNAL_ERROR,
                "An unexpected error occurred",
                currentTraceId(),
                request.getRequestURI()
        );
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.httpStatus()).body(body);
    }

    private static String currentTraceId() {
        return MDC.get(TraceIdFilter.MDC_TRACE_ID);
    }
}
