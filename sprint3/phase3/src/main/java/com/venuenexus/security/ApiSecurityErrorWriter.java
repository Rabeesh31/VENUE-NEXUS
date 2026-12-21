package com.venuenexus.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.common.ApiError;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.common.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Writes standard {@link ApiError} JSON responses for Spring Security filter-level 401 and 403 errors.
 */
public class ApiSecurityErrorWriter implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    public ApiSecurityErrorWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException
    ) throws IOException {
        writeError(request, response, ErrorCode.UNAUTHORIZED, "Authentication required");
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException
    ) throws IOException {
        writeError(request, response, ErrorCode.FORBIDDEN, "Access denied");
    }

    public void writeError(
            HttpServletRequest request,
            HttpServletResponse response,
            ErrorCode errorCode,
            String message
    ) throws IOException {
        writeError(request, response, errorCode.httpStatus(), errorCode, message);
    }

    public void writeError(
            HttpServletRequest request,
            HttpServletResponse response,
            HttpStatus statusOverride,
            ErrorCode errorCode,
            String message
    ) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        String traceId = MDC.get(TraceIdFilter.MDC_TRACE_ID);
        ApiError body = new ApiError(
                java.time.Instant.now(),
                statusOverride.value(),
                errorCode.name(),
                message,
                request.getRequestURI(),
                traceId,
                java.util.Collections.emptyList()
        );
        response.setStatus(statusOverride.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), body);
    }
}
