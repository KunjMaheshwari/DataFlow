package com.dayflow.zero.documents;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayflow.zero.security.LocalSecurityFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class DocumentIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-doc-test-");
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
    void shouldSupportFullDocumentLifecycleFoldersVersionsReferencesSearchAndStorage() throws Exception {
        // 1. Create folder hierarchy and verify cycle & non-empty deletion guards
        JsonNode rootFolder = postJson("/api/v1/documents/folders", """
                {"name": "Taxes 2026"}
                """, 201);
        String folderId = rootFolder.get("id").asText();

        JsonNode subFolder = postJson("/api/v1/documents/folders", """
                {"name": "Receipts", "parentFolderId": "%s"}
                """.formatted(folderId), 201);
        String subFolderId = subFolder.get("id").asText();

        // Moving parent into descendant must fail with 400
        postJson("/api/v1/documents/folders/" + folderId + "/move", """
                {"parentFolderId": "%s"}
                """.formatted(subFolderId), 400);

        // 2. Import TXT document
        byte[] v1Bytes = "Electricity bill receipt for December 2026 BESCOM".getBytes(StandardCharsets.UTF_8);
        JsonNode importOutcome = postMultipart(
                "/api/v1/documents?folderId=" + folderId + "&categoryId=cat-financial",
                "electricity-dec.txt",
                "text/plain",
                v1Bytes,
                201);
        assertThat(importOutcome.get("duplicateDetected").asBoolean()).isFalse();
        String docId = importOutcome.get("createdDocument").get("summary").get("id").asText();
        String v1Id = importOutcome.get("createdDocument").get("summary").get("currentVersionId").asText();

        // Deleting non-empty folder must fail with 409
        delete("/api/v1/documents/folders/" + folderId, 409);

        // 3. Duplicate detection on identical SHA-256
        JsonNode dupOutcome = postMultipart(
                "/api/v1/documents",
                "electricity-copy.txt",
                "text/plain",
                v1Bytes,
                200);
        assertThat(dupOutcome.get("duplicateDetected").asBoolean()).isTrue();
        assertThat(dupOutcome.get("existingDocument").get("id").asText()).isEqualTo(docId);

        // 4. Content retrieval with nosniff header
        HttpRequest contentReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/documents/" + docId + "/content"))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .GET()
                .build();
        HttpResponse<byte[]> contentResp = http.send(contentReq, HttpResponse.BodyHandlers.ofByteArray());
        assertThat(contentResp.statusCode()).isEqualTo(200);
        assertThat(contentResp.headers().firstValue("X-Content-Type-Options")).contains("nosniff");
        assertThat(new String(contentResp.body(), StandardCharsets.UTF_8)).contains("BESCOM");

        // 5. Update metadata & tags, star, and FTS5 search
        JsonNode updated = patchJson("/api/v1/documents/" + docId, """
                {
                  "displayName": "BESCOM Dec 2026 Receipt",
                  "description": "Paid electricity invoice",
                  "tags": ["utilities", "bescom", "UTILITIES"]
                }
                """);
        assertThat(updated.get("summary").get("tags").size()).isEqualTo(2);

        postJson("/api/v1/documents/" + docId + "/star", "{}", 200);
        JsonNode searchRes = getJson("/api/v1/documents/search?q=BESCOM");
        assertThat(searchRes.get("page").get("totalElements").asLong()).isGreaterThanOrEqualTo(1);

        // 6. Upload v2 and restore v1 without overwriting v2
        byte[] v2Bytes = "Updated BESCOM receipt v2".getBytes(StandardCharsets.UTF_8);
        JsonNode afterV2 = postMultipart(
                "/api/v1/documents/" + docId + "/versions?changeNote=Revised",
                "electricity-v2.txt",
                "text/plain",
                v2Bytes,
                201);
        assertThat(afterV2.get("summary").get("currentVersionNumber").asInt()).isEqualTo(2);
        assertThat(afterV2.get("versions").size()).isEqualTo(2);

        JsonNode afterRestore = postJson("/api/v1/documents/" + docId + "/versions/" + v1Id + "/restore", "{}", 200);
        assertThat(afterRestore.get("summary").get("currentVersionId").asText()).isEqualTo(v1Id);

        // 7. Create a Task and link it as a document reference
        JsonNode task = postJson("/api/v1/tasks", """
                {"title": "File December Utility Receipt", "priority": "MEDIUM"}
                """, 201);
        String taskId = task.get("task").get("id").asText();

        JsonNode ref = postJson("/api/v1/documents/" + docId + "/references", """
                {"targetType": "TASK", "targetId": "%s"}
                """.formatted(taskId), 201);
        assertThat(ref.get("targetLabel").asText()).isEqualTo("File December Utility Receipt");

        // 8. Archive excludes from FTS search; restore brings it back
        postJson("/api/v1/documents/" + docId + "/archive", "{}", 200);
        JsonNode archivedSearch = getJson("/api/v1/documents/search?q=BESCOM");
        assertThat(archivedSearch.get("page").get("totalElements").asLong()).isEqualTo(0);

        postJson("/api/v1/documents/" + docId + "/restore", "{}", 200);
        JsonNode restoredSearch = getJson("/api/v1/documents/search?q=BESCOM");
        assertThat(restoredSearch.get("page").get("totalElements").asLong()).isEqualTo(1);

        // 9. Storage Overview
        JsonNode storage = getJson("/api/v1/documents/storage");
        assertThat(storage.get("totalDocuments").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(storage.get("totalVersions").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(storage.get("starredDocuments").asLong()).isGreaterThanOrEqualTo(1);
    }

    private JsonNode getJson(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .GET()
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("GET %s -> %s", path, resp.body()).isEqualTo(200);
        return mapper.readTree(resp.body());
    }

    private JsonNode postJson(String path, String body, int expectedStatus) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("POST %s -> %s", path, resp.body()).isEqualTo(expectedStatus);
        return mapper.readTree(resp.body());
    }

    private JsonNode patchJson(String path, String body) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("PATCH %s -> %s", path, resp.body()).isEqualTo(200);
        return mapper.readTree(resp.body());
    }

    private void delete(String path, int expectedStatus) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .DELETE()
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).isEqualTo(expectedStatus);
    }

    private JsonNode postMultipart(
            String path, String filename, String contentType, byte[] bytes, int expectedStatus) throws Exception {
        String boundary = "----DayFlowBoundary" + UUID.randomUUID();
        byte[] header = ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + filename + "\"\r\nContent-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] footer = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[header.length + bytes.length + footer.length];
        System.arraycopy(header, 0, payload, 0, header.length);
        System.arraycopy(bytes, 0, payload, header.length, bytes.length);
        System.arraycopy(footer, 0, payload, header.length + bytes.length, footer.length);

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(payload))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("MULTIPART %s -> %s", path, resp.body()).isEqualTo(expectedStatus);
        return mapper.readTree(resp.body());
    }
}
