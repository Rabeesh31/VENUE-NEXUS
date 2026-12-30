package com.venuenexus.security;

import jakarta.annotation.PostConstruct;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Prevents combining production-like profiles ({@code release}, {@code demo}) with
 * local-login profiles ({@code local}, {@code test}).
 */
@Component
public class ProfileGuard {

    private final Environment environment;

    public ProfileGuard(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    void validateProfiles() {
        Set<String> active = Arrays.stream(environment.getActiveProfiles())
                .map(String::toLowerCase)
                .collect(Collectors.toSet());
        boolean isProdLike = active.contains("release") || active.contains("demo");
        boolean isLocalOrTest = active.contains("local") || active.contains("test");
        if (isProdLike && isLocalOrTest) {
            throw new IllegalStateException(
                    "Invalid profile combination " + active + ": cannot combine release/demo with local/test");
        }
    }
}
