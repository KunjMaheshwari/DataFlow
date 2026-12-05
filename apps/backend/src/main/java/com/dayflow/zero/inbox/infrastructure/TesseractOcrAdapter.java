package com.dayflow.zero.inbox.infrastructure;

import com.dayflow.zero.inbox.domain.ExtractionMethod;
import com.dayflow.zero.inbox.domain.ExtractionResult;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Optional local Tesseract OCR CLI adapter.
 * Invokes tesseract via ProcessBuilder with explicit argument arrays (zero shell interpolation),
 * validated language codes, per-page timeouts, and bounded output.
 * Degrades gracefully to NEEDS_OCR when Tesseract is not installed or disabled.
 */
@Component
public class TesseractOcrAdapter {

    private static final int MAX_OUTPUT_BYTES = 10 * 1024 * 1024;

    public record OcrDiagnostics(
            boolean enabled,
            boolean available,
            String version,
            String configuredLanguage,
            List<String> installedLanguages
    ) {}

    private final boolean enabled;
    private final String tesseractPath;
    private final String language;
    private final int timeoutSeconds;

    public TesseractOcrAdapter(
            @Value("${dayflow.ocr.enabled:true}") boolean enabled,
            @Value("${dayflow.ocr.tesseract-path:tesseract}") String tesseractPath,
            @Value("${dayflow.ocr.language:eng}") String language,
            @Value("${dayflow.ocr.timeout-seconds:30}") int timeoutSeconds) {
        this.enabled = enabled;
        this.tesseractPath = tesseractPath;
        this.language = validateLanguageCode(language);
        this.timeoutSeconds = Math.max(5, Math.min(timeoutSeconds, 120));
    }

    public OcrDiagnostics inspectDiagnostics() {
        if (!enabled) {
            return new OcrDiagnostics(false, false, null, language, List.of());
        }
        String version = detectVersion();
        if (version == null) {
            return new OcrDiagnostics(true, false, null, language, List.of());
        }
        return new OcrDiagnostics(true, true, version, language, detectLanguages());
    }

    public boolean isAvailable() {
        return enabled && detectVersion() != null;
    }

    public ExtractionResult extractImage(Path imagePath) {
        if (!enabled) {
            return ExtractionResult.needsOcr(null, "Local OCR is disabled in configuration.");
        }
        if (!isAvailable()) {
            return ExtractionResult.needsOcr(
                    null,
                    "Tesseract OCR is not installed on this machine. Install Tesseract (e.g., 'brew install tesseract') and retry.");
        }

        try {
            Process process = new ProcessBuilder(
                    tesseractPath,
                    imagePath.toAbsolutePath().toString(),
                    "stdout",
                    "-l",
                    language)
                    .redirectErrorStream(false)
                    .start();

            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

            Thread outReader = readBounded(process.getInputStream(), outBuf, MAX_OUTPUT_BYTES);
            Thread errReader = readBounded(process.getErrorStream(), errBuf, 64 * 1024);

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return ExtractionResult.failed(null, "OCR_TIMEOUT", "Local OCR timed out after " + timeoutSeconds + "s.");
            }
            outReader.join(1000);
            errReader.join(1000);

            if (process.exitValue() != 0) {
                String errMsg = errBuf.toString(StandardCharsets.UTF_8).trim();
                return ExtractionResult.failed(
                        null,
                        "OCR_FAILED",
                        errMsg.isEmpty() ? "Tesseract OCR failed with exit code " + process.exitValue() : truncate(errMsg, 300));
            }

            String text = outBuf.toString(StandardCharsets.UTF_8).trim();
            return ExtractionResult.ready(text, null, ExtractionMethod.TESSERACT_OCR);
        } catch (Exception e) {
            return ExtractionResult.failed(null, "OCR_ERROR", "Local OCR execution failed: " + e.getMessage());
        }
    }

    private String detectVersion() {
        try {
            Process p = new ProcessBuilder(tesseractPath, "--version")
                    .redirectErrorStream(true)
                    .start();
            if (!p.waitFor(2, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return null;
            }
            if (p.exitValue() != 0) {
                return null;
            }
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String first = r.readLine();
                return first != null ? first.trim() : "unknown";
            }
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> detectLanguages() {
        List<String> langs = new ArrayList<>();
        try {
            Process p = new ProcessBuilder(tesseractPath, "--list-langs")
                    .redirectErrorStream(true)
                    .start();
            if (!p.waitFor(2, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return langs;
            }
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    String trimmed = line.trim();
                    if (!trimmed.isEmpty() && !trimmed.toLowerCase().startsWith("list of available")) {
                        langs.add(trimmed);
                    }
                }
            }
        } catch (Exception ignored) {
            // Return empty
        }
        return langs;
    }

    private static Thread readBounded(InputStream in, ByteArrayOutputStream out, int maxBytes) {
        Thread t = new Thread(() -> {
            byte[] buf = new byte[4096];
            int total = 0;
            try {
                int n;
                while ((n = in.read(buf)) != -1) {
                    int toWrite = Math.min(n, Math.max(0, maxBytes - total));
                    if (toWrite > 0) {
                        out.write(buf, 0, toWrite);
                        total += toWrite;
                    }
                }
            } catch (Exception ignored) {
                // Stream closed
            }
        });
        t.setDaemon(true);
        t.start();
        return t;
    }

    private static String validateLanguageCode(String raw) {
        if (raw == null || raw.isBlank() || !raw.matches("^[a-zA-Z0-9_+]{2,24}$")) {
            return "eng";
        }
        return raw.trim();
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
