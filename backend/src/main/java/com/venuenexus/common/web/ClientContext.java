package com.venuenexus.common.web;

/**
 * Caller network and device metadata used only for hashed rate limiting.
 */
public record ClientContext(String ip, String deviceId) {
    @Override
    public String toString() {
        return "ClientContext[redacted]";
    }
}
