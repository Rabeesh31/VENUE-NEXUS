package com.venuenexus.payment.entity;

/**
 * Processing outcome of an incoming provider webhook event.
 */
public enum WebhookOutcome {
    RECEIVED,
    APPLIED,
    IGNORED,
    FAILED
}
