package com.venuenexus.common.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.PatternLayout;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.CoreConstants;
import ch.qos.logback.core.read.ListAppender;
import com.venuenexus.audit.service.AuditDetailsSanitizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SensitiveLoggingAndSanitizerTest {

    @Test
    @DisplayName("Logback SensitiveDataMaskingConverter masks OTP, E.164 mobile, bearer JWT, scanContext, and sessionToken")
    void logbackMaskingRedactsSensitiveValues() {
        LoggerContext context = new LoggerContext();
        Map<String, String> ruleRegistry = new HashMap<>();
        ruleRegistry.put("mask", SensitiveDataMaskingConverter.class.getName());
        context.putObject(CoreConstants.PATTERN_RULE_REGISTRY, ruleRegistry);
        context.start();

        PatternLayout layout = new PatternLayout();
        layout.setContext(context);
        layout.setPattern("%-5level %logger{20} - %mask(%msg)%n");
        layout.start();

        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.setContext(context);
        appender.start();

        Logger logger = context.getLogger("com.venuenexus.test");
        logger.setLevel(Level.INFO);
        logger.addAppender(appender);

        String sampleOtp = "482913";
        String sampleMobile = "+919876543210";
        String bareMobile = "+919876543211";
        String sampleToken = "eyJhbGciOiJIUzI1NiJ9.secretpayload.sig";
        String sampleScanContext = "eyJ0aWQiOiIxMjMifQ.scanSig";

        logger.info("Verify request otp={} mobile={} bare={} Authorization: Bearer {} scanContext={} sessionToken={}",
                sampleOtp, sampleMobile, bareMobile, sampleToken, sampleScanContext, sampleToken);

        assertThat(appender.list).hasSize(1);
        String rendered = layout.doLayout(appender.list.get(0));
        assertThat(rendered)
                .isNotBlank()
                .doesNotContain(sampleOtp)
                .doesNotContain(sampleMobile)
                .doesNotContain(bareMobile)
                .doesNotContain("9876543210")
                .doesNotContain("9876543211")
                .doesNotContain(sampleToken)
                .doesNotContain(sampleScanContext)
                .contains("[REDACTED]")
                .contains("[REDACTED_MOBILE]");

        layout.stop();
        appender.stop();
        context.stop();
    }

    @Test
    @DisplayName("AuditDetailsSanitizer strips Sprint 2 sensitive keys: mobile, phone, otp, credential, scanContext, sessionToken")
    void auditSanitizerStripsSprint2SensitiveKeys() {
        AuditDetailsSanitizer sanitizer = new AuditDetailsSanitizer();

        Map<String, Object> raw = Map.of(
                "mobile", "+919876543210",
                "phoneNumber", "+919876543210",
                "otp", "482913",
                "credential", "sess-cred-abc",
                "scanContext", "scan-ctx-xyz",
                "sessionToken", "sess-tok-123",
                "sessionState", "ACTIVE"
        );

        String json = sanitizer.toJsonString(raw);
        assertThat(json)
                .contains("\"sessionState\":\"ACTIVE\"")
                .doesNotContain("9876543210")
                .doesNotContain("482913")
                .doesNotContain("sess-cred-abc")
                .doesNotContain("scan-ctx-xyz")
                .doesNotContain("sess-tok-123");
    }
}
