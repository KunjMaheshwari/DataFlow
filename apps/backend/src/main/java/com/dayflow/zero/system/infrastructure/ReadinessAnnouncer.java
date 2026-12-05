package com.dayflow.zero.system.infrastructure;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Emits a single structured JSON readiness event on stdout once Flyway migrations
 * have completed and Tomcat has bound to its ephemeral loopback port.
 *
 * <p>Never includes the session token.
 */
@Component
public class ReadinessAnnouncer {

    private final ServletWebServerApplicationContext webServerContext;
    private final ObjectMapper objectMapper;
    private final String version;

    public ReadinessAnnouncer(
            ServletWebServerApplicationContext webServerContext,
            ObjectMapper objectMapper,
            @Value("${dayflow.version:0.1.0}") String version) {
        this.webServerContext = webServerContext;
        this.objectMapper = objectMapper;
        this.version = version;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        int port = webServerContext.getWebServer().getPort();
        long pid = ProcessHandle.current().pid();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("event", "READY");
        payload.put("port", port);
        payload.put("pid", pid);
        payload.put("version", version);

        try {
            String json = objectMapper.writeValueAsString(payload);
            System.out.println(json);
            System.out.flush();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to emit READY event", e);
        }
    }
}
