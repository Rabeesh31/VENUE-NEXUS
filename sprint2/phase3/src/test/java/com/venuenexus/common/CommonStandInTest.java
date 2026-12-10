package com.venuenexus.common;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommonStandInTest {

    @Test
    void traceIdFilterPropagatesIncomingTraceIdAndClearsMdc() throws Exception {
        TraceIdFilter filter = new TraceIdFilter();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdFilter.TRACE_ID_HEADER, "trace-abc-123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<String> insideMdc = new AtomicReference<>();
        FilterChain chain = (req, res) -> insideMdc.set(MDC.get(TraceIdFilter.MDC_TRACE_ID));

        filter.doFilter(request, response, chain);

        assertThat(insideMdc.get()).isEqualTo("trace-abc-123");
        assertThat(response.getHeader(TraceIdFilter.TRACE_ID_HEADER)).isEqualTo("trace-abc-123");
        assertThat(MDC.get(TraceIdFilter.MDC_TRACE_ID)).isNull();
    }

    @Test
    void traceIdFilterClearsMdcEvenWhenChainThrows() {
        TraceIdFilter filter = new TraceIdFilter();
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> filter.doFilter(request, response, (req, res) -> {
            assertThat(MDC.get(TraceIdFilter.MDC_TRACE_ID)).isNotBlank();
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(MDC.get(TraceIdFilter.MDC_TRACE_ID)).isNull();
    }

    @Test
    void globalExceptionHandlerMapsFrozenErrorCodesWithTraceId() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/staff/sessions/1/confirm");
        MDC.put(TraceIdFilter.MDC_TRACE_ID, "trace-xyz");
        try {
            ResponseEntity<ApiError> response = handler.handleApiException(
                    new ApiException(ErrorCode.INVALID_TRANSITION, "Already handled"),
                    request
            );

            assertThat(response.getStatusCode().value()).isEqualTo(409);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().code()).isEqualTo("INVALID_TRANSITION");
            assertThat(response.getBody().traceId()).isEqualTo("trace-xyz");
            assertThat(response.getBody().message()).isEqualTo("Already handled");
        } finally {
            MDC.remove(TraceIdFilter.MDC_TRACE_ID);
        }
    }

    @Test
    void errorCodeStatusesMatchAssumptionA6() {
        assertThat(ErrorCode.SESSION_NOT_ACTIVE.httpStatus().value()).isEqualTo(403);
        assertThat(ErrorCode.SESSION_EXPIRED.httpStatus().value()).isEqualTo(401);
        assertThat(ErrorCode.INVALID_TRANSITION.httpStatus().value()).isEqualTo(409);
        assertThat(ErrorCode.ACTIVE_SESSION_EXISTS.httpStatus().value()).isEqualTo(409);
        assertThat(ErrorCode.RESOURCE_OUT_OF_SERVICE.httpStatus().value()).isEqualTo(409);
    }
}
