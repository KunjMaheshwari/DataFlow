package com.dayflow.zero.backup.infrastructure;

import com.dayflow.zero.backup.domain.BackupModels.BackupRecord;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * SQLite persistence & transactional snapshot operations for Backup & Recovery.
 * Uses SQLite's `VACUUM INTO` for atomic, consistent live snapshots without blocking readers.
 */
@Repository
public class BackupRepository {

    public record SqliteIntegrityOutcome(boolean integrityOk, boolean foreignKeysOk, int maxSchemaVersion, String error) {}

    private final JdbcTemplate jdbc;
    private final DataSource dataSource;

    public BackupRepository(JdbcTemplate jdbc, DataSource dataSource) {
        this.jdbc = jdbc;
        this.dataSource = dataSource;
    }

    public void insertRecord(BackupRecord r) {
        jdbc.update("""
                INSERT OR IGNORE INTO backup_history (
                    id, file_path, byte_size, sha256, trigger_type, status, error_message, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                r.id(), r.filePath(), r.byteSize(), r.sha256(), r.triggerType(),
                r.status(), r.errorMessage(), r.createdAt().toString());
    }

    public List<BackupRecord> listAll() {
        return jdbc.query(
                "SELECT * FROM backup_history ORDER BY created_at DESC",
                (rs, rowNum) -> mapRow(rs));
    }

    public Optional<BackupRecord> findById(String id) {
        List<BackupRecord> rows = jdbc.query(
                "SELECT * FROM backup_history WHERE id = ?",
                (rs, rowNum) -> mapRow(rs), id);
        return rows.stream().findFirst();
    }

    public void deleteById(String id) {
        jdbc.update("DELETE FROM backup_history WHERE id = ?", id);
    }

    public String currentSchemaVersion() {
        try {
            String ver = jdbc.queryForObject(
                    "SELECT version FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank DESC LIMIT 1",
                    String.class);
            return ver != null ? ver : "0";
        } catch (Exception e) {
            return "0";
        }
    }

    /**
     * Creates a transactionally consistent, self-contained SQLite snapshot using `VACUUM INTO`.
     */
    public void createConsistentSnapshot(Path targetDbFile) {
        String escaped = targetDbFile.toAbsolutePath().normalize().toString().replace("'", "''");
        jdbc.execute("PRAGMA wal_checkpoint(PASSIVE)");
        jdbc.execute("VACUUM INTO '" + escaped + "'");
    }

    public void checkpointAndEvictPool() {
        try {
            jdbc.execute("PRAGMA wal_checkpoint(TRUNCATE)");
        } catch (Exception ignored) {
            // Best effort before swap
        }
        if (dataSource instanceof HikariDataSource hikari && hikari.getHikariPoolMXBean() != null) {
            hikari.getHikariPoolMXBean().softEvictConnections();
        }
    }

    public SqliteIntegrityOutcome checkLiveIntegrity() {
        try {
            String integrity = jdbc.queryForObject("PRAGMA integrity_check", String.class);
            boolean intOk = "ok".equalsIgnoreCase(integrity != null ? integrity.trim() : "");
            List<String> fkErrors = jdbc.query("PRAGMA foreign_key_check", (rs, rowNum) -> rs.getString(1));
            boolean fkOk = fkErrors.isEmpty();
            int ver = parseIntSafe(currentSchemaVersion());
            return new SqliteIntegrityOutcome(intOk, fkOk, ver, intOk && fkOk ? null : "Live DB integrity/FK check failed.");
        } catch (Exception e) {
            return new SqliteIntegrityOutcome(false, false, 0, e.getMessage());
        }
    }

    /**
     * Verifies a standalone SQLite file (e.g., extracted from a backup archive) BEFORE touching live data.
     */
    public SqliteIntegrityOutcome checkStandaloneSqliteFile(Path dbFile) {
        String url = "jdbc:sqlite:" + dbFile.toAbsolutePath().normalize();
        try (Connection conn = DriverManager.getConnection(url);
             Statement st = conn.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
            boolean intOk = false;
            try (ResultSet rs = st.executeQuery("PRAGMA integrity_check")) {
                if (rs.next()) {
                    intOk = "ok".equalsIgnoreCase(rs.getString(1));
                }
            }
            boolean fkOk = true;
            try (ResultSet rs = st.executeQuery("PRAGMA foreign_key_check")) {
                if (rs.next()) {
                    fkOk = false;
                }
            }
            int maxVer = 0;
            try (ResultSet rs = st.executeQuery(
                    "SELECT version FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank DESC LIMIT 1")) {
                if (rs.next()) {
                    maxVer = parseIntSafe(rs.getString(1));
                }
            }
            return new SqliteIntegrityOutcome(
                    intOk, fkOk, maxVer,
                    intOk && fkOk ? null : "SQLite integrity_check or foreign_key_check failed.");
        } catch (Exception e) {
            return new SqliteIntegrityOutcome(false, false, 0, "Invalid SQLite database: " + e.getMessage());
        }
    }

    private static BackupRecord mapRow(ResultSet rs) throws java.sql.SQLException {
        String filePath = rs.getString("file_path");
        Path p = Path.of(filePath);
        String fileName = p.getFileName() != null ? p.getFileName().toString() : filePath;
        return new BackupRecord(
                rs.getString("id"),
                fileName,
                filePath,
                rs.getLong("byte_size"),
                rs.getString("sha256"),
                rs.getString("trigger_type"),
                rs.getString("status"),
                rs.getString("error_message"),
                Instant.parse(rs.getString("created_at")),
                Files.exists(p));
    }

    private static int parseIntSafe(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (Exception e) {
            return 0;
        }
    }
}
