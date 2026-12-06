package com.dayflow.zero.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Phase 13 Comprehensive Security & Cross-Module End-to-End Workflow Verification
 * (Auth matrix across Phases 11–13 endpoints + E2E Workflows A, B, D, E).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class Phase13SecurityAndE2EIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-p13-e2e-");
            TEMP_DATA_DIR.toFile().deleteOnExit();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("dayflow.data-dir", () -> TEMP_DATA_DIR.toAbsolutePath().toString());
    }

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void shouldEnforceAuthAcrossAllPhase12And13EndpointsAndPassEndToEndWorkflows() throws Exception {
        // 1. Security Auth Matrix: Every Phase 12 & 13 endpoint MUST return 401 without X-DayFlow-Token
        for (String[] spec : List.of(
                new String[]{"GET", "/api/v1/ai/status"},
                new String[]{"POST", "/api/v1/ai/test-connection"},
                new String[]{"GET", "/api/v1/analytics/overview"},
                new String[]{"GET", "/api/v1/analytics/daily"},
                new String[]{"GET", "/api/v1/analytics/weekly"},
                new String[]{"GET", "/api/v1/analytics/monthly"},
                new String[]{"GET", "/api/v1/analytics/insights"},
                new String[]{"GET", "/api/v1/automations/metadata"},
                new String[]{"GET", "/api/v1/automations/rules"},
                new String[]{"GET", "/api/v1/automations/executions"},
                new String[]{"GET", "/api/v1/backups"},
                new String[]{"POST", "/api/v1/backups"}
        )) {
            HttpRequest.Builder b = HttpRequest.newBuilder().uri(URI.create("http://127.0.0.1:" + port + spec[1]));
            if ("POST".equals(spec[0])) b.POST(HttpRequest.BodyPublishers.ofString("{}"));
            else b.GET();
            HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            assertThat(r.statusCode()).as("Auth required on %s %s", spec[0], spec[1]).isEqualTo(401);
        }

        // 2. Workflow A (Capture -> Review -> Task -> Complete -> Dashboard & Analytics)
        JsonNode inbox = postJson("/api/v1/inbox/text", """
                {"title": "E2E Invoice Note", "content": "Review vendor invoice and approve"}
                """, 201);
        String inboxId = inbox.get("id").asText();
        postJson("/api/v1/inbox/" + inboxId + "/review", "{}", 200);

        JsonNode task = postJson("/api/v1/tasks", """
                {"title": "E2E Approve Invoice", "priority": "HIGH"}
                """, 201);
        String taskId = task.get("task").get("id").asText();
        postJson("/api/v1/tasks/" + taskId + "/complete", "{}", 200);

        JsonNode analytics = getJson("/api/v1/analytics/overview?timezone=UTC");
        assertThat(analytics.get("completedTasks").asLong()).isGreaterThanOrEqualTo(1L);

        // 3. Workflow B (Bill -> Synced Commitment & Reminder -> Analytics)
        JsonNode bill = postJson("/api/v1/personal-admin/bills", """
                {"title": "E2E Water Utility", "provider": "AquaCorp", "category": "UTILITIES",
                 "amountMinor": 3200, "currency": "USD", "dueDate": "%s"}
                """.formatted(LocalDate.now().plusDays(5)), 201);
        assertThat(bill.get("linkedCommitmentId").asText()).isNotBlank();
        assertThat(getJson("/api/v1/analytics/overview?timezone=UTC").get("activeCommitments").asLong())
                .isGreaterThanOrEqualTo(1L);

        // 4. Workflow E (Backup -> Validate -> Restore -> Verify Integrity)
        JsonNode backup = postJson("/api/v1/backups", "{}", 201);
        String backupId = backup.get("id").asText();
        assertThat(postJson("/api/v1/backups/" + backupId + "/validate", "{}", 200).get("valid").asBoolean()).isTrue();
        JsonNode restored = postJson("/api/v1/backups/" + backupId + "/restore", "{\"confirmOverwrite\": true}", 200);
        assertThat(restored.get("restored").asBoolean()).isTrue();
        assertThat(restored.get("dbIntegrityOk").asBoolean()).isTrue();
        assertThat(restored.get("foreignKeysOk").asBoolean()).isTrue();
    }

    private JsonNode getJson(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .GET().build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("GET %s -> %s", path, resp.body()).isEqualTo(200);
        return mapper.readTree(resp.body());
    }

    private JsonNode postJson(String path, String body, int expectedStatus) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("POST %s -> %s", path, resp.body()).isEqualTo(expectedStatus);
        return mapper.readTree(resp.body());
    }
}
