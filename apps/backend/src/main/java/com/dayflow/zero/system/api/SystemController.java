package com.dayflow.zero.system.api;

import com.dayflow.zero.system.application.ShutdownService;
import com.dayflow.zero.system.application.SystemService;
import jakarta.validation.constraints.NotEmpty;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
@Validated
public class SystemController {

    public record HealthResponse(
            String status,
            String version,
            String dbSchemaVersion,
            long uptimeMs
    ) {}

    public record DiagnosticsResponse(
            String dataDir,
            String dbPath,
            long dbSizeBytes,
            long vaultSizeBytes,
            long backupSizeBytes,
            boolean tesseractAvailable,
            String tesseractVersion,
            boolean ollamaEnabled,
            boolean ollamaReachable
    ) {}

    public record SettingsResponse(Map<String, Object> settings) {}

    private final SystemService systemService;
    private final ShutdownService shutdownService;

    public SystemController(SystemService systemService, ShutdownService shutdownService) {
        this.systemService = systemService;
        this.shutdownService = shutdownService;
    }

    @GetMapping("/health")
    public HealthResponse health() {
        SystemService.HealthStatus s = systemService.getHealth();
        return new HealthResponse(s.status(), s.version(), s.dbSchemaVersion(), s.uptimeMs());
    }

    @GetMapping("/diagnostics")
    public DiagnosticsResponse diagnostics() {
        SystemService.DiagnosticsReport d = systemService.getDiagnostics();
        return new DiagnosticsResponse(
                d.dataDir(),
                d.dbPath(),
                d.dbSizeBytes(),
                d.vaultSizeBytes(),
                d.backupSizeBytes(),
                d.tesseractAvailable(),
                d.tesseractVersion(),
                d.ollamaEnabled(),
                d.ollamaReachable()
        );
    }

    @GetMapping("/settings")
    public SettingsResponse getSettings() {
        return new SettingsResponse(systemService.getSettings());
    }

    @PatchMapping("/settings")
    public SettingsResponse patchSettings(
            @RequestBody @NotEmpty(message = "At least one setting must be provided") Map<String, Object> body) {
        return new SettingsResponse(systemService.patchSettings(body));
    }

    @PostMapping("/shutdown")
    public ResponseEntity<Map<String, String>> shutdown() {
        shutdownService.initiateGracefulShutdown("api-request", true);
        return ResponseEntity.accepted().body(Map.of("status", "SHUTTING_DOWN"));
    }
}
