package com.dayflow.zero.commitments.infrastructure;

import com.dayflow.zero.commitments.domain.Commitment;
import com.dayflow.zero.commitments.domain.Commitment.CommitmentOverview;
import com.dayflow.zero.commitments.domain.CommitmentStatus;
import com.dayflow.zero.commitments.domain.CommitmentType;
import com.dayflow.zero.common.pagination.Pagination;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CommitmentRepository {

    public static final Pagination.SortAllowlist SORT_ALLOWLIST = new Pagination.SortAllowlist(
            Map.of(
                    "dueAt", "coalesce(due_at, '9999-12-31T23:59:59Z')",
                    "createdAt", "created_at",
                    "title", "title",
                    "priority", "CASE priority WHEN 'URGENT' THEN 1 WHEN 'HIGH' THEN 2 WHEN 'MEDIUM' THEN 3 ELSE 4 END"
            ),
            "dueAt"
    );

    private final JdbcClient jdbcClient;

    public CommitmentRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void insert(Commitment c) {
        jdbcClient.sql("""
                INSERT INTO commitments (
                    id, title, description, commitment_type, status, priority,
                    amount, currency, due_at, starts_at, ends_at,
                    source_inbox_item_id, associated_task_id, notes,
                    completed_at, archived_at, created_at, updated_at
                ) VALUES (
                    :id, :title, :description, :type, :status, :priority,
                    :amount, :currency, :dueAt, :startsAt, :endsAt,
                    :sourceInboxId, :taskId, :notes,
                    :completedAt, :archivedAt, :createdAt, :updatedAt
                )
                """)
                .param("id", c.id())
                .param("title", c.title())
                .param("description", c.description())
                .param("type", c.commitmentType().name())
                .param("status", c.status().name())
                .param("priority", c.priority())
                .param("amount", c.amount() != null ? c.amount().doubleValue() : null)
                .param("currency", c.currency())
                .param("dueAt", toIso(c.dueAt()))
                .param("startsAt", toIso(c.startsAt()))
                .param("endsAt", toIso(c.endsAt()))
                .param("sourceInboxId", c.sourceInboxItemId())
                .param("taskId", c.associatedTaskId())
                .param("notes", c.notes())
                .param("completedAt", toIso(c.completedAt()))
                .param("archivedAt", toIso(c.archivedAt()))
                .param("createdAt", c.createdAt().toString())
                .param("updatedAt", c.updatedAt().toString())
                .update();
    }

    public void update(Commitment c) {
        jdbcClient.sql("""
                UPDATE commitments
                SET title = :title,
                    description = :description,
                    commitment_type = :type,
                    status = :status,
                    priority = :priority,
                    amount = :amount,
                    currency = :currency,
                    due_at = :dueAt,
                    starts_at = :startsAt,
                    ends_at = :endsAt,
                    associated_task_id = :taskId,
                    notes = :notes,
                    completed_at = :completedAt,
                    archived_at = :archivedAt,
                    updated_at = :updatedAt
                WHERE id = :id
                """)
                .param("id", c.id())
                .param("title", c.title())
                .param("description", c.description())
                .param("type", c.commitmentType().name())
                .param("status", c.status().name())
                .param("priority", c.priority())
                .param("amount", c.amount() != null ? c.amount().doubleValue() : null)
                .param("currency", c.currency())
                .param("dueAt", toIso(c.dueAt()))
                .param("startsAt", toIso(c.startsAt()))
                .param("endsAt", toIso(c.endsAt()))
                .param("taskId", c.associatedTaskId())
                .param("notes", c.notes())
                .param("completedAt", toIso(c.completedAt()))
                .param("archivedAt", toIso(c.archivedAt()))
                .param("updatedAt", c.updatedAt().toString())
                .update();
    }

    public Optional<Commitment> findById(String id, Instant now) {
        return jdbcClient.sql("SELECT * FROM commitments WHERE id = :id")
                .param("id", id)
                .query((rs, rowNum) -> mapRow(rs, now))
                .optional();
    }

    public Optional<Commitment> findActiveBySourceInboxItemId(String inboxItemId, Instant now) {
        return jdbcClient.sql("""
                SELECT * FROM commitments
                WHERE source_inbox_item_id = :inboxId AND status != 'ARCHIVED'
                ORDER BY created_at DESC LIMIT 1
                """)
                .param("inboxId", inboxItemId)
                .query((rs, rowNum) -> mapRow(rs, now))
                .optional();
    }

    public int deleteById(String id) {
        return jdbcClient.sql("DELETE FROM commitments WHERE id = :id").param("id", id).update();
    }

    public Pagination.PageResponse<Commitment> list(
            String view,
            CommitmentType typeFilter,
            String priorityFilter,
            String query,
            Instant fromDate,
            Instant toDate,
            Instant now,
            Pagination.PageRequest pageRequest) {

        StringBuilder where = new StringBuilder("WHERE 1=1");
        Map<String, Object> params = new LinkedHashMap<>();
        Instant dueSoonCutoff = now.plus(Duration.ofDays(7));

        String effectiveView = (view == null || view.isBlank()) ? "all" : view.trim().toLowerCase();
        switch (effectiveView) {
            case "archived" -> where.append(" AND status = 'ARCHIVED'");
            case "completed" -> where.append(" AND status = 'COMPLETED'");
            case "overdue" -> {
                where.append(" AND status = 'UPCOMING' AND due_at IS NOT NULL AND due_at < :now");
                params.put("now", now.toString());
            }
            case "due_soon" -> {
                where.append(" AND status = 'UPCOMING' AND due_at IS NOT NULL AND due_at >= :now AND due_at <= :cutoff");
                params.put("now", now.toString());
                params.put("cutoff", dueSoonCutoff.toString());
            }
            case "upcoming" -> {
                where.append(" AND status = 'UPCOMING' AND (due_at IS NULL OR due_at >= :now)");
                params.put("now", now.toString());
            }
            default -> where.append(" AND status != 'ARCHIVED'");
        }

        if (typeFilter != null) {
            where.append(" AND commitment_type = :type");
            params.put("type", typeFilter.name());
        }
        if (priorityFilter != null && !priorityFilter.isBlank()) {
            where.append(" AND priority = :priority");
            params.put("priority", priorityFilter.toUpperCase());
        }
        if (fromDate != null) {
            where.append(" AND due_at >= :fromDate");
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            where.append(" AND due_at <= :toDate");
            params.put("toDate", toDate.toString());
        }
        if (query != null && !query.isBlank()) {
            where.append(" AND (lower(title) LIKE :q OR lower(description) LIKE :q OR lower(notes) LIKE :q)");
            params.put("q", "%" + query.trim().toLowerCase() + "%");
        }

        String orderBy = SORT_ALLOWLIST.resolveOrderByClause(pageRequest);

        var countSpec = jdbcClient.sql("SELECT COUNT(*) FROM commitments " + where);
        for (var e : params.entrySet()) countSpec = countSpec.param(e.getKey(), e.getValue());
        long total = countSpec.query(Long.class).single();

        var listSpec = jdbcClient.sql(
                "SELECT * FROM commitments " + where + " ORDER BY " + orderBy + " LIMIT :limit OFFSET :offset");
        for (var e : params.entrySet()) listSpec = listSpec.param(e.getKey(), e.getValue());
        List<Commitment> items = listSpec
                .param("limit", pageRequest.size())
                .param("offset", pageRequest.offset())
                .query((rs, rowNum) -> mapRow(rs, now))
                .list();

        return Pagination.PageResponse.of(items, pageRequest, total);
    }

    public CommitmentOverview getOverview(Instant now) {
        Instant dueSoonCutoff = now.plus(Duration.ofDays(7));
        return jdbcClient.sql("""
                SELECT
                    COALESCE(SUM(CASE WHEN status != 'ARCHIVED' THEN 1 ELSE 0 END), 0) AS total,
                    COALESCE(SUM(CASE WHEN status = 'UPCOMING' AND (due_at IS NULL OR due_at >= :now) THEN 1 ELSE 0 END), 0) AS upcoming,
                    COALESCE(SUM(CASE WHEN status = 'UPCOMING' AND due_at IS NOT NULL AND due_at >= :now AND due_at <= :cutoff THEN 1 ELSE 0 END), 0) AS due_soon,
                    COALESCE(SUM(CASE WHEN status = 'UPCOMING' AND due_at IS NOT NULL AND due_at < :now THEN 1 ELSE 0 END), 0) AS overdue,
                    COALESCE(SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completed,
                    COALESCE(SUM(CASE WHEN status = 'ARCHIVED' THEN 1 ELSE 0 END), 0) AS archived
                FROM commitments
                """)
                .param("now", now.toString())
                .param("cutoff", dueSoonCutoff.toString())
                .query((rs, rowNum) -> new CommitmentOverview(
                        rs.getLong("total"),
                        rs.getLong("upcoming"),
                        rs.getLong("due_soon"),
                        rs.getLong("overdue"),
                        rs.getLong("completed"),
                        rs.getLong("archived")
                ))
                .single();
    }

    public List<Commitment> findForCalendarRange(Instant from, Instant to, boolean includeCompleted, Instant now) {
        String completedClause = includeCompleted ? "" : " AND status NOT IN ('COMPLETED', 'CANCELLED')";
        return jdbcClient.sql("""
                SELECT * FROM commitments
                WHERE status != 'ARCHIVED'
                  AND (
                        (starts_at IS NOT NULL AND starts_at <= :to AND COALESCE(ends_at, starts_at) >= :from)
                     OR (due_at IS NOT NULL AND due_at >= :from AND due_at <= :to)
                  )
                """ + completedClause + """
                 ORDER BY COALESCE(starts_at, due_at) ASC
                LIMIT 500
                """)
                .param("from", from.toString())
                .param("to", to.toString())
                .query((rs, rowNum) -> mapRow(rs, now))
                .list();
    }

    private Commitment mapRow(ResultSet rs, Instant now) throws SQLException {
        CommitmentStatus status = CommitmentStatus.valueOf(rs.getString("status"));
        Instant dueAt = fromIso(rs.getString("due_at"));
        Object amtObj = rs.getObject("amount");
        return new Commitment(
                rs.getString("id"),
                rs.getString("title"),
                rs.getString("description"),
                CommitmentType.valueOf(rs.getString("commitment_type")),
                status,
                status.deriveEffective(dueAt, now),
                rs.getString("priority"),
                amtObj != null ? BigDecimal.valueOf(((Number) amtObj).doubleValue()) : null,
                rs.getString("currency"),
                dueAt,
                fromIso(rs.getString("starts_at")),
                fromIso(rs.getString("ends_at")),
                rs.getString("source_inbox_item_id"),
                rs.getString("associated_task_id"),
                rs.getString("notes"),
                fromIso(rs.getString("completed_at")),
                fromIso(rs.getString("archived_at")),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at"))
        );
    }

    private static String toIso(Instant i) {
        return i != null ? i.toString() : null;
    }

    private static Instant fromIso(String s) {
        return s != null && !s.isBlank() ? Instant.parse(s) : null;
    }
}
