package com.venuenexus.session.config;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration properties for customer session timeouts and credential signing.
 */
@Validated
@ConfigurationProperties(prefix = "nexus.session")
public class SessionProperties {

    @Min(1)
    private int idleTimeoutMinutes = 15;

    @Min(1)
    private int pendingConfirmationTimeoutMinutes = 10;

    @Min(1)
    private int absoluteTimeoutHours = 6;

    @Min(1)
    private int activityThrottleSeconds = 30;

    private String credentialSigningKey = "";

    public int getIdleTimeoutMinutes() {
        return idleTimeoutMinutes;
    }

    public void setIdleTimeoutMinutes(int idleTimeoutMinutes) {
        this.idleTimeoutMinutes = idleTimeoutMinutes;
    }

    public int getPendingConfirmationTimeoutMinutes() {
        return pendingConfirmationTimeoutMinutes;
    }

    public void setPendingConfirmationTimeoutMinutes(int pendingConfirmationTimeoutMinutes) {
        this.pendingConfirmationTimeoutMinutes = pendingConfirmationTimeoutMinutes;
    }

    public int getAbsoluteTimeoutHours() {
        return absoluteTimeoutHours;
    }

    public void setAbsoluteTimeoutHours(int absoluteTimeoutHours) {
        this.absoluteTimeoutHours = absoluteTimeoutHours;
    }

    public int getActivityThrottleSeconds() {
        return activityThrottleSeconds;
    }

    public void setActivityThrottleSeconds(int activityThrottleSeconds) {
        this.activityThrottleSeconds = activityThrottleSeconds;
    }

    public String getCredentialSigningKey() {
        return credentialSigningKey;
    }

    public void setCredentialSigningKey(String credentialSigningKey) {
        this.credentialSigningKey = credentialSigningKey;
    }

    @Override
    public String toString() {
        return "SessionProperties{"
                + "idleTimeoutMinutes=" + idleTimeoutMinutes
                + ", pendingConfirmationTimeoutMinutes=" + pendingConfirmationTimeoutMinutes
                + ", absoluteTimeoutHours=" + absoluteTimeoutHours
                + ", activityThrottleSeconds=" + activityThrottleSeconds
                + ", credentialSigningKeyConfigured=" + (credentialSigningKey != null && !credentialSigningKey.isBlank())
                + '}';
    }
}
