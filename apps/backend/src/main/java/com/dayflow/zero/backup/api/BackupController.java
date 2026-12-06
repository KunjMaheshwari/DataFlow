package com.dayflow.zero.backup.api;

import com.dayflow.zero.backup.application.BackupService;
import com.dayflow.zero.backup.domain.BackupModels.BackupCancelResult;
import com.dayflow.zero.backup.domain.BackupModels.BackupDetails;
import com.dayflow.zero.backup.domain.BackupModels.BackupRecord;
import com.dayflow.zero.backup.domain.BackupModels.BackupRestoreResult;
import com.dayflow.zero.backup.domain.BackupModels.BackupValidationResult;
import com.dayflow.zero.backup.domain.BackupModels.RetentionCleanupResult;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/backups")
public class BackupController {

    public record CreateBackupBody(String destinationDir, String jobId) {}

    public record RestoreBackupBody(boolean confirmOverwrite) {}

    private final BackupService service;

    public BackupController(BackupService service) {
        this.service = service;
    }

    @GetMapping
    public List<BackupRecord> listBackups() {
        return service.listBackups();
    }

    @PostMapping
    public ResponseEntity<BackupRecord> createBackup(@RequestBody(required = false) CreateBackupBody body) {
        BackupRecord created = service.createBackup(
                "MANUAL",
                body != null ? body.destinationDir() : null,
                body != null ? body.jobId() : null);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/{id}")
    public BackupDetails getDetails(@PathVariable String id) {
        return service.getBackupDetails(id);
    }

    @PostMapping("/{id}/validate")
    public BackupValidationResult validate(@PathVariable String id) {
        return service.validateBackup(id);
    }

    @PostMapping("/{id}/restore")
    public BackupRestoreResult restore(
            @PathVariable String id,
            @RequestBody(required = false) RestoreBackupBody body) {
        return service.restoreBackup(id, body != null && body.confirmOverwrite());
    }

    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> export(@PathVariable String id) {
        BackupDetails details = service.getBackupDetails(id);
        byte[] bytes = service.exportBackupBytes(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + details.record().fileName() + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(bytes);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        service.deleteBackup(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/cancel/{jobId}")
    public BackupCancelResult cancel(@PathVariable String jobId) {
        return service.cancelBackup(jobId);
    }

    @PostMapping("/retention/cleanup")
    public RetentionCleanupResult applyRetention() {
        return service.applyRetentionPolicy();
    }
}
