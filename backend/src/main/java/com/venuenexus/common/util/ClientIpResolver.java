package com.venuenexus.common.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Utility for safely resolving client IP addresses from HTTP requests or thread context.
 */
public final class ClientIpResolver {

    private static final String DEFAULT_IP = "127.0.0.1";

    private ClientIpResolver() {}

    public static String resolveCurrentClientIp() {
        try {
            var attrs = RequestContextHolder.getRequestAttributes();
            if (attrs instanceof ServletRequestAttributes servletAttrs) {
                return resolveClientIp(servletAttrs.getRequest());
            }
        } catch (Exception ignored) {
        }
        return DEFAULT_IP;
    }

    public static String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return DEFAULT_IP;
        }
        String remoteAddr = request.getRemoteAddr();
        return (remoteAddr != null && !remoteAddr.isBlank()) ? remoteAddr : DEFAULT_IP;
    }
}
