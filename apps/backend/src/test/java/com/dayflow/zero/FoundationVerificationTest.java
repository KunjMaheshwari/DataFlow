package com.dayflow.zero;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayflow.zero.common.DataDirectoryEnvironmentPostProcessor;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Verifies data directory auto-creation + POSIX 0700 permissions, Spring Boot startup,
 * SQLite JDBC PRAGMAs, Flyway V1 migration, SQLite-aware DataIntegrityViolationException
 * translation, FTS5 search, and transaction rollback.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class FoundationVerificationTest {

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            // Deliberately do NOT pre-create db/ — DataDirectoryEnvironmentPostProcessor must create it
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-phase1-verify-").resolve("workspace");
            TEMP_DATA_DIR.getParent().toFile().deleteOnExit();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to create temp base directory", e);
        }
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("dayflow.data-dir", () -> TEMP_DATA_DIR.toAbsolutePath().toString());
    }

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void shouldCreateDataDirectoriesWithRestrictivePermissions() throws Exception {
        assertThat(Files.isDirectory(TEMP_DATA_DIR)).isTrue();
        for (String sub : DataDirectoryEnvironmentPostProcessor.REQUIRED_SUBDIRS) {
            Path dir = TEMP_DATA_DIR.resolve(sub);
            assertThat(Files.isDirectory(dir)).isTrue();
            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                String perms = PosixFilePermissions.toString(Files.getPosixFilePermissions(dir));
                assertThat(perms).isEqualTo("rwx------");
            }
        }
    }

    @Test
    void shouldApplyFlywayMigrationAndEnforceSqlitePragmas() {
        String journalMode = jdbcClient.sql("PRAGMA journal_mode").query(String.class).single();
        Integer foreignKeys = jdbcClient.sql("PRAGMA foreign_keys").query(Integer.class).single();
        Integer synchronous = jdbcClient.sql("PRAGMA synchronous").query(Integer.class).single();
        Integer busyTimeout = jdbcClient.sql("PRAGMA busy_timeout").query(Integer.class).single();
        String integrity = jdbcClient.sql("PRAGMA integrity_check").query(String.class).single();

        assertThat(journalMode).isEqualToIgnoringCase("wal");
        assertThat(foreignKeys).isEqualTo(1);
        assertThat(synchronous).isEqualTo(2);
        assertThat(busyTimeout).isEqualTo(5000);
        assertThat(integrity).isEqualTo("ok");

        Integer flywayApplied = jdbcClient
                .sql("SELECT COUNT(*) FROM flyway_schema_history WHERE version = '1' AND success = 1")
                .query(Integer.class)
                .single();
        assertThat(flywayApplied).isEqualTo(1);
    }

    @Test
    void shouldTranslateForeignKeyViolationToDataIntegrityViolationException() {
        assertThatThrownBy(() -> jdbcClient
                        .sql("""
                                INSERT INTO task_checklist_items
                                (id, task_id, title, is_completed, sort_order, created_at, updated_at)
                                VALUES ('01JTESTITEM000000000000001', 'NON_EXISTENT_TASK', 'Orphan', 0, 0,
                                        '2026-12-05T00:00:00.000Z', '2026-12-05T00:00:00.000Z')
                                """)
                        .update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("SQLITE_CONSTRAINT_FOREIGNKEY");
    }

    @Test
    void shouldSupportFts5FullTextSearch() {
        jdbcClient.sql("""
                INSERT INTO search_index (entity_type, entity_id, title, body, tags_text)
                VALUES ('NOTE', '01JTESTNOTE000000000000001', 'Local First Design',
                        'Offline SQLite FTS5 indexing works locally.', 'architecture sqlite')
                """).update();

        String matchedId = jdbcClient
                .sql("SELECT entity_id FROM search_index WHERE search_index MATCH 'offline AND sqlite'")
                .query(String.class)
                .single();

        assertThat(matchedId).isEqualTo("01JTESTNOTE000000000000001");
    }

    @Test
    void shouldRollbackFailedTransactionsAtomically() {
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            jdbcClient.sql("""
                    INSERT INTO projects (id, name, created_at, updated_at)
                    VALUES ('01JTESTPROJ000000000000001', 'Rollback Test',
                            '2026-12-05T00:00:00.000Z', '2026-12-05T00:00:00.000Z')
                    """).update();
            throw new IllegalStateException("Simulated failure");
        })).isInstanceOf(IllegalStateException.class);

        Integer count = jdbcClient
                .sql("SELECT COUNT(*) FROM projects WHERE id = '01JTESTPROJ000000000000001'")
                .query(Integer.class)
                .single();
        assertThat(count).isZero();
    }
}
