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

    @Min(0)
    private int handoffGraceMinutes = 10;

    @Min(1)
    private int orderViewTtlMinutes = 120;

    private String credentialSigningKey = "";
    private String orderViewSigningKey = "";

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

    public int getHandoffGraceMinutes() {
        return handoffGraceMinutes;
    }

    public void setHandoffGraceMinutes(int handoffGraceMinutes) {
        this.handoffGraceMinutes = handoffGraceMinutes;
    }

    public int getOrderViewTtlMinutes() {
        return orderViewTtlMinutes;
    }

    public void setOrderViewTtlMinutes(int orderViewTtlMinutes) {
        this.orderViewTtlMinutes = orderViewTtlMinutes;
    }

    public String getCredentialSigningKey() {
        return credentialSigningKey;
    }

    public void setCredentialSigningKey(String credentialSigningKey) {
        this.credentialSigningKey = credentialSigningKey;
    }

    public String getOrderViewSigningKey() {
        return orderViewSigningKey;
    }

    public void setOrderViewSigningKey(String orderViewSigningKey) {
        this.orderViewSigningKey = orderViewSigningKey;
    }

    @Override
    public String toString() {
        return "SessionProperties{"
                + "idleTimeoutMinutes=" + idleTimeoutMinutes
                + ", pendingConfirmationTimeoutMinutes=" + pendingConfirmationTimeoutMinutes
                + ", absoluteTimeoutHours=" + absoluteTimeoutHours
                + ", activityThrottleSeconds=" + activityThrottleSeconds
                + ", handoffGraceMinutes=" + handoffGraceMinutes
                + ", orderViewTtlMinutes=" + orderViewTtlMinutes
                + ", credentialSigningKeyConfigured=" + (credentialSigningKey != null && !credentialSigningKey.isBlank())
                + ", orderViewSigningKeyConfigured=" + (orderViewSigningKey != null && !orderViewSigningKey.isBlank())
                + '}';
    }
}
