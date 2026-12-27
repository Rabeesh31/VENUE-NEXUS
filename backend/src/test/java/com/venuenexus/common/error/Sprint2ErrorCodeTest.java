package com.venuenexus.common.error;

import com.venuenexus.common.filter.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class Sprint2ErrorCodeTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new Sprint2TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new TraceIdFilter())
                .build();
    }

    @Test
    @DisplayName("OTP_INVALID preserves 7-field ApiError envelope with generic message and attemptsLeft detail")
    void otpInvalidPreservesEnvelopeAndGenericMessage() throws Exception {
        mockMvc.perform(get("/test/s2/otp-invalid").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(header().exists(TraceIdFilter.TRACE_HEADER))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("OTP_INVALID"))
                .andExpect(jsonPath("$.message").value("The verification code is invalid or has expired."))
                .andExpect(jsonPath("$.message").value(not(containsString("482913"))))
                .andExpect(jsonPath("$.message").value(not(containsString("9876543210"))))
                .andExpect(jsonPath("$.path").value("/test/s2/otp-invalid"))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.details[0].field").value("attemptsLeft"))
                .andExpect(jsonPath("$.details[0].issue").value("2"));
    }

    @Test
    @DisplayName("OTP_RATE_LIMITED maps to HTTP 429 with retryAfterSeconds detail")
    void otpRateLimitedMapsTo429() throws Exception {
        mockMvc.perform(get("/test/s2/otp-rate-limited"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.code").value("OTP_RATE_LIMITED"))
                .andExpect(jsonPath("$.details[0].field").value("retryAfterSeconds"))
                .andExpect(jsonPath("$.details[0].issue").value("900"));
    }

    @Test
    @DisplayName("SESSION_NOT_ACTIVE maps to HTTP 403")
    void sessionNotActiveMapsTo403() throws Exception {
        mockMvc.perform(get("/test/s2/session-not-active"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("SESSION_NOT_ACTIVE"));
    }

    @Test
    @DisplayName("SESSION_EXPIRED maps to HTTP 401")
    void sessionExpiredMapsTo401() throws Exception {
        mockMvc.perform(get("/test/s2/session-expired"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
    }

    @Test
    @DisplayName("INVALID_TRANSITION maps to HTTP 409")
    void invalidTransitionMapsTo409() throws Exception {
        mockMvc.perform(get("/test/s2/invalid-transition"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
    }

    @Test
    @DisplayName("ORDER_CUTOFF_PASSED maps to HTTP 409")
    void orderCutoffPassedMapsTo409() throws Exception {
        mockMvc.perform(get("/test/s2/order-cutoff-passed"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("ORDER_CUTOFF_PASSED"));
    }

    @RestController
    static class Sprint2TestController {
        @GetMapping("/test/s2/otp-invalid")
        void otpInvalid(HttpServletRequest req) {
            throw new ApiException(
                    ErrorCode.OTP_INVALID,
                    ErrorCode.OTP_INVALID.getDefaultMessage(),
                    List.of(new ApiError.FieldErrorDetail("attemptsLeft", "2"))
            );
        }

        @GetMapping("/test/s2/otp-rate-limited")
        void otpRateLimited() {
            throw new ApiException(
                    ErrorCode.OTP_RATE_LIMITED,
                    ErrorCode.OTP_RATE_LIMITED.getDefaultMessage(),
                    List.of(new ApiError.FieldErrorDetail("retryAfterSeconds", "900"))
            );
        }

        @GetMapping("/test/s2/session-not-active")
        void sessionNotActive() {
            throw new ApiException(ErrorCode.SESSION_NOT_ACTIVE);
        }

        @GetMapping("/test/s2/session-expired")
        void sessionExpired() {
            throw new ApiException(ErrorCode.SESSION_EXPIRED);
        }

        @GetMapping("/test/s2/invalid-transition")
        void invalidTransition() {
            throw new ApiException(ErrorCode.INVALID_TRANSITION);
        }

        @GetMapping("/test/s2/order-cutoff-passed")
        void orderCutoffPassed() {
            throw new ApiException(ErrorCode.ORDER_CUTOFF_PASSED);
        }
    }
}

