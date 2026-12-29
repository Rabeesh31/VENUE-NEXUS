package com.venuenexus.stay.service;

import com.venuenexus.stay.config.StayProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Generates and verifies 6-digit stay codes using HMAC-SHA256 with {@code nexus.security.otp-pepper}
 * and constant-time comparison ({@link MessageDigest#isEqual(byte[], byte[])}).
 * Plain stay codes are never logged or stored.
 */
public class StayCodeService {

    private static final String HMAC_ALG = "HmacSHA256";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final byte[] pepper;
    private final StayProperties stayProperties;

    public StayCodeService(
            @Value("${nexus.security.otp-pepper}") String pepper,
            StayProperties stayProperties
    ) {
        this.pepper = pepper.getBytes(StandardCharsets.UTF_8);
        this.stayProperties = stayProperties;
    }

    public IssuedCode issue() {
        int bound = (int) Math.pow(10, stayProperties.codeLength());
        int number = SECURE_RANDOM.nextInt(bound);
        String format = "%0" + stayProperties.codeLength() + "d";
        String plainCode = String.format(java.util.Locale.ROOT, format, number);
        return new IssuedCode(plainCode, hash(plainCode));
    }

    public String hash(String plainCode) {
        if (plainCode == null) {
            throw new IllegalArgumentException("plainCode must not be null");
        }
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(pepper, HMAC_ALG));
            byte[] digest = mac.doFinal(plainCode.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    public boolean verify(String plainCode, String expectedHashHex) {
        if (plainCode == null || expectedHashHex == null || expectedHashHex.length() != 64) {
            return false;
        }
        byte[] actual = hash(plainCode).getBytes(StandardCharsets.UTF_8);
        byte[] expected = expectedHashHex.toLowerCase().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(actual, expected);
    }

    public record IssuedCode(String plainCode, String hash) {
        @Override
        public String toString() {
            return "IssuedCode[plainCode=***, hash=<redacted>]";
        }
    }
}
