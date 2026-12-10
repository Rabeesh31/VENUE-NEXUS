package com.venuenexus;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class VenueNexusPhase3Application {

    public static void main(String[] args) {
        SpringApplication.run(VenueNexusPhase3Application.class, args);
    }
}
