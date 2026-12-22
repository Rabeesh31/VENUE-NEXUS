package com.venuenexus.catalogue.seed;

import com.venuenexus.catalogue.service.DemoCatalogueSeedService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Development/local startup runner for demo catalogue seeding.
 * Never active in production; requires both local/dev profile and explicit property flag.
 */
@Component
@Profile({"local", "dev"})
@ConditionalOnProperty(name = "nexus.seed.demo-catalogue-enabled", havingValue = "true")
@RequiredArgsConstructor
public class DemoCatalogueSeedRunner implements ApplicationRunner {

    private final DemoCatalogueSeedService seedService;

    @Override
    public void run(ApplicationArguments args) {
        seedService.seedIfMissing();
    }
}
