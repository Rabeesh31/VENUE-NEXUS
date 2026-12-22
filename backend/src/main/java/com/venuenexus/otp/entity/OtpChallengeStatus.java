package com.venuenexus.otp.entity;

/**
 * Lifecycle state for an {@link OtpChallenge}.
 */
public enum OtpChallengeStatus {
    SENT,
    VERIFIED,
    EXPIRED,
    LOCKED
}
