package com.dayflow.zero.system;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayflow.zero.security.LocalSecurityFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SettingsApiIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-settings-api-test-");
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
    void shouldPersistStructuredSettingsValidateInputsAndPreserveProfileOnReset() throws Exception {
        // 1. Set a custom local profile first so we can verify reset NEVER deletes it
        HttpResponse<String> profilePatch = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/profile"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .header("Content-Type", "application/json")
                        .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"displayName\":\"Grace Hopper\"}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(profilePatch.statusCode()).isEqualTo(200);

        // 2. Patch appearance & regional & productivity settings
        HttpResponse<String> appResp = patchCategory("appearance",
                "{\"theme\":\"dark\",\"accentColor\":\"emerald\",\"density\":\"compact\",\"sidebarCollapsed\":true}");
        assertThat(appResp.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(appResp.body()).get("theme").asText()).isEqualTo("dark");

        HttpResponse<String> regResp = patchCategory("regional",
                "{\"timezone\":\"America/New_York\",\"timeFormat\":\"24h\",\"dateFormat\":\"YYYY-MM-DD\"}");
        assertThat(regResp.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(regResp.body()).get("timezone").asText()).isEqualTo("America/New_York");

        HttpResponse<String> prodResp = patchCategory("productivity",
                "{\"defaultTaskDurationMinutes\":45,\"workingStartTime\":\"08:30\",\"workingEndTime\":\"17:30\"}");
        assertThat(prodResp.statusCode()).isEqualTo(200);

        // 3. Reject invalid values (bad timezone, end <= start, bad enum)
        assertThat(patchCategory("regional", "{\"timezone\":\"Not/A_Zone\"}").statusCode()).isEqualTo(400);
        assertThat(patchCategory("productivity", "{\"workingStartTime\":\"18:00\",\"workingEndTime\":\"09:00\"}").statusCode())
                .isEqualTo(400);
        assertThat(patchCategory("appearance", "{\"accentColor\":\"neon-pink\"}").statusCode()).isEqualTo(400);
        assertThat(patchCategory("notifications", "{\"defaultReminderLeadMinutes\":99999}").statusCode()).isEqualTo(400);
        assertThat(patchCategory("unknown-cat", "{\"x\":1}").statusCode()).isEqualTo(400);

        // 4. Category reset: reset ONLY appearance, regional remains intact
        HttpResponse<String> resetAppearance = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/settings/reset"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"category\":\"appearance\"}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(resetAppearance.statusCode()).isEqualTo(200);
        JsonNode afterCatReset = mapper.readTree(resetAppearance.body());
        assertThat(afterCatReset.get("resetScope").asText()).isEqualTo("appearance");
        assertThat(afterCatReset.get("settings").get("appearance").get("theme").asText()).isEqualTo("system");
        assertThat(afterCatReset.get("settings").get("regional").get("timezone").asText()).isEqualTo("America/New_York");

        // 5. Full reset: resets all settings, preserves local_profile
        HttpResponse<String> resetAll = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/settings/reset"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString("{}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(resetAll.statusCode()).isEqualTo(200);
        JsonNode afterFullReset = mapper.readTree(resetAll.body());
        assertThat(afterFullReset.get("resetScope").asText()).isEqualTo("all");
        assertThat(afterFullReset.get("settings").get("regional").get("timezone").asText()).isEqualTo("UTC");

        // Profile MUST survive settings reset
        HttpResponse<String> profileAfterReset = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/profile"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(profileAfterReset.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(profileAfterReset.body()).get("displayName").asText())
                .isEqualTo("Grace Hopper");
    }

    private HttpResponse<String> patchCategory(String category, String json) throws Exception {
        return http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/settings/" + category))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .header("Content-Type", "application/json")
                        .method("PATCH", HttpRequest.BodyPublishers.ofString(json))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
