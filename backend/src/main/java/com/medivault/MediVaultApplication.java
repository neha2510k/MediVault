package com.medivault;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * MediVaultApplication — Entry point for the Spring Boot application.
 *
 * @SpringBootApplication is a convenience annotation that combines:
 *   - @Configuration: marks this class as a Spring configuration source
 *   - @EnableAutoConfiguration: tells Spring Boot to auto-configure beans
 *   - @ComponentScan: scans com.medivault.** for @Component, @Service, etc.
 */
@SpringBootApplication
public class MediVaultApplication {

    public static void main(String[] args) {
        SpringApplication.run(MediVaultApplication.class, args);
        System.out.println("""

            ╔══════════════════════════════════════════════════════╗
            ║   MediVault Backend Started Successfully!            ║
            ║   AI-Powered Privacy-Preserving Medical Black Box    ║
            ║   API available at: http://localhost:8080/api        ║
            ╚══════════════════════════════════════════════════════╝
            """);
    }
}
