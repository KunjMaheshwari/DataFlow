package com.dayflow.zero.profile.infrastructure;

import com.dayflow.zero.profile.domain.LocalProfile;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class LocalProfileRepository {

    private final JdbcClient jdbcClient;

    public LocalProfileRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public Optional<LocalProfile> findSingleton() {
        return jdbcClient.sql("""
                SELECT id, display_name, email, avatar_filename, avatar_mime_type,
                       preferred_language, timezone, created_at, updated_at
                FROM local_profile
                WHERE singleton_guard = 1
                """)
                .query(this::mapRow)
                .optional();
    }

    public void insert(LocalProfile profile) {
        jdbcClient.sql("""
                INSERT INTO local_profile (
                    id, singleton_guard, display_name, email, avatar_filename,
                    avatar_mime_type, preferred_language, timezone, created_at, updated_at
                ) VALUES (
                    :id, 1, :displayName, :email, :avatarFilename,
                    :avatarMimeType, :preferredLanguage, :timezone, :createdAt, :updatedAt
                )
                """)
                .param("id", profile.id())
                .param("displayName", profile.displayName())
                .param("email", profile.email())
                .param("avatarFilename", profile.avatarFilename())
                .param("avatarMimeType", profile.avatarMimeType())
                .param("preferredLanguage", profile.preferredLanguage())
                .param("timezone", profile.timezone())
                .param("createdAt", profile.createdAt().toString())
                .param("updatedAt", profile.updatedAt().toString())
                .update();
    }

    public void update(LocalProfile profile) {
        jdbcClient.sql("""
                UPDATE local_profile
                SET display_name = :displayName,
                    email = :email,
                    avatar_filename = :avatarFilename,
                    avatar_mime_type = :avatarMimeType,
                    preferred_language = :preferredLanguage,
                    timezone = :timezone,
                    updated_at = :updatedAt
                WHERE id = :id
                """)
                .param("id", profile.id())
                .param("displayName", profile.displayName())
                .param("email", profile.email())
                .param("avatarFilename", profile.avatarFilename())
                .param("avatarMimeType", profile.avatarMimeType())
                .param("preferredLanguage", profile.preferredLanguage())
                .param("timezone", profile.timezone())
                .param("updatedAt", profile.updatedAt().toString())
                .update();
    }

    private LocalProfile mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new LocalProfile(
                rs.getString("id"),
                rs.getString("display_name"),
                rs.getString("email"),
                rs.getString("avatar_filename"),
                rs.getString("avatar_mime_type"),
                rs.getString("preferred_language"),
                rs.getString("timezone"),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at"))
        );
    }
}
