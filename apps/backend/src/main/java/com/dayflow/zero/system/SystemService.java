package com.dayflow.zero.system;

import com.dayflow.zero.common.ApiException;
import com.dayflow.zero.system.repository.SystemSettingsRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SystemService {

    public record HealthResponse(
            String status,
            String version,
            String dbSchemaVersion,
            long uptimeMs
    ) {}

    public record DiagnosticsResponse(
            String dataDir,
            long dbSizeBytes,
            long vaultSizeBytes,
            boolean tesseractAvailable,
            String tesseractVersion,
            boolean ollamaEnabled,
            boolean ollamaReachable
    ) {}

    public record SettingsResponse(Map<String, Object> settings) {}

    private final SystemSettingsRepository repository;
    private final ObjectMapper objectMapper;
    private final String appVersion;
    private final Path dataDir;
    private final String tesseractPath;
    private final boolean ollamaEnabledDefault;
    private final String ollamaBaseUrl;

    public SystemService(
            SystemSettingsRepository repository,
            ObjectMapper objectMapper,
            @Value("${dayflow.version:0.1.0}") String appVersion,
            @Value("${dayflow.data-dir}") String dataDir,
            @Value("${dayflow.ocr.tesseract-path:tesseract}") String tesseractPath,
            @Value("${dayflow.ai.enabled:false}") boolean ollamaEnabledDefault,
            @Value("${dayflow.ai.ollama-base-url:http://127.0.0.1:11434}") String ollamaBaseUrl) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.appVersion = appVersion;
        this.dataDir = Path.of(dataDir).toAbsolutePath().normalize();
        this.tesseractPath = tesseractPath;
        this.ollamaEnabledDefault = ollamaEnabledDefault;
        this.ollamaBaseUrl = ollamaBaseUrl;
    }

    public HealthResponse getHealth() {
        String schemaVersion = repository.findCurrentSchemaVersion();
        long uptimeMs = ManagementFactory.getRuntimeMXBean().getUptime();
        return new HealthResponse("UP", appVersion, schemaVersion, uptimeMs);
    }

    public DiagnosticsResponse getDiagnostics() {
        Path dbFile = dataDir.resolve("db").resolve("dayflow.db");
        Path vaultDir = dataDir.resolve("vault");

        long dbSize = safeFileSize(dbFile);
        long vaultSize = safeDirectorySize(vaultDir);
        TesseractInfo tesseract = detectTesseract();

        boolean aiEnabled = resolveAiEnabled();
        boolean ollamaReachable = aiEnabled && checkOllamaReachable();

        return new DiagnosticsResponse(
                dataDir.toString(),
                dbSize,
                vaultSize,
                tesseract.available(),
                tesseract.version(),
                aiEnabled,
                ollamaReachable
        );
    }

    public SettingsResponse getSettings() {
        Map<String, String> raw = repository.findAllRaw();
        Map<String, Object> parsed = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            parsed.put(entry.getKey(), parseJsonValue(entry.getValue()));
        }
        return new SettingsResponse(parsed);
    }

    @Transactional
    public SettingsResponse patchSettings(Map<String, Object> updates) {
        if (updates == null || updates.isEmpty()) {
            throw new ApiException(
                    "VALIDATION_ERROR",
                    "Empty settings patch",
                    HttpStatus.BAD_REQUEST,
                    "At least one setting key must be provided.");
        }
        Instant now = Instant.now();
        for (Map.Entry<String, Object> entry : updates.entrySet()) {
            String key = entry.getKey();
            if (key == null || key.isBlank() || key.length() > 128 || !key.matches("^[a-zA-Z0-9._-]+$")) {
                throw new ApiException(
                        "VALIDATION_ERROR",
                        "Invalid setting key",
                        HttpStatus.BAD_REQUEST,
                        "Setting keys must be 1-128 alphanumeric, dot, dash, or underscore characters.");
            }
            try {
                String json = objectMapper.writeValueAsString(entry.getValue());
                repository.upsert(key, json, now);
            } catch (JsonProcessingException e) {
                throw new ApiException(
                        "VALIDATION_ERROR",
                        "Invalid setting value",
                        HttpStatus.BAD_REQUEST,
                        "Setting value for '" + key + "' could not be serialized to JSON.");
            }
        }
        return getSettings();
    }

    private Object parseJsonValue(String json) {
        try {
            return objectMapper.readValue(json, Object.class);
        } catch (JsonProcessingException e) {
            return json;
        }
    }

    private boolean resolveAiEnabled() {
        String raw = repository.findAllRaw().get("ai.enabled");
        if (raw == null) {
            return ollamaEnabledDefault;
        }
        try {
            JsonNode node = objectMapper.readTree(raw);
            return node.isBoolean() ? node.asBoolean() : ollamaEnabledDefault;
        } catch (JsonProcessingException e) {
            return ollamaEnabledDefault;
        }
    }

    private record TesseractInfo(boolean available, String version) {}

    private TesseractInfo detectTesseract() {
        try {
            Process process = new ProcessBuilder(tesseractPath, "--version")
                    .redirectErrorStream(true)
                    .start();
            boolean finished = process.waitFor(2, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return new TesseractInfo(false, null);
            }
            if (process.exitValue() != 0) {
                return new TesseractInfo(false, null);
            }
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String firstLine = reader.readLine();
                return new TesseractInfo(true, firstLine != null ? firstLine.trim() : "unknown");
            }
        } catch (Exception e) {
            return new TesseractInfo(false, null);
        }
    }

    private boolean checkOllamaReachable() {
        try {
            URI uri = URI.create(ollamaBaseUrl);
            String host = uri.getHost();
            if (host == null || (!host.equals("127.0.0.1") && !host.equals("localhost") && !host.equals("::1"))) {
                return false;
            }
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(1))
                    .build();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(ollamaBaseUrl.replaceAll("/+$", "") + "/api/tags"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<Void> resp = client.send(request, HttpResponse.BodyHandlers.discarding());
            return resp.statusCode() >= 200 && resp.statusCode() < 300;
        } catch (Exception e) {
            return false;
        }
    }

    private long safeFileSize(Path path) {
        try {
            return Files.isRegularFile(path) ? Files.size(path) : 0L;
        } catch (IOException e) {
            return 0L;
        }
    }

    private long safeDirectorySize(Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0L;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).mapToLong(this::safeFileSize).sum();
        } catch (IOException e) {
            return 0L;
        }
    }
}
