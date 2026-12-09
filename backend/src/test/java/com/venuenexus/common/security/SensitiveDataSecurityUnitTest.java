package com.venuenexus.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.common.util.MoneyUtils;
import com.venuenexus.otp.entity.OtpChallenge;
import com.venuenexus.otp.entity.OtpChallengeStatus;
import com.venuenexus.resource.entity.QrCredential;
import com.venuenexus.resource.entity.QrCredentialStatus;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionState;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SensitiveDataSecurityUnitTest {

    private AesGcmSensitiveDataCryptoService createCrypto() {
        CryptoProperties props = new CryptoProperties();
        props.setOtpPepper("unit-test-otp-pepper");
        props.setMobileHashPepper("unit-test-mobile-pepper");
        props.setMobileEncryptionKey(Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes()));
        return new AesGcmSensitiveDataCryptoService(props);
    }

    @Test
    void mobileEncryptionRoundTripUsesUniqueIvsAndHashesDeterministically() {
        AesGcmSensitiveDataCryptoService crypto = createCrypto();
        String mobile = "+919876543210";

        String hash1 = crypto.hashMobile(mobile);
        String hash2 = crypto.hashMobile(mobile);
        assertThat(hash1).hasSize(64).isEqualTo(hash2);

        byte[] enc1 = crypto.encryptMobile(mobile);
        byte[] enc2 = crypto.encryptMobile(mobile);
        assertThat(enc1).isNotEqualTo(enc2);
        assertThat(crypto.decryptMobile(enc1)).isEqualTo(mobile);
        assertThat(crypto.decryptMobile(enc2)).isEqualTo(mobile);
        assertThat(crypto.maskMobile(mobile)).isEqualTo("+91 •••••• 3210");
    }

    @Test
    void otpHashingAndConstantTimeVerificationWorkWithoutPlaintext() {
        AesGcmSensitiveDataCryptoService crypto = createCrypto();
        String salt = crypto.generateSaltHex();
        assertThat(salt).hasSize(32);

        String otpHash = crypto.hashOtp("654321", salt);
        assertThat(otpHash).hasSize(64).doesNotContain("654321");
        assertThat(crypto.verifyOtpConstantTime("654321", salt, otpHash)).isTrue();
        assertThat(crypto.verifyOtpConstantTime("123456", salt, otpHash)).isFalse();
    }

    @Test
    void sensitiveFieldsNeverAppearInToStringOrJsonSerialization() throws Exception {
        AesGcmSensitiveDataCryptoService crypto = createCrypto();
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

        String qrHash = crypto.sha256Hex("super-secret-qr-token");
        String mobileHash = crypto.hashMobile("+919876543210");
        byte[] mobileEnc = crypto.encryptMobile("+919876543210");
        String salt = crypto.generateSaltHex();
        String otpHash = crypto.hashOtp("991122", salt);

        QrCredential qr = QrCredential.builder()
                .tenantId(UUID.randomUUID()).resourceId(UUID.randomUUID())
                .tokenHash(qrHash).version(1).status(QrCredentialStatus.ACTIVE).build();
        OtpChallenge otp = OtpChallenge.builder()
                .tenantId(UUID.randomUUID()).venueId(UUID.randomUUID()).resourceId(UUID.randomUUID())
                .mobileHash(mobileHash).mobileEnc(mobileEnc).otpHash(otpHash).salt(salt)
                .status(OtpChallengeStatus.SENT).expiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(5)).build();
        CustomerSession session = CustomerSession.builder()
                .tenantId(UUID.randomUUID()).venueId(UUID.randomUUID()).resourceId(UUID.randomUUID())
                .mobileHash(mobileHash).mobileEnc(mobileEnc).state(SessionState.ACTIVE)
                .lastActivityAt(OffsetDateTime.now(ZoneOffset.UTC))
                .expiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusHours(6)).build();

        assertThat(qr.toString()).doesNotContain(qrHash);
        assertThat(otp.toString()).doesNotContain(otpHash).doesNotContain(salt).doesNotContain(mobileHash);
        assertThat(session.toString()).doesNotContain(mobileHash);

        String qrJson = mapper.writeValueAsString(qr);
        String otpJson = mapper.writeValueAsString(otp);
        String sessionJson = mapper.writeValueAsString(session);

        assertThat(qrJson).doesNotContain(qrHash);
        assertThat(otpJson).doesNotContain(otpHash).doesNotContain(salt).doesNotContain(mobileHash);
        assertThat(sessionJson).doesNotContain(mobileHash);
    }

    @Test
    void moneyUtilsConvertsExactBigDecimalWithoutFloatingPointLoss() {
        assertThat(MoneyUtils.paiseToBigDecimal(48000L)).isEqualByComparingTo(new BigDecimal("480.00"));
        assertThat(MoneyUtils.bigDecimalToPaise(new BigDecimal("480.50"))).isEqualTo(48050L);
        assertThat(MoneyUtils.multiplyPaise(19995L, 3)).isEqualTo(59985L);

        assertThatThrownBy(() -> MoneyUtils.paiseToBigDecimal(-1L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MoneyUtils.bigDecimalToPaise(new BigDecimal("-0.01"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MoneyUtils.multiplyPaise(100L, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
