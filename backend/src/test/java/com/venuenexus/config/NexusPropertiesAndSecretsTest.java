package com.venuenexus.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NexusPropertiesAndSecretsTest {

    @Test
    @DisplayName("Local and test profiles permit mock SMS and optional dev secrets")
    void localAndTestProfilesAllowMockAndDefaults() {
        NexusProperties props = new NexusProperties();
        props.getSms().setProvider(NexusProperties.SmsProviderMode.MOCK);

        MockEnvironment localEnv = new MockEnvironment();
        localEnv.setActiveProfiles("local");
        assertThatCode(() -> new NexusSecretsStartupValidator(props, localEnv).validate())
                .doesNotThrowAnyException();

        MockEnvironment testEnv = new MockEnvironment();
        testEnv.setActiveProfiles("test");
        assertThatCode(() -> new NexusSecretsStartupValidator(props, testEnv).validate())
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Non-local profile fails fast when mock SMS is enabled or secrets are missing/too short without leaking secret values")
    void nonLocalProfileFailsFastOnMissingSecretsOrMockSms() {
        NexusProperties props = new NexusProperties();
        props.getSms().setProvider(NexusProperties.SmsProviderMode.MOCK);
        props.getSecurity().setOtpPepper("short-secret-value-leak-check");

        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        NexusSecretsStartupValidator validator = new NexusSecretsStartupValidator(props, prodEnv);

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("nexus.sms.provider=mock")
                .hasMessageContaining("OTP_PEPPER")
                .hasMessageContaining("MOBILE_ENC_KEY")
                .hasMessageContaining("NEXUS_SESSION_SIGNING_KEY")
                .hasMessageContaining("NEXUS_SCAN_CONTEXT_SIGNING_KEY")
                .hasMessageNotContaining("short-secret-value-leak-check");
    }

    @Test
    @DisplayName("Demo profile rejects mock SMS and accepts strong secrets with provider SMS")
    void demoProfileRejectsMockAndAcceptsStrongSecrets() {
        NexusProperties props = validProdProperties();
        props.getSms().setProvider(NexusProperties.SmsProviderMode.MOCK);

        MockEnvironment demoEnv = new MockEnvironment();
        demoEnv.setActiveProfiles("demo");
        assertThatThrownBy(() -> new NexusSecretsStartupValidator(props, demoEnv).validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("nexus.sms.provider=mock");

        props.getSms().setProvider(NexusProperties.SmsProviderMode.PROVIDER);
        assertThatCode(() -> new NexusSecretsStartupValidator(props, demoEnv).validate())
                .doesNotThrowAnyException();
    }

    private NexusProperties validProdProperties() {
        NexusProperties props = new NexusProperties();
        props.getSms().setProvider(NexusProperties.SmsProviderMode.PROVIDER);
        props.getSms().setApiKey("valid-provider-api-key-value-1234567890");
        props.getStorage().setProvider(NexusProperties.StorageProviderMode.LOCAL);
        props.getSecurity().setOtpPepper("a".repeat(32));
        props.getSecurity().setMobileEncKey("b".repeat(32));
        props.getSecurity().setSessionSigningKey("c".repeat(32));
        props.getSecurity().setScanContextSigningKey("d".repeat(32));
        return props;
    }
}
