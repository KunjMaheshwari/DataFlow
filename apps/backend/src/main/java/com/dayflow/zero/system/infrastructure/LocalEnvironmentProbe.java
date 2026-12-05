package com.dayflow.zero.system.infrastructure;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Local filesystem, optional Tesseract CLI, and optional loopback Ollama probe.
 * Always executed outside database transactions.
 */
@Component
public class LocalEnvironmentProbe {

    public record TesseractStatus(boolean available, String version) {}

    private final Path dataDir;
    private final String tesseractPath;
    private final String ollamaBaseUrl;

    public LocalEnvironmentProbe(
            @Value("${dayflow.data-dir}") String dataDir,
            @Value("${dayflow.ocr.tesseract-path:tesseract}") String tesseractPath,
            @Value("${dayflow.ai.ollama-base-url:http://127.0.0.1:11434}") String ollamaBaseUrl) {
        this.dataDir = Path.of(dataDir).toAbsolutePath().normalize();
        this.tesseractPath = tesseractPath;
        this.ollamaBaseUrl = ollamaBaseUrl;
    }

    public Path getDataDir() {
        return dataDir;
    }

    public Path getDatabasePath() {
        return dataDir.resolve("db").resolve("dayflow.db");
    }

    public long getDatabaseSizeBytes() {
        return safeFileSize(getDatabasePath());
    }

    public long getVaultSizeBytes() {
        return safeDirectorySize(dataDir.resolve("vault"));
    }

    public long getBackupSizeBytes() {
        return safeDirectorySize(dataDir.resolve("backups"));
    }

    public TesseractStatus detectTesseract() {
        try {
            Process process = new ProcessBuilder(tesseractPath, "--version")
                    .redirectErrorStream(true)
                    .start();
            boolean finished = process.waitFor(2, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return new TesseractStatus(false, null);
            }
            if (process.exitValue() != 0) {
                return new TesseractStatus(false, null);
            }
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String firstLine = reader.readLine();
                return new TesseractStatus(true, firstLine != null ? firstLine.trim() : "unknown");
            }
        } catch (Exception e) {
            return new TesseractStatus(false, null);
        }
    }

    public boolean isOllamaReachable() {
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
