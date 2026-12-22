package com.venuenexus.common.security.service;

/**
 * Cryptographic operations for Sprint 2 credential, OTP, and customer mobile privacy.
 * Guarantees no plaintext OTPs, raw QR tokens, or unencrypted lookup mobile numbers are persisted.
 */
public interface SensitiveDataCryptoService {

    /**
     * Computes SHA-256 hex digest (64 lowercase hex characters) for raw QR tokens.
     */
    String sha256Hex(String rawToken);

    /**
     * Computes keyed HMAC-SHA256 hex digest (64 lowercase hex characters) for normalized E.164 mobile lookup.
     */
    String hashMobile(String e164Mobile);

    /**
     * Encrypts normalized E.164 mobile number using AES-256-GCM with a fresh random IV.
     */
    byte[] encryptMobile(String e164Mobile);

    /**
     * Decrypts AES-256-GCM ciphertext back to the E.164 mobile number.
     */
    String decryptMobile(byte[] encryptedMobile);

    /**
     * Produces a display-safe masked mobile string (e.g., "+91 •••••• 3210").
     */
    String maskMobile(String e164Mobile);

    /**
     * Generates a random 16-byte salt encoded as 32 lowercase hex characters.
     */
    String generateSaltHex();

    /**
     * Computes HMAC-SHA256(otp, otpPepper + ":" + salt) as 64 lowercase hex characters.
     */
    String hashOtp(String otp, String salt);

    /**
     * Constant-time verification of a candidate OTP against a stored OTP hash and salt.
     */
    boolean verifyOtpConstantTime(String otp, String salt, String expectedOtpHash);
}
