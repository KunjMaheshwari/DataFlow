package com.dayflow.zero.system.infrastructure;

import com.dayflow.zero.system.domain.SettingKey;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SystemSettingsRepository {

    private final JdbcClient jdbcClient;

    public SystemSettingsRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public Map<String, String> findAllRaw() {
        Map<String, String> result = new LinkedHashMap<>();
        jdbcClient.sql("SELECT key, value_json FROM app_settings ORDER BY key ASC")
                .query(rs -> {
                    result.put(rs.getString("key"), rs.getString("value_json"));
                });
        return result;
    }

    public void upsert(SettingKey key, String valueJson, Instant updatedAt) {
        jdbcClient.sql("""
                INSERT INTO app_settings (key, value_json, updated_at)
                VALUES (:key, :valueJson, :updatedAt)
                ON CONFLICT(key) DO UPDATE SET
                    value_json = excluded.value_json,
                    updated_at = excluded.updated_at
                """)
                .param("key", key.value())
                .param("valueJson", valueJson)
                .param("updatedAt", updatedAt.toString())
                .update();
    }

    public void deleteByKey(SettingKey key) {
        jdbcClient.sql("DELETE FROM app_settings WHERE key = :key")
                .param("key", key.value())
                .update();
    }

    public void deleteByPrefix(String prefix) {
        jdbcClient.sql("DELETE FROM app_settings WHERE key LIKE :prefix")
                .param("prefix", prefix + "%")
                .update();
    }

    public String findCurrentSchemaVersion() {
        return jdbcClient.sql("""
                SELECT version FROM flyway_schema_history
                WHERE success = 1 AND version IS NOT NULL
                ORDER BY installed_rank DESC
                LIMIT 1
                """)
                .query(String.class)
                .optional()
                .orElse("0");
    }

    public void checkpointWal() {
        jdbcClient.sql("PRAGMA wal_checkpoint(TRUNCATE)").query(rs -> {});
    }
}
