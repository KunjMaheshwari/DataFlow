package com.dayflow.zero.system.application;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.system.domain.SettingKey;
import com.dayflow.zero.system.infrastructure.LocalEnvironmentProbe;
import com.dayflow.zero.system.infrastructure.SystemSettingsRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.management.ManagementFactory;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SystemService {

    public record HealthStatus(
            String status,
            String version,
            String dbSchemaVersion,
            long uptimeMs
    ) {}

    public record DiagnosticsReport(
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

    private final SystemSettingsRepository repository;
    private final LocalEnvironmentProbe environmentProbe;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final String appVersion;
    private final boolean ollamaEnabledDefault;

    public SystemService(
            SystemSettingsRepository repository,
            LocalEnvironmentProbe environmentProbe,
            ObjectMapper objectMapper,
            Clock clock,
            @Value("${dayflow.version:0.1.0}") String appVersion,
            @Value("${dayflow.ai.enabled:false}") boolean ollamaEnabledDefault) {
        this.repository = repository;
        this.environmentProbe = environmentProbe;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.appVersion = appVersion;
        this.ollamaEnabledDefault = ollamaEnabledDefault;
    }

    @Transactional(readOnly = true)
    public HealthStatus getHealth() {
        String schemaVersion = repository.findCurrentSchemaVersion();
        long uptimeMs = ManagementFactory.getRuntimeMXBean().getUptime();
        return new HealthStatus("UP", appVersion, schemaVersion, uptimeMs);
    }

    /**
     * Intentionally non-transactional so filesystem/subprocess/HTTP probes
     * never hold a SQLite transaction open.
     */
    public DiagnosticsReport getDiagnostics() {
        boolean aiEnabled = resolveAiEnabled();
        LocalEnvironmentProbe.TesseractStatus tesseract = environmentProbe.detectTesseract();
        boolean ollamaReachable = aiEnabled && environmentProbe.isOllamaReachable();

        return new DiagnosticsReport(
                environmentProbe.getDataDir().toString(),
                environmentProbe.getDatabasePath().toString(),
                environmentProbe.getDatabaseSizeBytes(),
                environmentProbe.getVaultSizeBytes(),
                environmentProbe.getBackupSizeBytes(),
                tesseract.available(),
                tesseract.version(),
                aiEnabled,
                ollamaReachable
        );
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getSettings() {
        Map<String, String> raw = repository.findAllRaw();
        Map<String, Object> parsed = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            parsed.put(entry.getKey(), parseJsonValue(entry.getValue()));
        }
        return parsed;
    }

    @Transactional
    public Map<String, Object> patchSettings(Map<String, Object> updates) {
        if (updates == null || updates.isEmpty()) {
            throw new DomainValidationException(
                    "Empty settings patch",
                    "At least one setting key must be provided.");
        }
        Instant now = clock.instant();
        for (Map.Entry<String, Object> entry : updates.entrySet()) {
            SettingKey validatedKey = new SettingKey(entry.getKey());
            try {
                String json = objectMapper.writeValueAsString(entry.getValue());
                repository.upsert(validatedKey, json, now);
            } catch (JsonProcessingException e) {
                throw new DomainValidationException(
                        "Invalid setting value",
                        "Setting value for '" + validatedKey.value() + "' could not be serialized to JSON.");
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
}
