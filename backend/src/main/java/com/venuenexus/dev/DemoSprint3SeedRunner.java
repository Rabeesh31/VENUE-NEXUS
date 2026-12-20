package com.venuenexus.dev;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Local/dev runner for Sprint 3 operational demo seed data.
 */
@Component
@Profile({"local", "dev"})
@ConditionalOnProperty(name = "nexus.seed.demo-sprint3-enabled", havingValue = "true")
@RequiredArgsConstructor
public class DemoSprint3SeedRunner implements ApplicationRunner {

    private final DemoSprint3SeedService seedService;

    @Override
    public void run(ApplicationArguments args) {
        seedService.seedIfMissing();
    }
}
