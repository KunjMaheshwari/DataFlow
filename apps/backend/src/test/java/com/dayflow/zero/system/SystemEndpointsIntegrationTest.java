package com.dayflow.zero.system;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayflow.zero.common.CorrelationIdFilter;
import com.dayflow.zero.security.LocalSecurityFilter;
import com.dayflow.zero.system.infrastructure.ParentProcessWatchdog;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SystemEndpointsIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-sys-test-");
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
    void shouldReturnHealthAndDiagnosticsWithCorrelationHeader() throws Exception {
        HttpRequest healthReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/system/health"))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header(CorrelationIdFilter.REQUEST_ID_HEADER, "phase3-trace-001")
                .GET()
                .build();
        HttpResponse<String> healthResp = http.send(healthReq, HttpResponse.BodyHandlers.ofString());
        assertThat(healthResp.statusCode()).isEqualTo(200);
        assertThat(healthResp.headers().firstValue(CorrelationIdFilter.REQUEST_ID_HEADER))
                .contains("phase3-trace-001");
        JsonNode health = mapper.readTree(healthResp.body());
        assertThat(health.get("status").asText()).isEqualTo("UP");
        assertThat(health.get("version").asText()).isEqualTo("0.1.0");
        assertThat(health.get("dbSchemaVersion").asText()).isEqualTo("3");
        assertThat(health.get("uptimeMs").asLong()).isGreaterThanOrEqualTo(0);

        HttpRequest diagReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/system/diagnostics"))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .GET()
                .build();
        HttpResponse<String> diagResp = http.send(diagReq, HttpResponse.BodyHandlers.ofString());
        assertThat(diagResp.statusCode()).isEqualTo(200);
        assertThat(diagResp.headers().firstValue(CorrelationIdFilter.REQUEST_ID_HEADER)).isPresent();
        JsonNode diag = mapper.readTree(diagResp.body());
        assertThat(diag.get("dataDir").asText()).isEqualTo(TEMP_DATA_DIR.toAbsolutePath().normalize().toString());
        assertThat(diag.get("dbSizeBytes").asLong()).isGreaterThan(0);
        assertThat(diag.get("ollamaEnabled").asBoolean()).isFalse();
        assertThat(diag.get("ollamaReachable").asBoolean()).isFalse();
    }

    @Test
    void shouldPersistAndRetrieveSettings() throws Exception {
        HttpRequest patchReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/system/settings"))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(
                        "{\"ui.theme\":\"dark\",\"backup.retentionDays\":7}"))
                .build();
        HttpResponse<String> patchResp = http.send(patchReq, HttpResponse.BodyHandlers.ofString());
        assertThat(patchResp.statusCode()).isEqualTo(200);

        HttpRequest getReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/system/settings"))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .GET()
                .build();
        HttpResponse<String> getResp = http.send(getReq, HttpResponse.BodyHandlers.ofString());
        assertThat(getResp.statusCode()).isEqualTo(200);
        JsonNode settings = mapper.readTree(getResp.body()).get("settings");
        assertThat(settings.get("ui.theme").asText()).isEqualTo("dark");
        assertThat(settings.get("backup.retentionDays").asInt()).isEqualTo(7);
    }

    @Test
    void shouldReturnRfc9457ValidationErrorsForInvalidSettingsAndMalformedJson() throws Exception {
        // Invalid key characters
        HttpRequest invalidKeyReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/system/settings"))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header(CorrelationIdFilter.REQUEST_ID_HEADER, "phase3-invalid-key")
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"bad key!\":\"x\"}"))
                .build();
        HttpResponse<String> invalidKeyResp = http.send(invalidKeyReq, HttpResponse.BodyHandlers.ofString());
        assertThat(invalidKeyResp.statusCode()).isEqualTo(400);
        assertThat(invalidKeyResp.headers().firstValue("Content-Type").orElse(""))
                .contains("application/problem+json");
        JsonNode err = mapper.readTree(invalidKeyResp.body());
        assertThat(err.get("code").asText()).isEqualTo("VALIDATION_ERROR");
        assertThat(err.get("requestId").asText()).isEqualTo("phase3-invalid-key");
        assertThat(err.get("errors").isArray()).isTrue();

        // Empty settings object rejected by Jakarta @NotEmpty
        HttpRequest emptyReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/system/settings"))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        HttpResponse<String> emptyResp = http.send(emptyReq, HttpResponse.BodyHandlers.ofString());
        assertThat(emptyResp.statusCode()).isEqualTo(400);

        // Malformed JSON rejected cleanly
        HttpRequest malformedReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/system/settings"))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{not-valid-json"))
                .build();
        HttpResponse<String> malformedResp = http.send(malformedReq, HttpResponse.BodyHandlers.ofString());
        assertThat(malformedResp.statusCode()).isEqualTo(400);
        assertThat(mapper.readTree(malformedResp.body()).get("code").asText())
                .isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void shouldTriggerParentWatchdogOnStdinEof() throws Exception {
        PipedOutputStream parentOut = new PipedOutputStream();
        PipedInputStream childIn = new PipedInputStream(parentOut);
        CountDownLatch shutdownTriggered = new CountDownLatch(1);

        ParentProcessWatchdog.startStdinWatcher(childIn, shutdownTriggered::countDown);

        parentOut.close();

        assertThat(shutdownTriggered.await(2, TimeUnit.SECONDS)).isTrue();
    }
}
