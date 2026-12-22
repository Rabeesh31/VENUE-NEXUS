package com.venuenexus.common.security.service;

import com.venuenexus.common.security.CryptoProperties;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Default AES-256-GCM and HMAC-SHA256 implementation of {@link SensitiveDataCryptoService}.
 */
@Service
public class AesGcmSensitiveDataCryptoService implements SensitiveDataCryptoService {

    private static final String AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final int GCM_IV_LENGTH_BYTES = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final int AES_256_KEY_BYTES = 32;
    private static final int SALT_BYTES = 16;

    private final CryptoProperties properties;
    private final SecretKey aesKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public AesGcmSensitiveDataCryptoService(CryptoProperties properties) {
        this.properties = properties;
        byte[] decodedKey = Base64.getDecoder().decode(properties.getMobileEncryptionKey());
        if (decodedKey.length != AES_256_KEY_BYTES) {
            throw new IllegalStateException("MOBILE_ENC_KEY must decode to exactly 32 bytes (256 bits)");
        }
        this.aesKey = new SecretKeySpec(decodedKey, "AES");
    }

    @Override
    public String sha256Hex(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("Token must not be blank");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    @Override
    public String hashMobile(String e164Mobile) {
        String normalized = normalizeMobile(e164Mobile);
        return hmacSha256Hex(properties.getMobileHashPepper(), normalized);
    }

    @Override
    public byte[] encryptMobile(String e164Mobile) {
        String normalized = normalizeMobile(e164Mobile);
        try {
            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] ciphertext = cipher.doFinal(normalized.getBytes(StandardCharsets.UTF_8));

            byte[] output = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, output, 0, iv.length);
            System.arraycopy(ciphertext, 0, output, iv.length, ciphertext.length);
            return output;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to encrypt mobile number", ex);
        }
    }

    @Override
    public String decryptMobile(byte[] encryptedMobile) {
        if (encryptedMobile == null || encryptedMobile.length <= GCM_IV_LENGTH_BYTES) {
            throw new IllegalArgumentException("Encrypted mobile payload is invalid");
        }
        try {
            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            System.arraycopy(encryptedMobile, 0, iv, 0, GCM_IV_LENGTH_BYTES);

            int cipherLength = encryptedMobile.length - GCM_IV_LENGTH_BYTES;
            byte[] ciphertext = new byte[cipherLength];
            System.arraycopy(encryptedMobile, GCM_IV_LENGTH_BYTES, ciphertext, 0, cipherLength);

            Cipher cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] plaintext = cipher.doFinal(ciphertext);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to decrypt mobile number", ex);
        }
    }

    @Override
    public String maskMobile(String e164Mobile) {
        String normalized = normalizeMobile(e164Mobile);
        if (normalized.length() <= 4) {
            return "••••";
        }
        String suffix = normalized.substring(normalized.length() - 4);
        String prefix = normalized.startsWith("+") && normalized.length() >= 7
                ? normalized.substring(0, 3) + " "
                : "";
        return prefix + "•••••• " + suffix;
    }

    @Override
    public String generateSaltHex() {
        byte[] salt = new byte[SALT_BYTES];
        secureRandom.nextBytes(salt);
        return HexFormat.of().formatHex(salt);
    }

    @Override
    public String hashOtp(String otp, String salt) {
        if (otp == null || otp.isBlank() || salt == null || salt.isBlank()) {
            throw new IllegalArgumentException("OTP and salt must not be blank");
        }
        String keyMaterial = properties.getOtpPepper() + ":" + salt;
        return hmacSha256Hex(keyMaterial, otp);
    }

    @Override
    public boolean verifyOtpConstantTime(String otp, String salt, String expectedOtpHash) {
        if (otp == null || salt == null || expectedOtpHash == null) {
            return false;
        }
        String computed = hashOtp(otp, salt);
        return MessageDigest.isEqual(
                computed.getBytes(StandardCharsets.UTF_8),
                expectedOtpHash.getBytes(StandardCharsets.UTF_8)
        );
    }

    private String hmacSha256Hex(String key, String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), HMAC_SHA256));
            byte[] result = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(result);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC-SHA256 calculation failed", ex);
        }
    }

    private String normalizeMobile(String e164Mobile) {
        if (e164Mobile == null || e164Mobile.isBlank()) {
            throw new IllegalArgumentException("Mobile number must not be blank");
        }
        return e164Mobile.trim();
    }
}
