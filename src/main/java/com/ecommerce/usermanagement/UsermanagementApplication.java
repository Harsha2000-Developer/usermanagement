package com.ecommerce.usermanagement;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point of the user profile service.
 *
 * <p>The service stores customer profiles keyed by the identity provider's subject ID and publishes
 * {@code users.v1} events so other services can keep a local list of known users.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class UsermanagementApplication {

    /**
     * Starts the application.
     *
     * @param args command line arguments passed to Spring Boot
     */
    public static void main(String[] args) {
        SpringApplication.run(UsermanagementApplication.class, args);
    }
}
