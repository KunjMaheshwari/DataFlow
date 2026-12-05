package com.dayflow.zero.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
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
class SecurityFilterIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-sec-test-");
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

    @Test
    void shouldRejectMissingToken() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/system/health"))
                .GET()
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());

        assertThat(resp.statusCode()).isEqualTo(401);
        assertThat(resp.headers().firstValue("Set-Cookie")).isEmpty();
        assertThat(resp.body()).contains("\"code\":\"UNAUTHORIZED\"");
    }

    @Test
    void shouldRejectInvalidToken() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/system/health"))
                .header(LocalSecurityFilter.TOKEN_HEADER, "wrong-token-123456789012345678901234567890")
                .GET()
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());

        assertThat(resp.statusCode()).isEqualTo(401);
    }

    @Test
    void shouldRejectTokenInQueryParameters() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/system/health?token=" + TEST_TOKEN))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .GET()
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());

        assertThat(resp.statusCode()).isEqualTo(401);
        assertThat(resp.body()).contains("Token in URL rejected");
    }

    @Test
    void shouldRejectInvalidHostHeaderForDnsRebindingProtection() throws Exception {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            String rawHttp = "GET /api/v1/system/health HTTP/1.1\r\n"
                    + "Host: evil.example.com:" + port + "\r\n"
                    + "X-DayFlow-Token: " + TEST_TOKEN + "\r\n"
                    + "Connection: close\r\n\r\n";
            OutputStream out = socket.getOutputStream();
            out.write(rawHttp.getBytes(StandardCharsets.UTF_8));
            out.flush();

            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            String statusLine = reader.readLine();
            assertThat(statusLine).contains("403");
        }
    }

    @Test
    void shouldRejectDisallowedWebsiteOrigin() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/system/health"))
                .header("Origin", "https://malicious.example.com")
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .GET()
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());

        assertThat(resp.statusCode()).isEqualTo(403);
        assertThat(resp.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    @Test
    void shouldAllowValidTauriOriginAndHandleCorsPreflightExplicitly() throws Exception {
        // Explicit OPTIONS preflight from macOS Tauri WebView origin
        HttpRequest preflight = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/system/health"))
                .header("Origin", "tauri://localhost")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> preflightResp = http.send(preflight, HttpResponse.BodyHandlers.ofString());

        assertThat(preflightResp.statusCode()).isEqualTo(204);
        assertThat(preflightResp.headers().firstValue("Access-Control-Allow-Origin"))
                .contains("tauri://localhost");
        assertThat(preflightResp.headers().firstValue("Access-Control-Allow-Headers").orElse(""))
                .contains(LocalSecurityFilter.TOKEN_HEADER);
        assertThat(preflightResp.headers().firstValue("Access-Control-Allow-Origin").orElse(""))
                .isNotEqualTo("*");

        // Authenticated GET from Tauri origin
        HttpRequest authed = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/system/health"))
                .header("Origin", "tauri://localhost")
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .GET()
                .build();
        HttpResponse<String> authedResp = http.send(authed, HttpResponse.BodyHandlers.ofString());

        assertThat(authedResp.statusCode()).isEqualTo(200);
        assertThat(authedResp.headers().firstValue("Access-Control-Allow-Origin"))
                .contains("tauri://localhost");
        assertThat(authedResp.headers().firstValue("Set-Cookie")).isEmpty();
        assertThat(authedResp.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void shouldReadSingleTokenLineFromStdinWithoutClosingStream() {
        String token = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        ByteArrayInputStream in = new ByteArrayInputStream((token + "\n").getBytes(StandardCharsets.UTF_8));
        String read = SessionTokenHolder.readSingleLineFromStream(in);
        assertThat(read).isEqualTo(token);
    }
}
