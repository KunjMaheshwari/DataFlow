package com.dayflow.zero.reminders.infrastructure;

import com.dayflow.zero.reminders.domain.AppNotification;
import com.dayflow.zero.reminders.domain.DeliveryChannel;
import com.dayflow.zero.reminders.domain.Reminder;
import com.dayflow.zero.reminders.domain.ReminderSourceType;
import com.dayflow.zero.reminders.domain.ReminderStatus;
import com.dayflow.zero.reminders.domain.ScheduleKind;
import com.dayflow.zero.tasks.domain.RecurrenceFrequency;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ReminderRepository {

    private final JdbcClient jdbcClient;

    public ReminderRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void insert(Reminder r) {
        jdbcClient.sql("""
                INSERT INTO reminders (
                    id, title, message, source_type, source_entity_id,
                    scheduled_at, timezone, schedule_kind, status, delivery_channel,
                    repeat_frequency, repeat_interval, repeat_active,
                    attempts, max_attempts, last_attempt_at, last_error,
                    delivered_at, dismissed_at, snoozed_until, claimed_at,
                    created_at, updated_at
                ) VALUES (
                    :id, :title, :message, :sourceType, :sourceEntityId,
                    :scheduledAt, :timezone, :scheduleKind, :status, :deliveryChannel,
                    :repeatFrequency, :repeatInterval, :repeatActive,
                    :attempts, :maxAttempts, :lastAttemptAt, :lastError,
                    :deliveredAt, :dismissedAt, :snoozedUntil, :claimedAt,
                    :createdAt, :updatedAt
                )
                """)
                .param("id", r.id())
                .param("title", r.title())
                .param("message", r.message())
                .param("sourceType", r.sourceType().name())
                .param("sourceEntityId", r.sourceEntityId())
                .param("scheduledAt", r.scheduledAt().toString())
                .param("timezone", r.timezone())
                .param("scheduleKind", r.scheduleKind().name())
                .param("status", r.status().name())
                .param("deliveryChannel", r.deliveryChannel().name())
                .param("repeatFrequency", r.repeatFrequency() != null ? r.repeatFrequency().name() : null)
                .param("repeatInterval", r.repeatInterval())
                .param("repeatActive", r.repeatActive() ? 1 : 0)
                .param("attempts", r.attempts())
                .param("maxAttempts", r.maxAttempts())
                .param("lastAttemptAt", toIso(r.lastAttemptAt()))
                .param("lastError", r.lastError())
                .param("deliveredAt", toIso(r.deliveredAt()))
                .param("dismissedAt", toIso(r.dismissedAt()))
                .param("snoozedUntil", toIso(r.snoozedUntil()))
                .param("claimedAt", toIso(r.claimedAt()))
                .param("createdAt", r.createdAt().toString())
                .param("updatedAt", r.updatedAt().toString())
                .update();
    }

    public Optional<Reminder> findById(String id, Instant now) {
        return jdbcClient.sql("SELECT * FROM reminders WHERE id = :id")
                .param("id", id)
                .query((rs, rowNum) -> mapReminder(rs, now))
                .optional();
    }

    public boolean existsActiveDuplicate(
            ReminderSourceType sourceType,
            String sourceEntityId,
            Instant scheduledAt) {
        if (sourceEntityId == null) {
            return false;
        }
        Long count = jdbcClient.sql("""
                SELECT COUNT(*) FROM reminders
                WHERE source_type = :sourceType
                  AND source_entity_id = :sourceEntityId
                  AND scheduled_at = :scheduledAt
                  AND status IN ('SCHEDULED', 'SNOOZED', 'PROCESSING')
                """)
                .param("sourceType", sourceType.name())
                .param("sourceEntityId", sourceEntityId)
                .param("scheduledAt", scheduledAt.toString())
                .query(Long.class)
                .single();
        return count != null && count > 0;
    }

    public List<Reminder> list(
            ReminderStatus statusFilter,
            ReminderSourceType sourceTypeFilter,
            String sourceEntityId,
            boolean includeTerminal,
            int limit,
            Instant now) {
        StringBuilder sql = new StringBuilder("SELECT * FROM reminders WHERE 1=1");
        if (statusFilter != null) {
            sql.append(" AND status = :status");
        } else if (!includeTerminal) {
            sql.append(" AND status NOT IN ('DISMISSED', 'CANCELLED')");
        }
        if (sourceTypeFilter != null) {
            sql.append(" AND source_type = :sourceType");
        }
        if (sourceEntityId != null && !sourceEntityId.isBlank()) {
            sql.append(" AND source_entity_id = :sourceEntityId");
        }
        sql.append(" ORDER BY COALESCE(snoozed_until, scheduled_at) ASC LIMIT :limit");

        var spec = jdbcClient.sql(sql.toString())
                .param("limit", Math.min(Math.max(limit, 1), 200));
        if (statusFilter != null) spec = spec.param("status", statusFilter.name());
        if (sourceTypeFilter != null) spec = spec.param("sourceType", sourceTypeFilter.name());
        if (sourceEntityId != null && !sourceEntityId.isBlank()) {
            spec = spec.param("sourceEntityId", sourceEntityId);
        }
        return spec.query((rs, rowNum) -> mapReminder(rs, now)).list();
    }

    public List<Reminder> listAllPage(int limit, int offset, Instant now) {
        int boundedLimit = Math.min(Math.max(limit, 1), 500);
        int boundedOffset = Math.max(offset, 0);
        return jdbcClient.sql("""
                SELECT * FROM reminders
                ORDER BY created_at ASC, id ASC
                LIMIT :limit OFFSET :offset
                """)
                .param("limit", boundedLimit)
                .param("offset", boundedOffset)
                .query((rs, rowNum) -> mapReminder(rs, now))
                .list();
    }

    public void update(Reminder r) {
        jdbcClient.sql("""
                UPDATE reminders SET
                    title = :title,
                    message = :message,
                    scheduled_at = :scheduledAt,
                    timezone = :timezone,
                    schedule_kind = :scheduleKind,
                    status = :status,
                    delivery_channel = :deliveryChannel,
                    repeat_frequency = :repeatFrequency,
                    repeat_interval = :repeatInterval,
                    repeat_active = :repeatActive,
                    attempts = :attempts,
                    max_attempts = :maxAttempts,
                    last_attempt_at = :lastAttemptAt,
                    last_error = :lastError,
                    delivered_at = :deliveredAt,
                    dismissed_at = :dismissedAt,
                    snoozed_until = :snoozedUntil,
                    claimed_at = :claimedAt,
                    updated_at = :updatedAt
                WHERE id = :id
                """)
                .param("id", r.id())
                .param("title", r.title())
                .param("message", r.message())
                .param("scheduledAt", r.scheduledAt().toString())
                .param("timezone", r.timezone())
                .param("scheduleKind", r.scheduleKind().name())
                .param("status", r.status().name())
                .param("deliveryChannel", r.deliveryChannel().name())
                .param("repeatFrequency", r.repeatFrequency() != null ? r.repeatFrequency().name() : null)
                .param("repeatInterval", r.repeatInterval())
                .param("repeatActive", r.repeatActive() ? 1 : 0)
                .param("attempts", r.attempts())
                .param("maxAttempts", r.maxAttempts())
                .param("lastAttemptAt", toIso(r.lastAttemptAt()))
                .param("lastError", r.lastError())
                .param("deliveredAt", toIso(r.deliveredAt()))
                .param("dismissedAt", toIso(r.dismissedAt()))
                .param("snoozedUntil", toIso(r.snoozedUntil()))
                .param("claimedAt", toIso(r.claimedAt()))
                .param("updatedAt", r.updatedAt().toString())
                .update();
    }

    /**
     * Atomically claims a bounded batch of due SCHEDULED or SNOOZED reminders by
     * transitioning them to PROCESSING inside a short DB transaction.
     */
    public List<Reminder> claimDueBatch(Instant now, int batchSize) {
        int bounded = Math.min(Math.max(batchSize, 1), 50);
        List<Reminder> candidates = jdbcClient.sql("""
                SELECT * FROM reminders
                WHERE (status = 'SCHEDULED' AND scheduled_at <= :now)
                   OR (status = 'SNOOZED' AND snoozed_until <= :now)
                ORDER BY COALESCE(snoozed_until, scheduled_at) ASC
                LIMIT :limit
                """)
                .param("now", now.toString())
                .param("limit", bounded)
                .query((rs, rowNum) -> mapReminder(rs, now))
                .list();

        List<Reminder> claimed = new ArrayList<>();
        for (Reminder c : candidates) {
            int updated = jdbcClient.sql("""
                    UPDATE reminders
                    SET status = 'PROCESSING',
                        claimed_at = :now,
                        updated_at = :now
                    WHERE id = :id AND status IN ('SCHEDULED', 'SNOOZED')
                    """)
                    .param("id", c.id())
                    .param("now", now.toString())
                    .update();
            if (updated == 1) {
                findById(c.id(), now).ifPresent(claimed::add);
            }
        }
        return claimed;
    }

    /**
     * Recovers reminders stuck in PROCESSING after an unexpected crash or restart.
     */
    public int recoverStuckProcessing(Instant staleBefore, Instant now) {
        return jdbcClient.sql("""
                UPDATE reminders
                SET status = CASE WHEN snoozed_until IS NOT NULL THEN 'SNOOZED' ELSE 'SCHEDULED' END,
                    claimed_at = NULL,
                    updated_at = :now
                WHERE status = 'PROCESSING' AND (claimed_at IS NULL OR claimed_at <= :staleBefore)
                """)
                .param("staleBefore", staleBefore.toString())
                .param("now", now.toString())
                .update();
    }

    /**
     * Marks overdue reminders older than cutoff as DISMISSED (missed policy) so restarting
     * after a long shutdown never floods the user with stale notifications.
     */
    public int dismissStaleOverdue(Instant cutoff, Instant now) {
        return jdbcClient.sql("""
                UPDATE reminders
                SET status = 'DISMISSED',
                    dismissed_at = :now,
                    last_error = 'Missed while application was offline beyond grace period',
                    updated_at = :now
                WHERE (status = 'SCHEDULED' AND scheduled_at < :cutoff)
                   OR (status = 'SNOOZED' AND snoozed_until < :cutoff)
                """)
                .param("cutoff", cutoff.toString())
                .param("now", now.toString())
                .update();
    }

    public int cancelBySource(ReminderSourceType sourceType, String sourceEntityId, Instant now) {
        return jdbcClient.sql("""
                UPDATE reminders
                SET status = 'CANCELLED',
                    repeat_active = 0,
                    updated_at = :now
                WHERE source_type = :sourceType
                  AND source_entity_id = :sourceEntityId
                  AND status IN ('SCHEDULED', 'SNOOZED', 'PROCESSING')
                """)
                .param("sourceType", sourceType.name())
                .param("sourceEntityId", sourceEntityId)
                .param("now", now.toString())
                .update();
    }

    public long countByStatus(ReminderStatus status) {
        Long c = jdbcClient.sql("SELECT COUNT(*) FROM reminders WHERE status = :status")
                .param("status", status.name())
                .query(Long.class)
                .single();
        return c != null ? c : 0L;
    }

    public long countPending() {
        Long c = jdbcClient.sql("SELECT COUNT(*) FROM reminders WHERE status IN ('SCHEDULED', 'SNOOZED')")
                .query(Long.class)
                .single();
        return c != null ? c : 0L;
    }

    public long countDue(Instant now) {
        Long c = jdbcClient.sql("""
                SELECT COUNT(*) FROM reminders
                WHERE (status = 'SCHEDULED' AND scheduled_at <= :now)
                   OR (status = 'SNOOZED' AND snoozed_until <= :now)
                """)
                .param("now", now.toString())
                .query(Long.class)
                .single();
        return c != null ? c : 0L;
    }

    /* Notification Center */
    public void insertNotification(AppNotification n) {
        jdbcClient.sql("""
                INSERT INTO notifications (
                    id, reminder_id, title, body, source_type, source_entity_id,
                    status, native_delivered, delivered_at, read_at, dismissed_at, created_at
                ) VALUES (
                    :id, :reminderId, :title, :body, :sourceType, :sourceEntityId,
                    :status, :nativeDelivered, :deliveredAt, :readAt, :dismissedAt, :createdAt
                )
                """)
                .param("id", n.id())
                .param("reminderId", n.reminderId())
                .param("title", n.title())
                .param("body", n.body())
                .param("sourceType", n.sourceType().name())
                .param("sourceEntityId", n.sourceEntityId())
                .param("status", n.status().name())
                .param("nativeDelivered", n.nativeDelivered() ? 1 : 0)
                .param("deliveredAt", n.deliveredAt().toString())
                .param("readAt", toIso(n.readAt()))
                .param("dismissedAt", toIso(n.dismissedAt()))
                .param("createdAt", n.createdAt().toString())
                .update();
    }

    public Optional<AppNotification> findNotificationById(String id) {
        return jdbcClient.sql("SELECT * FROM notifications WHERE id = :id")
                .param("id", id)
                .query(this::mapNotification)
                .optional();
    }

    public List<AppNotification> listNotifications(
            AppNotification.NotificationStatus statusFilter,
            boolean includeDismissed,
            boolean pendingNativeOnly,
            int limit) {
        StringBuilder sql = new StringBuilder("SELECT * FROM notifications WHERE 1=1");
        if (statusFilter != null) {
            sql.append(" AND status = :status");
        } else if (!includeDismissed) {
            sql.append(" AND status != 'DISMISSED'");
        }
        if (pendingNativeOnly) {
            sql.append(" AND native_delivered = 0 AND status = 'UNREAD'");
        }
        sql.append(" ORDER BY delivered_at DESC LIMIT :limit");

        var spec = jdbcClient.sql(sql.toString())
                .param("limit", Math.min(Math.max(limit, 1), 200));
        if (statusFilter != null) {
            spec = spec.param("status", statusFilter.name());
        }
        return spec.query(this::mapNotification).list();
    }

    public void updateNotificationStatus(
            String id,
            AppNotification.NotificationStatus status,
            Instant readAt,
            Instant dismissedAt) {
        jdbcClient.sql("""
                UPDATE notifications
                SET status = :status,
                    read_at = COALESCE(:readAt, read_at),
                    dismissed_at = COALESCE(:dismissedAt, dismissed_at)
                WHERE id = :id
                """)
                .param("id", id)
                .param("status", status.name())
                .param("readAt", toIso(readAt))
                .param("dismissedAt", toIso(dismissedAt))
                .update();
    }

    public void markNativeDelivered(String id) {
        jdbcClient.sql("UPDATE notifications SET native_delivered = 1 WHERE id = :id")
                .param("id", id)
                .update();
    }

    public long countUnreadNotifications() {
        Long c = jdbcClient.sql("SELECT COUNT(*) FROM notifications WHERE status = 'UNREAD'")
                .query(Long.class)
                .single();
        return c != null ? c : 0L;
    }

    public int pruneOldNotifications(int keepLatest) {
        return jdbcClient.sql("""
                DELETE FROM notifications
                WHERE id NOT IN (
                    SELECT id FROM notifications ORDER BY delivered_at DESC LIMIT :keep
                )
                """)
                .param("keep", Math.max(keepLatest, 50))
                .update();
    }

    private Reminder mapReminder(ResultSet rs, Instant now) throws SQLException {
        ReminderStatus status = ReminderStatus.valueOf(rs.getString("status"));
        Instant scheduledAt = Instant.parse(rs.getString("scheduled_at"));
        Instant snoozedUntil = fromIso(rs.getString("snoozed_until"));
        String freqRaw = rs.getString("repeat_frequency");
        return new Reminder(
                rs.getString("id"),
                rs.getString("title"),
                rs.getString("message"),
                ReminderSourceType.valueOf(rs.getString("source_type")),
                rs.getString("source_entity_id"),
                scheduledAt,
                rs.getString("timezone"),
                ScheduleKind.valueOf(rs.getString("schedule_kind")),
                status,
                status.deriveEffective(scheduledAt, snoozedUntil, now),
                DeliveryChannel.valueOf(rs.getString("delivery_channel")),
                freqRaw != null ? RecurrenceFrequency.valueOf(freqRaw) : null,
                rs.getInt("repeat_interval"),
                rs.getInt("repeat_active") == 1,
                rs.getInt("attempts"),
                rs.getInt("max_attempts"),
                fromIso(rs.getString("last_attempt_at")),
                rs.getString("last_error"),
                fromIso(rs.getString("delivered_at")),
                fromIso(rs.getString("dismissed_at")),
                snoozedUntil,
                fromIso(rs.getString("claimed_at")),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at"))
        );
    }

    private AppNotification mapNotification(ResultSet rs, int rowNum) throws SQLException {
        return new AppNotification(
                rs.getString("id"),
                rs.getString("reminder_id"),
                rs.getString("title"),
                rs.getString("body"),
                ReminderSourceType.valueOf(rs.getString("source_type")),
                rs.getString("source_entity_id"),
                AppNotification.NotificationStatus.valueOf(rs.getString("status")),
                rs.getInt("native_delivered") == 1,
                Instant.parse(rs.getString("delivered_at")),
                fromIso(rs.getString("read_at")),
                fromIso(rs.getString("dismissed_at")),
                Instant.parse(rs.getString("created_at"))
        );
    }

    private static String toIso(Instant i) {
        return i != null ? i.toString() : null;
    }

    private static Instant fromIso(String s) {
        return s != null && !s.isBlank() ? Instant.parse(s) : null;
    }
}
