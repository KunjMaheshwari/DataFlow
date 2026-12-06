package com.dayflow.zero.dashboard.infrastructure;

import com.dayflow.zero.dashboard.domain.AnalyticsModels.CategoryCount;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.WorkloadBucket;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Read-only SQL aggregation repository for Productivity Analytics.
 * Reads authoritative domain tables via bounded indexed queries without duplicating records.
 */
@Repository
public class AnalyticsRepository {

    private final JdbcTemplate jdbc;

    public AnalyticsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long countTotalNonArchivedTasks() {
        return queryLong("SELECT COUNT(*) FROM tasks WHERE archived_at IS NULL");
    }

    public long countCompletedNonArchivedTasks() {
        return queryLong("SELECT COUNT(*) FROM tasks WHERE archived_at IS NULL AND status = 'COMPLETED'");
    }

    public long countPendingNonArchivedTasks() {
        return queryLong("SELECT COUNT(*) FROM tasks WHERE archived_at IS NULL AND status IN ('TODO', 'IN_PROGRESS', 'BLOCKED')");
    }

    public long countOverdueTasksAsOf(Instant asOf) {
        return queryLong(
                "SELECT COUNT(*) FROM tasks WHERE archived_at IS NULL AND status IN ('TODO', 'IN_PROGRESS', 'BLOCKED') AND due_at IS NOT NULL AND due_at < ?",
                asOf.toString());
    }

    public long countActiveCommitments() {
        return queryLong("SELECT COUNT(*) FROM commitments WHERE archived_at IS NULL AND status = 'UPCOMING'");
    }

    public long countUpcomingObligations(String fromIsoDate, String toIsoDate) {
        long bills = queryLong(
                "SELECT COUNT(*) FROM admin_bills WHERE archived_at IS NULL AND status = 'UPCOMING' AND due_date >= ? AND due_date <= ?",
                fromIsoDate, toIsoDate);
        long subs = queryLong(
                "SELECT COUNT(*) FROM admin_subscriptions WHERE archived_at IS NULL AND status = 'ACTIVE' AND next_renewal_date IS NOT NULL AND next_renewal_date >= ? AND next_renewal_date <= ?",
                fromIsoDate, toIsoDate);
        long ins = queryLong(
                "SELECT COUNT(*) FROM admin_insurance_policies WHERE archived_at IS NULL AND status = 'ACTIVE' AND expiration_date >= ? AND expiration_date <= ?",
                fromIsoDate, toIsoDate);
        long docs = queryLong(
                "SELECT COUNT(*) FROM admin_expiring_documents WHERE archived_at IS NULL AND expiration_date >= ? AND expiration_date <= ?",
                fromIsoDate, toIsoDate);
        return bills + subs + ins + docs;
    }

    public long countTasksCompletedInRange(Instant from, Instant to) {
        return queryLong(
                "SELECT COUNT(*) FROM tasks WHERE archived_at IS NULL AND status = 'COMPLETED' AND completed_at IS NOT NULL AND completed_at >= ? AND completed_at <= ?",
                from.toString(), to.toString());
    }

    public long countTasksCreatedInRange(Instant from, Instant to) {
        return queryLong(
                "SELECT COUNT(*) FROM tasks WHERE archived_at IS NULL AND created_at >= ? AND created_at <= ?",
                from.toString(), to.toString());
    }

    public long countTasksOverdueDueInRange(Instant from, Instant to, Instant now) {
        Instant upper = to.isBefore(now) ? to : now;
        if (upper.isBefore(from)) {
            return 0L;
        }
        return queryLong(
                "SELECT COUNT(*) FROM tasks WHERE archived_at IS NULL AND status IN ('TODO', 'IN_PROGRESS', 'BLOCKED') AND due_at IS NOT NULL AND due_at >= ? AND due_at < ?",
                from.toString(), upper.toString());
    }

    public long countCommitmentsDueInRange(Instant from, Instant to) {
        return queryLong(
                "SELECT COUNT(*) FROM commitments WHERE archived_at IS NULL AND status = 'UPCOMING' AND due_at IS NOT NULL AND due_at >= ? AND due_at <= ?",
                from.toString(), to.toString());
    }

    public List<Instant> listTaskCompletedInstants(Instant from, Instant to) {
        return jdbc.query(
                "SELECT completed_at FROM tasks WHERE archived_at IS NULL AND status = 'COMPLETED' AND completed_at IS NOT NULL AND completed_at >= ? AND completed_at <= ?",
                (rs, rowNum) -> Instant.parse(rs.getString("completed_at")),
                from.toString(), to.toString());
    }

    public List<Instant> listTaskCreatedInstants(Instant from, Instant to) {
        return jdbc.query(
                "SELECT created_at FROM tasks WHERE archived_at IS NULL AND created_at >= ? AND created_at <= ?",
                (rs, rowNum) -> Instant.parse(rs.getString("created_at")),
                from.toString(), to.toString());
    }

    public List<Instant> listOverdueTaskDueInstants(Instant from, Instant to, Instant now) {
        Instant upper = to.isBefore(now) ? to : now;
        if (upper.isBefore(from)) {
            return List.of();
        }
        return jdbc.query(
                "SELECT due_at FROM tasks WHERE archived_at IS NULL AND status IN ('TODO', 'IN_PROGRESS', 'BLOCKED') AND due_at IS NOT NULL AND due_at >= ? AND due_at < ?",
                (rs, rowNum) -> Instant.parse(rs.getString("due_at")),
                from.toString(), upper.toString());
    }

    public List<Instant> listCommitmentCompletedInstants(Instant from, Instant to) {
        return jdbc.query(
                "SELECT completed_at FROM commitments WHERE archived_at IS NULL AND status = 'COMPLETED' AND completed_at IS NOT NULL AND completed_at >= ? AND completed_at <= ?",
                (rs, rowNum) -> Instant.parse(rs.getString("completed_at")),
                from.toString(), to.toString());
    }

    public Double averageTaskCompletionHours() {
        return jdbc.queryForObject(
                """
                SELECT AVG((julianday(completed_at) - julianday(created_at)) * 24.0)
                FROM tasks
                WHERE archived_at IS NULL
                  AND status = 'COMPLETED'
                  AND completed_at IS NOT NULL
                  AND created_at IS NOT NULL
                  AND julianday(completed_at) >= julianday(created_at)
                """,
                Double.class);
    }

    public List<CategoryCount> listFrequentlyOverdueCategories(Instant now, int limit) {
        return jdbc.query(
                """
                SELECT COALESCE(c.name, 'Uncategorized') AS category_name, COUNT(*) AS cnt
                FROM tasks t
                LEFT JOIN task_categories c ON c.id = t.category_id
                WHERE t.archived_at IS NULL
                  AND t.status IN ('TODO', 'IN_PROGRESS', 'BLOCKED')
                  AND t.due_at IS NOT NULL
                  AND t.due_at < ?
                GROUP BY category_name
                ORDER BY cnt DESC, category_name ASC
                LIMIT ?
                """,
                (rs, rowNum) -> new CategoryCount(rs.getString("category_name"), rs.getLong("cnt")),
                now.toString(), limit);
    }

    public List<WorkloadBucket> listActiveWorkloadByPriority() {
        return jdbc.query(
                """
                SELECT priority, COUNT(*) AS cnt
                FROM tasks
                WHERE archived_at IS NULL AND status IN ('TODO', 'IN_PROGRESS', 'BLOCKED')
                GROUP BY priority
                ORDER BY CASE priority
                    WHEN 'URGENT' THEN 1
                    WHEN 'HIGH' THEN 2
                    WHEN 'MEDIUM' THEN 3
                    ELSE 4
                END
                """,
                (rs, rowNum) -> new WorkloadBucket(rs.getString("priority"), rs.getLong("cnt")));
    }

    private long queryLong(String sql, Object... params) {
        Long val = jdbc.queryForObject(sql, Long.class, params);
        return val != null ? val : 0L;
    }
}
