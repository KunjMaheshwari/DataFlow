package com.dayflow.zero.profile;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayflow.zero.security.LocalSecurityFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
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
class ProfileIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    // Minimal valid 1x1 PNG bytes
    private static final byte[] SAMPLE_PNG = new byte[] {
        (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
        0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, (byte) 0xC4, (byte) 0x89
    };

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-profile-test-");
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
    void shouldAutoCreateDefaultProfileUpdateFieldsAndValidateInputs() throws Exception {
        // 1. Auto-create default local profile on first GET
        HttpResponse<String> initialResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/profile"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(initialResp.statusCode()).isEqualTo(200);
        JsonNode initial = mapper.readTree(initialResp.body());
        assertThat(initial.get("id").asText()).hasSize(36);
        assertThat(initial.get("displayName").asText()).isEqualTo("Local User");
        assertThat(initial.get("hasAvatar").asBoolean()).isFalse();

        // 2. Update profile
        HttpResponse<String> patchResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/profile"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .header("Content-Type", "application/json")
                        .method("PATCH", HttpRequest.BodyPublishers.ofString("""
                                {
                                  "displayName": "Ada Lovelace",
                                  "email": "ada@local.example",
                                  "preferredLanguage": "en",
                                  "timezone": "Asia/Kolkata"
                                }
                                """))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(patchResp.statusCode()).isEqualTo(200);
        JsonNode updated = mapper.readTree(patchResp.body());
        assertThat(updated.get("displayName").asText()).isEqualTo("Ada Lovelace");
        assertThat(updated.get("email").asText()).isEqualTo("ada@local.example");
        assertThat(updated.get("timezone").asText()).isEqualTo("Asia/Kolkata");

        // 3. Reject invalid email & invalid timezone
        HttpResponse<String> badEmailResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/profile"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .header("Content-Type", "application/json")
                        .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"email\":\"not-an-email\"}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(badEmailResp.statusCode()).isEqualTo(400);
        assertThat(mapper.readTree(badEmailResp.body()).get("code").asText()).isEqualTo("VALIDATION_ERROR");

        HttpResponse<String> badZoneResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/profile"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .header("Content-Type", "application/json")
                        .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"timezone\":\"Mars/Olympus\"}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(badZoneResp.statusCode()).isEqualTo(400);

        // 4. Reject unauthenticated access
        HttpResponse<String> unauthResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/profile"))
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(unauthResp.statusCode()).isEqualTo(401);
    }

    @Test
    void shouldUploadFetchRemoveAvatarAndRejectInvalidFiles() throws Exception {
        // Upload valid PNG
        String boundary = "----DayFlowTestBoundary";
        byte[] validBody = buildMultipart(boundary, "avatar.png", "image/png", SAMPLE_PNG);
        HttpResponse<String> uploadResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/profile/avatar"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(validBody))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(uploadResp.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(uploadResp.body()).get("hasAvatar").asBoolean()).isTrue();

        // Fetch avatar bytes
        HttpResponse<byte[]> getResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/profile/avatar"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(getResp.statusCode()).isEqualTo(200);
        assertThat(getResp.headers().firstValue("Content-Type").orElse("")).contains("image/png");
        assertThat(getResp.body()).isEqualTo(SAMPLE_PNG);

        // Reject spoofed non-image file
        byte[] fakeBody = buildMultipart(boundary, "evil.png", "image/png", "not-a-png".getBytes(StandardCharsets.UTF_8));
        HttpResponse<String> fakeResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/profile/avatar"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(fakeBody))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(fakeResp.statusCode()).isEqualTo(400);

        // Reject oversized PNG (> 2 MB) with 400 VALIDATION_ERROR
        byte[] oversizedPng = new byte[(2 * 1024 * 1024) + 128];
        System.arraycopy(SAMPLE_PNG, 0, oversizedPng, 0, SAMPLE_PNG.length);
        byte[] oversizedBody = buildMultipart(boundary, "huge.png", "image/png", oversizedPng);
        HttpResponse<String> oversizedResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/profile/avatar"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(oversizedBody))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(oversizedResp.statusCode()).isEqualTo(400);
        assertThat(mapper.readTree(oversizedResp.body()).get("code").asText()).isEqualTo("VALIDATION_ERROR");

        // Verify avatar survives full settings reset
        HttpResponse<String> resetResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/settings/reset"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString("{}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(resetResp.statusCode()).isEqualTo(200);

        HttpResponse<byte[]> avatarAfterReset = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/profile/avatar"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(avatarAfterReset.statusCode()).isEqualTo(200);
        assertThat(avatarAfterReset.body()).isEqualTo(SAMPLE_PNG);

        // Delete avatar
        HttpResponse<String> delResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/profile/avatar"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .DELETE()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(delResp.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(delResp.body()).get("hasAvatar").asBoolean()).isFalse();
    }

    private static byte[] buildMultipart(String boundary, String filename, String contentType, byte[] data)
            throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(data);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }
}
