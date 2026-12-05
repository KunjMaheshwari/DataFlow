package com.dayflow.zero;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * DayFlow Zero local modular monolith entrypoint.
 *
 * <p>Bound strictly to 127.0.0.1 and supervised by the Tauri 2 desktop shell.
 * See ARCHITECTURE.md and SECURITY.md for lifecycle and security contracts.
 */
@SpringBootApplication
@EnableScheduling
public class DayFlowZeroApplication {

    public static void main(String[] args) {
        SpringApplication.run(DayFlowZeroApplication.class, args);
    }
}
