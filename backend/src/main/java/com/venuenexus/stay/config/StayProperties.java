package com.venuenexus.stay.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "nexus.stay")
public record StayProperties(
        int codeLength,
        int lockMinutes,
        int maxSessions
) {
    public StayProperties {
        if (codeLength <= 0) {
            codeLength = 6;
        }
        if (lockMinutes <= 0) {
            lockMinutes = 15;
        }
        if (maxSessions <= 0) {
            maxSessions = 4;
        }
    }
}
