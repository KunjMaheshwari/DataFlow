package com.dayflow.zero.system;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
public class SystemController {

    private final SystemService systemService;
    private final ShutdownService shutdownService;

    public SystemController(SystemService systemService, ShutdownService shutdownService) {
        this.systemService = systemService;
        this.shutdownService = shutdownService;
    }

    @GetMapping("/health")
    public SystemService.HealthResponse health() {
        return systemService.getHealth();
    }

    @GetMapping("/diagnostics")
    public SystemService.DiagnosticsResponse diagnostics() {
        return systemService.getDiagnostics();
    }

    @GetMapping("/settings")
    public SystemService.SettingsResponse getSettings() {
        return systemService.getSettings();
    }

    @PatchMapping("/settings")
    public SystemService.SettingsResponse patchSettings(@RequestBody Map<String, Object> body) {
        return systemService.patchSettings(body);
    }

    @PostMapping("/shutdown")
    public ResponseEntity<Map<String, String>> shutdown() {
        shutdownService.initiateGracefulShutdown("api-request", true);
        return ResponseEntity.accepted().body(Map.of("status", "SHUTTING_DOWN"));
    }
}
