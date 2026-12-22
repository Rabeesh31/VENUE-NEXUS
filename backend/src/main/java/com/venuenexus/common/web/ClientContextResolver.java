package com.venuenexus.common.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Resolves caller IP (only reading the rightmost {@code X-Forwarded-For} hop when explicitly trusted behind Kong)
 * and bounded optional {@code X-Device-Id}.
 */
@Component
public class ClientContextResolver {

    private final boolean trustForwardedFor;

    @Autowired
    public ClientContextResolver(@Value("${nexus.client.trust-forwarded-for:false}") boolean trustForwardedFor) {
        this.trustForwardedFor = trustForwardedFor;
    }

    public ClientContext resolve(HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        if (trustForwardedFor) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String[] parts = forwarded.split(",");
                String candidate = parts[parts.length - 1].trim();
                if (!candidate.isEmpty()) {
                    ip = candidate;
                }
            }
        }
        String device = request.getHeader("X-Device-Id");
        if (device != null) {
            device = device.trim();
            if (device.isEmpty() || device.length() > 128) {
                device = null;
            }
        }
        return new ClientContext(ip, device);
    }
}
