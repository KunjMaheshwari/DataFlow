package com.dayflow.zero.backup;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayflow.zero.backup.application.BackupService;
import com.dayflow.zero.security.LocalSecurityFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class BackupAndRecoveryIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-backup-test-");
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
    private BackupService backupService;

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void shouldCreateValidateRestoreRejectTamperedAndZipSlipAndEnforceRetention() throws Exception {
        // 1. Seed Task + Document (with local vault file)
        JsonNode task = postJson("/api/v1/tasks", """
                {"title": "BackupSentinelTask", "description": "Must survive restore", "priority": "HIGH"}
                """, 201);
        String taskId = task.get("task").get("id").asText();

        JsonNode doc = postMultipart("/api/v1/documents", "backup-proof.txt", "text/plain",
                "Vault file content that must survive disaster recovery.".getBytes(StandardCharsets.UTF_8), 201);
        String docId = doc.get("createdDocument").get("summary").get("id").asText();

        // 2. Create manual backup & inspect manifest
        long startNs = System.nanoTime();
        JsonNode created = postJson("/api/v1/backups", "{}", 201);
        long backupMs = (System.nanoTime() - startNs) / 1_000_000L;
        String backupId = created.get("id").asText();
        String archivePath = created.get("filePath").asText();
        assertThat(created.get("status").asText()).isEqualTo("SUCCESS");
        assertThat(created.get("byteSize").asLong()).isGreaterThan(0L);
        assertThat(created.get("sha256").asText()).hasSize(64);

        JsonNode details = getJson("/api/v1/backups/" + backupId);
        assertThat(details.get("manifest").get("dbSchemaVersion").asText()).isEqualTo("9");
        assertThat(details.get("manifest").get("vaultFileCount").asInt()).isGreaterThanOrEqualTo(1);

        // 3. Validate backup integrity & FK checks
        JsonNode validation = postJson("/api/v1/backups/" + backupId + "/validate", "{}", 200);
        assertThat(validation.get("valid").asBoolean()).isTrue();
        assertThat(validation.get("archiveChecksumOk").asBoolean()).isTrue();
        assertThat(validation.get("dbIntegrityOk").asBoolean()).isTrue();
        assertThat(validation.get("foreignKeysOk").asBoolean()).isTrue();

        // 4. Export backup archive bytes (PK zip header)
        HttpRequest expReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/backups/" + backupId + "/export"))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .GET().build();
        HttpResponse<byte[]> expResp = http.send(expReq, HttpResponse.BodyHandlers.ofByteArray());
        assertThat(expResp.statusCode()).isEqualTo(200);
        assertThat(expResp.body().length).isEqualTo(created.get("byteSize").asInt());
        assertThat(expResp.body()[0]).isEqualTo((byte) 'P');
        assertThat(expResp.body()[1]).isEqualTo((byte) 'K');

        // 5. Mutate live data (delete task + delete document + add post-backup task)
        delete("/api/v1/tasks/" + taskId, 204);
        delete("/api/v1/documents/" + docId, 204);
        postJson("/api/v1/tasks", """
                {"title": "PostBackupEphemeralTask", "priority": "LOW"}
                """, 201);

        // 6. Restore requires explicit confirmOverwrite=true
        postJson("/api/v1/backups/" + backupId + "/restore", "{\"confirmOverwrite\": false}", 400);

        // 7. Execute safe restore
        long restoreStart = System.nanoTime();
        JsonNode restoreRes = postJson("/api/v1/backups/" + backupId + "/restore", "{\"confirmOverwrite\": true}", 200);
        long restoreMs = (System.nanoTime() - restoreStart) / 1_000_000L;
        assertThat(restoreRes.get("restored").asBoolean()).isTrue();
        assertThat(restoreRes.get("dbIntegrityOk").asBoolean()).isTrue();
        assertThat(restoreRes.get("foreignKeysOk").asBoolean()).isTrue();
        assertThat(restoreRes.get("preRestoreSnapshotId").asText()).isNotBlank();

        // Verify original task, document vault content, and FTS5 search are ALL restored!
        JsonNode restoredTasks = getJson("/api/v1/search?q=BackupSentinelTask&recordRecent=false");
        assertThat(restoredTasks.get("results").get("items").size()).isEqualTo(1);
        JsonNode ephemeralSearch = getJson("/api/v1/search?q=PostBackupEphemeralTask&recordRecent=false");
        assertThat(ephemeralSearch.get("results").get("items").size()).isEqualTo(0);

        JsonNode restoredDocPreview = getJson("/api/v1/documents/" + docId + "/preview");
        assertThat(restoredDocPreview.get("textContent").asText()).contains("Vault file content that must survive disaster recovery.");

        // 8. ZIP-Slip malicious archive strictly rejected
        Path evilZip = TEMP_DATA_DIR.resolve("evil-zipslip.zip");
        try (OutputStream fos = Files.newOutputStream(evilZip);
             ZipOutputStream zos = new ZipOutputStream(fos)) {
            zos.putNextEntry(new ZipEntry("manifest.json"));
            zos.write("{\"formatVersion\":1,\"backupId\":\"evil\",\"files\":[]}".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("../../escape.txt"));
            zos.write("pwn".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        var evilValidation = backupService.validateArchiveFile("evil", evilZip, null);
        assertThat(evilValidation.valid()).isFalse();
        assertThat(String.join(" ", evilValidation.errors())).contains("ZIP-Slip");

        // 9. Tampered backup archive rejected by validation & restore
        Files.writeString(Path.of(archivePath), "corrupted-bytes", StandardCharsets.UTF_8);
        JsonNode tamperedVal = postJson("/api/v1/backups/" + backupId + "/validate", "{}", 200);
        assertThat(tamperedVal.get("valid").asBoolean()).isFalse();
        assertThat(tamperedVal.get("archiveChecksumOk").asBoolean()).isFalse();
        postJson("/api/v1/backups/" + backupId + "/restore", "{\"confirmOverwrite\": true}", 400);

        // 10. Retention policy cleanup respects maxBackups
        postJson("/api/v1/backups", "{}", 201);
        postJson("/api/v1/backups", "{}", 201);
        postJson("/api/v1/backups", "{}", 201);
        patchJson("/api/v1/settings/backup", "{\"maxBackups\": 2}", 200);
        JsonNode cleanup = postJson("/api/v1/backups/retention/cleanup", "{}", 200);
        assertThat(cleanup.get("deletedCount").asInt()).isGreaterThanOrEqualTo(1);

        System.out.printf("BACKUP_BENCHMARK: createMs=%d restoreMs=%d%n", backupMs, restoreMs);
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

    private JsonNode patchJson(String path, String body, int expectedStatus) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(body)).build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("PATCH %s -> %s", path, resp.body()).isEqualTo(expectedStatus);
        return mapper.readTree(resp.body());
    }

    private void delete(String path, int expectedStatus) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .DELETE().build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).isEqualTo(expectedStatus);
    }

    private JsonNode postMultipart(
            String path, String filename, String contentType, byte[] bytes, int expectedStatus) throws Exception {
        String boundary = "----DayFlowBackupBoundary" + UUID.randomUUID();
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
                .POST(HttpRequest.BodyPublishers.ofByteArray(payload)).build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("MULTIPART %s -> %s", path, resp.body()).isEqualTo(expectedStatus);
        return mapper.readTree(resp.body());
    }
}
