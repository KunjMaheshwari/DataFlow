package com.dayflow.zero.backup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayflow.zero.backup.application.BackupService;
import com.dayflow.zero.backup.infrastructure.BackupArchiveAdapter;
import com.dayflow.zero.backup.infrastructure.BackupRepository;
import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.search.application.GlobalSearchService;
import com.dayflow.zero.security.LocalSecurityFilter;
import com.dayflow.zero.system.application.SettingsService;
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
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Clock;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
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

    @Autowired
    private BackupRepository backupRepository;

    @Autowired
    private BackupArchiveAdapter backupArchiveAdapter;

    @Autowired
    private SettingsService settingsService;

    @Autowired
    private Clock clock;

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

    @Test
    void shouldRejectCorruptedArchivesInvalidChecksumsMissingFilesUnsupportedSchemaAndRollbackFailedRestore() throws Exception {
        // 1. Corrupted non-ZIP archive
        Path badZip = TEMP_DATA_DIR.resolve("corrupted-not-zip.zip");
        Files.writeString(badZip, "not-a-valid-zip-file", StandardCharsets.UTF_8);
        var badZipRes = backupService.validateArchiveFile("bad-zip", badZip, null);
        assertThat(badZipRes.valid()).isFalse();
        assertThat(badZipRes.errors()).isNotEmpty();

        // 2. Archive missing manifest.json
        Path noManifestZip = TEMP_DATA_DIR.resolve("missing-manifest.zip");
        try (OutputStream fos = Files.newOutputStream(noManifestZip);
             ZipOutputStream zos = new ZipOutputStream(fos)) {
            zos.putNextEntry(new ZipEntry("db/dayflow.db"));
            zos.write("dummy".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        var noManifestRes = backupService.validateArchiveFile("no-manifest", noManifestZip, null);
        assertThat(noManifestRes.valid()).isFalse();
        assertThat(String.join(" ", noManifestRes.errors())).containsIgnoringCase("manifest");

        // 3. Archive missing db/dayflow.db
        Path noDbZip = TEMP_DATA_DIR.resolve("missing-db.zip");
        try (OutputStream fos = Files.newOutputStream(noDbZip);
             ZipOutputStream zos = new ZipOutputStream(fos)) {
            zos.putNextEntry(new ZipEntry("manifest.json"));
            zos.write("""
                    {"formatVersion":1,"backupId":"no-db","appVersion":"1.0.0","dbSchemaVersion":"9",
                     "triggerType":"MANUAL","createdAt":"2026-12-06T00:00:00Z","dbSizeBytes":10,
                     "vaultFileCount":0,"totalVaultBytes":0,
                     "files":[{"relativePath":"db/dayflow.db","byteSize":10,"sha256":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}]}
                    """.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        var noDbRes = backupService.validateArchiveFile("no-db", noDbZip, null);
        assertThat(noDbRes.valid()).isFalse();
        assertThat(String.join(" ", noDbRes.errors())).containsIgnoringCase("db/dayflow.db");

        // 4. Invalid per-file manifest checksum
        Path badFileChecksumZip = TEMP_DATA_DIR.resolve("bad-file-checksum.zip");
        try (OutputStream fos = Files.newOutputStream(badFileChecksumZip);
             ZipOutputStream zos = new ZipOutputStream(fos)) {
            zos.putNextEntry(new ZipEntry("manifest.json"));
            zos.write("""
                    {"formatVersion":1,"backupId":"bad-cs","appVersion":"1.0.0","dbSchemaVersion":"9",
                     "triggerType":"MANUAL","createdAt":"2026-12-06T00:00:00Z","dbSizeBytes":5,
                     "vaultFileCount":0,"totalVaultBytes":0,
                     "files":[{"relativePath":"db/dayflow.db","byteSize":5,"sha256":"0000000000000000000000000000000000000000000000000000000000000000"}]}
                    """.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("db/dayflow.db"));
            zos.write("12345".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        var badCsRes = backupService.validateArchiveFile("bad-cs", badFileChecksumZip, null);
        assertThat(badCsRes.valid()).isFalse();
        assertThat(String.join(" ", badCsRes.errors())).containsIgnoringCase("checksum");

        // 5. Unsupported future schema version (v999) inside a valid SQLite DB + valid manifest checksum
        Path futureDb = TEMP_DATA_DIR.resolve("future-schema.db");
        Files.deleteIfExists(futureDb);
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + futureDb.toAbsolutePath());
             Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TABLE flyway_schema_history (
                      installed_rank INT PRIMARY KEY,
                      version VARCHAR(50),
                      description VARCHAR(200),
                      type VARCHAR(20),
                      script VARCHAR(1000),
                      checksum INT,
                      installed_by VARCHAR(100),
                      installed_on TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                      execution_time INT,
                      success BOOLEAN
                    )
                    """);
            st.execute("""
                    INSERT INTO flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, execution_time, success)
                    VALUES (1, '999', 'future_migration', 'SQL', 'V999__future.sql', 0, 'test', 1, 1)
                    """);
        }
        String futureDbSha = backupArchiveAdapter.sha256File(futureDb);
        long futureDbSize = Files.size(futureDb);
        Path futureZip = TEMP_DATA_DIR.resolve("future-schema.zip");
        try (OutputStream fos = Files.newOutputStream(futureZip);
             ZipOutputStream zos = new ZipOutputStream(fos)) {
            zos.putNextEntry(new ZipEntry("manifest.json"));
            String manifestJson = """
                    {"formatVersion":1,"backupId":"future","appVersion":"9.9.9","dbSchemaVersion":"999",
                     "triggerType":"MANUAL","createdAt":"2026-12-06T00:00:00Z","dbSizeBytes":%d,
                     "vaultFileCount":0,"totalVaultBytes":0,
                     "files":[{"relativePath":"db/dayflow.db","byteSize":%d,"sha256":"%s"}]}
                    """.formatted(futureDbSize, futureDbSize, futureDbSha);
            zos.write(manifestJson.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("db/dayflow.db"));
            zos.write(Files.readAllBytes(futureDb));
            zos.closeEntry();
        }
        var futureRes = backupService.validateArchiveFile("future", futureZip, null);
        assertThat(futureRes.valid()).isFalse();
        assertThat(String.join(" ", futureRes.errors())).contains("v999");

        // 6. Interrupted / failed restore triggers automatic atomic rollback preserving live data
        JsonNode initialBackup = postJson("/api/v1/backups", "{}", 201);
        String initialBackupId = initialBackup.get("id").asText();

        // Add live sentinel task + document AFTER the backup so we can prove rollback preserves them
        postJson("/api/v1/tasks", """
                {"title": "RollbackMustPreserveThisTask", "priority": "HIGH"}
                """, 201);
        JsonNode liveDoc = postMultipart("/api/v1/documents", "rollback-proof.txt", "text/plain",
                "Live vault content that rollback must preserve.".getBytes(StandardCharsets.UTF_8), 201);
        String liveDocId = liveDoc.get("createdDocument").get("summary").get("id").asText();

        // Construct a BackupService whose GlobalSearchService throws mid-restore (after DB + vault swap)
        GlobalSearchService failingSearch = Mockito.mock(GlobalSearchService.class);
        Mockito.when(failingSearch.reconcileAll()).thenThrow(new RuntimeException("Simulated crash during restore"));
        BackupService crashingBackupService = new BackupService(
                backupRepository,
                backupArchiveAdapter,
                settingsService,
                failingSearch,
                clock,
                TEMP_DATA_DIR.toAbsolutePath().toString(),
                "1.0.0");

        assertThatThrownBy(() -> crashingBackupService.restoreBackup(initialBackupId, true))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("Previous state was preserved");

        // Verify live task AND live vault document are 100% preserved by automatic rollback!
        JsonNode preservedSearch = getJson("/api/v1/search?q=RollbackMustPreserveThisTask&recordRecent=false");
        assertThat(preservedSearch.get("results").get("items").size()).isEqualTo(1);
        JsonNode preservedDoc = getJson("/api/v1/documents/" + liveDocId + "/preview");
        assertThat(preservedDoc.get("textContent").asText()).contains("Live vault content that rollback must preserve.");
        var liveIntegrity = backupRepository.checkLiveIntegrity();
        assertThat(liveIntegrity.integrityOk()).isTrue();
        assertThat(liveIntegrity.foreignKeysOk()).isTrue();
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
