package com.venuenexus.security.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.common.error.ApiError;
import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.common.util.ClientIpResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;

/**
 * Filter providing rate limiting on critical and resource-intensive endpoints.
 * Protects authentication (/api/v1/auth/**) and search endpoints from volumetric abuse.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
public class RateLimitingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitingFilter.class);

    private static final String RATE_LIMIT_PREFIX = "rate:ip:";
    private static final int AUTH_LIMIT_PER_MINUTE = 60; // Max 60 auth requests per minute per IP
    private static final int GENERAL_LIMIT_PER_MINUTE = 300; // Max 300 general API requests per minute per IP

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public RateLimitingFilter(
            @Autowired(required = false) StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        // If Redis is not available (e.g. lightweight slice tests), pass through
        if (redisTemplate == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        // Only rate limit API requests
        if (!path.startsWith("/api/v1/")) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientIp = ClientIpResolver.resolveClientIp(request);
        boolean isAuthRoute = path.startsWith("/api/v1/auth/");
        int limit = isAuthRoute ? AUTH_LIMIT_PER_MINUTE : GENERAL_LIMIT_PER_MINUTE;
        String routeType = isAuthRoute ? "auth" : "general";

        long currentMinute = System.currentTimeMillis() / 60000;
        String redisKey = RATE_LIMIT_PREFIX + routeType + ":" + clientIp + ":" + currentMinute;

        try {
            Long currentCount = redisTemplate.opsForValue().increment(redisKey);
            if (currentCount != null && currentCount == 1) {
                redisTemplate.expire(redisKey, Duration.ofMinutes(2));
            }

            if (currentCount != null && currentCount > limit) {
                log.warn("Rate limit exceeded for IP: {} on route: {} [count={}, limit={}]",
                        clientIp, path, currentCount, limit);

                String traceId = TraceIdFilter.getCurrentTraceId();
                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setHeader("Retry-After", "60");
                response.setHeader(TraceIdFilter.TRACE_HEADER, traceId);

                ApiError apiError = new ApiError(
                        HttpStatus.TOO_MANY_REQUESTS.value(),
                        "RATE_LIMIT_EXCEEDED",
                        "Too many requests. Please slow down and try again later.",
                        path,
                        traceId,
                        null
                );

                response.getWriter().write(objectMapper.writeValueAsString(apiError));
                return;
            }
        } catch (Exception ex) {
            // Fail open for rate limiting if Redis connection has transient issue so traffic isn't dropped
            log.warn("Rate limiting Redis lookup failed: {}", ex.getMessage());
        }

        filterChain.doFilter(request, response);
    }
}
