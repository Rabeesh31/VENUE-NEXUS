package com.venuenexus.dev;

import com.venuenexus.sms.MockSmsSender;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Local-dev-only helper exposing the latest in-memory mock OTP message for live demo testing.
 * Strictly disabled outside the {@code local} profile and requires {@code venuenexus.dev.bootstrap-enabled=true}.
 */
@RestController
@Profile("local")
@ConditionalOnBean(MockSmsSender.class)
@ConditionalOnProperty(prefix = "venuenexus.dev", name = "bootstrap-enabled", havingValue = "true")
@RequestMapping("/api/v1/public/qr/demo-otp")
public class LocalDemoOtpController {

    private final MockSmsSender mockSmsSender;

    public LocalDemoOtpController(MockSmsSender mockSmsSender) {
        this.mockSmsSender = mockSmsSender;
    }

    @GetMapping
    public ResponseEntity<Map<String, String>> latestOtp(@RequestParam("mobile") String mobile) {
        String message = Optional.ofNullable(mockSmsSender.latestFor(mobile.trim())).orElse("");
        return ResponseEntity.ok(Map.of("message", message));
    }
}
