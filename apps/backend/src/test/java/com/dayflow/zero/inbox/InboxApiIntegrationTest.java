package com.dayflow.zero.inbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.dayflow.zero.inbox.infrastructure.InboxRepository;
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
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class InboxApiIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-inbox-api-test-");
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

    @Autowired
    private InboxRepository inboxRepository;

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void shouldCaptureTextEditReviewArchiveAndDelete() throws Exception {
        // 1. Capture text note
        HttpResponse<String> createResp = sendJson("POST", "/api/v1/inbox/text",
                "{\"title\":\"Electricity Renewal\",\"content\":\"Account #4421 due on 15th\"}");
        assertThat(createResp.statusCode()).isEqualTo(201);
        JsonNode created = mapper.readTree(createResp.body());
        String id = created.get("id").asText();
        assertThat(created.get("processingStatus").asText()).isEqualTo("READY_FOR_REVIEW");
        assertThat(created.get("extractionMethod").asText()).isEqualTo("DIRECT_TEXT");
        assertThat(created.has("storageReference")).isFalse();

        // 2. Edit title and extracted text
        HttpResponse<String> editResp = sendJson("PATCH", "/api/v1/inbox/" + id,
                "{\"title\":\"Electricity Renewal Updated\",\"extractedText\":\"Updated note body\"}");
        assertThat(editResp.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(editResp.body()).get("title").asText()).isEqualTo("Electricity Renewal Updated");

        // 3. Mark reviewed
        HttpResponse<String> reviewResp = sendJson("POST", "/api/v1/inbox/" + id + "/review", null);
        assertThat(reviewResp.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(reviewResp.body()).get("reviewedAt").isNull()).isFalse();

        // 4. Archive
        HttpResponse<String> archiveResp = sendJson("POST", "/api/v1/inbox/" + id + "/archive", null);
        assertThat(archiveResp.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(archiveResp.body()).get("processingStatus").asText()).isEqualTo("ARCHIVED");

        // 5. Delete
        HttpResponse<String> deleteResp = sendJson("DELETE", "/api/v1/inbox/" + id, null);
        assertThat(deleteResp.statusCode()).isEqualTo(204);
    }

    @Test
    void shouldUploadPdfExtractTextDetectDuplicateAndServeContent() throws Exception {
        byte[] pdfBytes = InboxExtractionUnitTest.createSamplePdfBytes(
                "Insurance Policy 99812 Annual Renewal Notice 2026");

        // 1. Upload PDF
        HttpResponse<String> uploadResp = uploadMultipart("policy_2026.pdf", "application/pdf", pdfBytes);
        assertThat(uploadResp.statusCode()).isEqualTo(201);
        JsonNode uploaded = mapper.readTree(uploadResp.body());
        assertThat(uploaded.get("duplicate").asBoolean()).isFalse();
        String id = uploaded.get("item").get("id").asText();

        // 2. Wait for background PDFBox extraction to complete
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            HttpResponse<String> getResp = sendJson("GET", "/api/v1/inbox/" + id, null);
            JsonNode item = mapper.readTree(getResp.body());
            assertThat(item.get("processingStatus").asText()).isEqualTo("READY_FOR_REVIEW");
            assertThat(item.get("extractionMethod").asText()).isEqualTo("PDFBOX_TEXT");
            assertThat(item.get("pageCount").asInt()).isEqualTo(1);
            assertThat(item.get("extractedText").asText()).contains("Insurance Policy 99812");
        });

        // 3. Duplicate upload returns 200 OK with duplicate=true and existing item
        HttpResponse<String> dupResp = uploadMultipart("policy_copy.pdf", "application/pdf", pdfBytes);
        assertThat(dupResp.statusCode()).isEqualTo(200);
        JsonNode dup = mapper.readTree(dupResp.body());
        assertThat(dup.get("duplicate").asBoolean()).isTrue();
        assertThat(dup.get("item").get("id").asText()).isEqualTo(id);

        // 4. Stream original binary content
        HttpResponse<byte[]> contentResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/inbox/" + id + "/content"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(contentResp.statusCode()).isEqualTo(200);
        assertThat(contentResp.headers().firstValue("Content-Type").orElse("")).contains("application/pdf");
        assertThat(contentResp.body()).isEqualTo(pdfBytes);

        // 5. Overview, search, and diagnostics
        HttpResponse<String> overviewResp = sendJson("GET", "/api/v1/inbox/overview", null);
        assertThat(overviewResp.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(overviewResp.body()).get("total").asLong()).isGreaterThanOrEqualTo(1);

        HttpResponse<String> listResp = sendJson("GET", "/api/v1/inbox?q=policy&captureType=PDF", null);
        assertThat(listResp.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(listResp.body()).get("items").size()).isGreaterThanOrEqualTo(1);

        HttpResponse<String> diagResp = sendJson("GET", "/api/v1/inbox/diagnostics", null);
        assertThat(diagResp.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(diagResp.body()).get("maxPdfPages").asInt()).isEqualTo(100);

        // 6. Reject spoofed invalid file signature
        HttpResponse<String> badFile = uploadMultipart("fake.pdf", "application/pdf", "not-a-pdf".getBytes(StandardCharsets.UTF_8));
        assertThat(badFile.statusCode()).isEqualTo(400);

        // 7. Verify interrupted processing recovery query
        inboxRepository.markProcessingStarted(id, Instant.now());
        assertThat(inboxRepository.recoverInterruptedItems(Instant.now())).contains(id);

        // Cleanup
        sendJson("DELETE", "/api/v1/inbox/" + id, null);
    }

    private HttpResponse<String> sendJson(String method, String path, String body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Accept", "application/json");
        if (body != null) {
            b.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> uploadMultipart(String filename, String contentType, byte[] data) throws Exception {
        String boundary = "----DayFlowInboxBoundary";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(data);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        return http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/inbox/files"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
