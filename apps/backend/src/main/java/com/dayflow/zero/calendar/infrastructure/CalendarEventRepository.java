package com.dayflow.zero.calendar.infrastructure;

import com.dayflow.zero.calendar.domain.CalendarEvent;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CalendarEventRepository {

    private final JdbcClient jdbcClient;

    public CalendarEventRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void insert(CalendarEvent event) {
        jdbcClient.sql("""
                INSERT INTO calendar_events (
                    id, title, description, starts_at, ends_at, all_day, timezone,
                    location, category, color, created_at, updated_at
                ) VALUES (
                    :id, :title, :description, :startsAt, :endsAt, :allDay, :timezone,
                    :location, :category, :color, :createdAt, :updatedAt
                )
                """)
                .param("id", event.id())
                .param("title", event.title())
                .param("description", event.description())
                .param("startsAt", event.startsAt().toString())
                .param("endsAt", event.endsAt().toString())
                .param("allDay", event.allDay() ? 1 : 0)
                .param("timezone", event.timezone())
                .param("location", event.location())
                .param("category", event.category())
                .param("color", event.color())
                .param("createdAt", event.createdAt().toString())
                .param("updatedAt", event.updatedAt().toString())
                .update();
    }

    public Optional<CalendarEvent> findById(String id) {
        return jdbcClient.sql("SELECT * FROM calendar_events WHERE id = :id")
                .param("id", id)
                .query(this::mapRow)
                .optional();
    }

    public List<CalendarEvent> findInRange(Instant from, Instant to, int limit) {
        int boundedLimit = Math.min(Math.max(limit, 1), 500);
        return jdbcClient.sql("""
                SELECT * FROM calendar_events
                WHERE starts_at <= :to AND ends_at >= :from
                ORDER BY starts_at ASC, created_at ASC
                LIMIT :limit
                """)
                .param("from", from.toString())
                .param("to", to.toString())
                .param("limit", boundedLimit)
                .query(this::mapRow)
                .list();
    }

    public List<CalendarEvent> findAll(int limit) {
        int boundedLimit = Math.min(Math.max(limit, 1), 500);
        return jdbcClient.sql("""
                SELECT * FROM calendar_events
                ORDER BY starts_at ASC
                LIMIT :limit
                """)
                .param("limit", boundedLimit)
                .query(this::mapRow)
                .list();
    }

    public List<CalendarEvent> findAllPage(int limit, int offset) {
        int boundedLimit = Math.min(Math.max(limit, 1), 500);
        int boundedOffset = Math.max(offset, 0);
        return jdbcClient.sql("""
                SELECT * FROM calendar_events
                ORDER BY starts_at ASC, id ASC
                LIMIT :limit OFFSET :offset
                """)
                .param("limit", boundedLimit)
                .param("offset", boundedOffset)
                .query(this::mapRow)
                .list();
    }

    public void update(CalendarEvent event) {
        jdbcClient.sql("""
                UPDATE calendar_events SET
                    title = :title,
                    description = :description,
                    starts_at = :startsAt,
                    ends_at = :endsAt,
                    all_day = :allDay,
                    timezone = :timezone,
                    location = :location,
                    category = :category,
                    color = :color,
                    updated_at = :updatedAt
                WHERE id = :id
                """)
                .param("id", event.id())
                .param("title", event.title())
                .param("description", event.description())
                .param("startsAt", event.startsAt().toString())
                .param("endsAt", event.endsAt().toString())
                .param("allDay", event.allDay() ? 1 : 0)
                .param("timezone", event.timezone())
                .param("location", event.location())
                .param("category", event.category())
                .param("color", event.color())
                .param("updatedAt", event.updatedAt().toString())
                .update();
    }

    public void deleteById(String id) {
        jdbcClient.sql("DELETE FROM calendar_events WHERE id = :id")
                .param("id", id)
                .update();
    }

    private CalendarEvent mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new CalendarEvent(
                rs.getString("id"),
                rs.getString("title"),
                rs.getString("description"),
                Instant.parse(rs.getString("starts_at")),
                Instant.parse(rs.getString("ends_at")),
                rs.getInt("all_day") == 1,
                rs.getString("timezone"),
                rs.getString("location"),
                rs.getString("category"),
                rs.getString("color"),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at"))
        );
    }
}
