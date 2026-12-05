package com.dayflow.zero.tasks.infrastructure;

import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.tasks.domain.RecurrenceFrequency;
import com.dayflow.zero.tasks.domain.Task;
import com.dayflow.zero.tasks.domain.Task.RecurringRule;
import com.dayflow.zero.tasks.domain.Task.SubtaskProgress;
import com.dayflow.zero.tasks.domain.Task.TaskCategory;
import com.dayflow.zero.tasks.domain.Task.TaskDependencySummary;
import com.dayflow.zero.tasks.domain.Task.TaskOverview;
import com.dayflow.zero.tasks.domain.Task.TaskTag;
import com.dayflow.zero.tasks.domain.TaskPriority;
import com.dayflow.zero.tasks.domain.TaskStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class TaskRepository {

    public static final Pagination.SortAllowlist SORT_ALLOWLIST = new Pagination.SortAllowlist(
            Map.of(
                    "createdAt", "t.created_at",
                    "dueAt", "coalesce(t.due_at, '9999-12-31T23:59:59Z')",
                    "priority", "CASE t.priority WHEN 'URGENT' THEN 1 WHEN 'HIGH' THEN 2 WHEN 'MEDIUM' THEN 3 ELSE 4 END",
                    "title", "t.title",
                    "position", "t.position"
            ),
            "createdAt"
    );

    private final JdbcClient jdbcClient;

    public TaskRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void insertTask(Task t) {
        jdbcClient.sql("""
                INSERT INTO tasks (
                    id, title, description, status, priority, due_at, start_at,
                    estimated_duration_minutes, actual_duration_minutes,
                    category_id, parent_task_id, source_inbox_item_id, position,
                    completed_at, archived_at, created_at, updated_at
                ) VALUES (
                    :id, :title, :description, :status, :priority, :dueAt, :startAt,
                    :estimated, :actual,
                    :categoryId, :parentTaskId, :sourceInboxItemId, :position,
                    :completedAt, :archivedAt, :createdAt, :updatedAt
                )
                """)
                .param("id", t.id())
                .param("title", t.title())
                .param("description", t.description())
                .param("status", t.status().name())
                .param("priority", t.priority().name())
                .param("dueAt", toIso(t.dueAt()))
                .param("startAt", toIso(t.startAt()))
                .param("estimated", t.estimatedDurationMinutes())
                .param("actual", t.actualDurationMinutes())
                .param("categoryId", t.categoryId())
                .param("parentTaskId", t.parentTaskId())
                .param("sourceInboxItemId", t.sourceInboxItemId())
                .param("position", t.position())
                .param("completedAt", toIso(t.completedAt()))
                .param("archivedAt", toIso(t.archivedAt()))
                .param("createdAt", t.createdAt().toString())
                .param("updatedAt", t.updatedAt().toString())
                .update();
    }

    public void updateTask(Task t) {
        jdbcClient.sql("""
                UPDATE tasks
                SET title = :title,
                    description = :description,
                    status = :status,
                    priority = :priority,
                    due_at = :dueAt,
                    start_at = :startAt,
                    estimated_duration_minutes = :estimated,
                    actual_duration_minutes = :actual,
                    category_id = :categoryId,
                    parent_task_id = :parentTaskId,
                    position = :position,
                    completed_at = :completedAt,
                    archived_at = :archivedAt,
                    updated_at = :updatedAt
                WHERE id = :id
                """)
                .param("id", t.id())
                .param("title", t.title())
                .param("description", t.description())
                .param("status", t.status().name())
                .param("priority", t.priority().name())
                .param("dueAt", toIso(t.dueAt()))
                .param("startAt", toIso(t.startAt()))
                .param("estimated", t.estimatedDurationMinutes())
                .param("actual", t.actualDurationMinutes())
                .param("categoryId", t.categoryId())
                .param("parentTaskId", t.parentTaskId())
                .param("position", t.position())
                .param("completedAt", toIso(t.completedAt()))
                .param("archivedAt", toIso(t.archivedAt()))
                .param("updatedAt", t.updatedAt().toString())
                .update();
    }

    public Optional<Task> findById(String id) {
        return jdbcClient.sql("SELECT * FROM tasks WHERE id = :id")
                .param("id", id)
                .query(this::mapTask)
                .optional();
    }

    public Optional<Task> findBySourceInboxItemId(String inboxItemId) {
        return jdbcClient.sql("""
                SELECT * FROM tasks
                WHERE source_inbox_item_id = :inboxId AND archived_at IS NULL
                ORDER BY created_at DESC LIMIT 1
                """)
                .param("inboxId", inboxItemId)
                .query(this::mapTask)
                .optional();
    }

    public List<Task> findSubtasks(String parentTaskId) {
        return jdbcClient.sql("""
                SELECT * FROM tasks
                WHERE parent_task_id = :parentId AND archived_at IS NULL
                ORDER BY position ASC, created_at ASC
                """)
                .param("parentId", parentTaskId)
                .query(this::mapTask)
                .list();
    }

    public long countAllSubtasks(String parentTaskId) {
        return jdbcClient.sql("SELECT COUNT(*) FROM tasks WHERE parent_task_id = :parentId")
                .param("parentId", parentTaskId)
                .query(Long.class)
                .single();
    }

    public SubtaskProgress getSubtaskProgress(String parentTaskId) {
        return jdbcClient.sql("""
                SELECT
                    COALESCE(SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completed,
                    COUNT(*) AS total
                FROM tasks
                WHERE parent_task_id = :parentId AND archived_at IS NULL
                """)
                .param("parentId", parentTaskId)
                .query((rs, rowNum) -> new SubtaskProgress(rs.getInt("completed"), rs.getInt("total")))
                .single();
    }

    public int deleteTaskById(String id) {
        return jdbcClient.sql("DELETE FROM tasks WHERE id = :id").param("id", id).update();
    }

    public Pagination.PageResponse<Task> listTasks(
            String view,
            TaskStatus statusFilter,
            TaskPriority priorityFilter,
            String categoryId,
            String tagId,
            String query,
            Instant now,
            Instant todayStart,
            Instant todayEnd,
            Pagination.PageRequest pageRequest) {

        StringBuilder where = new StringBuilder("WHERE t.parent_task_id IS NULL");
        Map<String, Object> params = new LinkedHashMap<>();

        String effectiveView = (view == null || view.isBlank()) ? "all" : view.trim().toLowerCase();
        switch (effectiveView) {
            case "archived" -> where.append(" AND t.archived_at IS NOT NULL");
            case "completed" -> where.append(" AND t.archived_at IS NULL AND t.status = 'COMPLETED'");
            case "in_progress" -> where.append(" AND t.archived_at IS NULL AND t.status = 'IN_PROGRESS'");
            case "overdue" -> {
                where.append(" AND t.archived_at IS NULL AND t.status NOT IN ('COMPLETED', 'CANCELLED') AND t.due_at IS NOT NULL AND t.due_at < :now");
                params.put("now", now.toString());
            }
            case "today" -> {
                where.append(" AND t.archived_at IS NULL AND t.status NOT IN ('COMPLETED', 'CANCELLED') AND ((t.due_at >= :todayStart AND t.due_at < :todayEnd) OR (t.start_at >= :todayStart AND t.start_at < :todayEnd))");
                params.put("todayStart", todayStart.toString());
                params.put("todayEnd", todayEnd.toString());
            }
            case "upcoming" -> {
                where.append(" AND t.archived_at IS NULL AND t.status NOT IN ('COMPLETED', 'CANCELLED') AND t.due_at IS NOT NULL AND t.due_at >= :todayEnd");
                params.put("todayEnd", todayEnd.toString());
            }
            default -> where.append(" AND t.archived_at IS NULL");
        }

        if (statusFilter != null) {
            where.append(" AND t.status = :status");
            params.put("status", statusFilter.name());
        }
        if (priorityFilter != null) {
            where.append(" AND t.priority = :priority");
            params.put("priority", priorityFilter.name());
        }
        if (categoryId != null && !categoryId.isBlank()) {
            where.append(" AND t.category_id = :categoryId");
            params.put("categoryId", categoryId);
        }
        if (tagId != null && !tagId.isBlank()) {
            where.append(" AND EXISTS (SELECT 1 FROM task_tags tt WHERE tt.task_id = t.id AND tt.tag_id = :tagId)");
            params.put("tagId", tagId);
        }
        if (query != null && !query.isBlank()) {
            where.append(" AND (lower(t.title) LIKE :q OR lower(t.description) LIKE :q)");
            params.put("q", "%" + query.trim().toLowerCase() + "%");
        }

        String orderBy = SORT_ALLOWLIST.resolveOrderByClause(pageRequest);

        var countSpec = jdbcClient.sql("SELECT COUNT(*) FROM tasks t " + where);
        for (var e : params.entrySet()) countSpec = countSpec.param(e.getKey(), e.getValue());
        long total = countSpec.query(Long.class).single();

        var listSpec = jdbcClient.sql(
                "SELECT t.* FROM tasks t " + where + " ORDER BY " + orderBy + " LIMIT :limit OFFSET :offset");
        for (var e : params.entrySet()) listSpec = listSpec.param(e.getKey(), e.getValue());
        List<Task> items = listSpec
                .param("limit", pageRequest.size())
                .param("offset", pageRequest.offset())
                .query(this::mapTask)
                .list();

        return Pagination.PageResponse.of(items, pageRequest, total);
    }

    public TaskOverview getOverview(Instant now, Instant todayStart, Instant todayEnd) {
        return jdbcClient.sql("""
                SELECT
                    COALESCE(SUM(CASE WHEN archived_at IS NULL AND status NOT IN ('COMPLETED', 'CANCELLED') THEN 1 ELSE 0 END), 0) AS all_active,
                    COALESCE(SUM(CASE WHEN archived_at IS NULL AND status NOT IN ('COMPLETED', 'CANCELLED')
                        AND ((due_at >= :todayStart AND due_at < :todayEnd) OR (start_at >= :todayStart AND start_at < :todayEnd)) THEN 1 ELSE 0 END), 0) AS today,
                    COALESCE(SUM(CASE WHEN archived_at IS NULL AND status NOT IN ('COMPLETED', 'CANCELLED')
                        AND due_at IS NOT NULL AND due_at >= :todayEnd THEN 1 ELSE 0 END), 0) AS upcoming,
                    COALESCE(SUM(CASE WHEN archived_at IS NULL AND status NOT IN ('COMPLETED', 'CANCELLED')
                        AND due_at IS NOT NULL AND due_at < :now THEN 1 ELSE 0 END), 0) AS overdue,
                    COALESCE(SUM(CASE WHEN archived_at IS NULL AND status = 'IN_PROGRESS' THEN 1 ELSE 0 END), 0) AS in_progress,
                    COALESCE(SUM(CASE WHEN archived_at IS NULL AND status = 'BLOCKED' THEN 1 ELSE 0 END), 0) AS blocked,
                    COALESCE(SUM(CASE WHEN archived_at IS NULL AND status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completed,
                    COALESCE(SUM(CASE WHEN archived_at IS NOT NULL THEN 1 ELSE 0 END), 0) AS archived
                FROM tasks
                WHERE parent_task_id IS NULL
                """)
                .param("now", now.toString())
                .param("todayStart", todayStart.toString())
                .param("todayEnd", todayEnd.toString())
                .query((rs, rowNum) -> new TaskOverview(
                        rs.getLong("all_active"),
                        rs.getLong("today"),
                        rs.getLong("upcoming"),
                        rs.getLong("overdue"),
                        rs.getLong("in_progress"),
                        rs.getLong("blocked"),
                        rs.getLong("completed"),
                        rs.getLong("archived")
                ))
                .single();
    }

    /* Dependencies */
    public void addDependency(String taskId, String dependsOnTaskId, Instant now) {
        jdbcClient.sql("""
                INSERT OR IGNORE INTO task_dependencies (task_id, depends_on_task_id, created_at)
                VALUES (:taskId, :dependsOnId, :now)
                """)
                .param("taskId", taskId)
                .param("dependsOnId", dependsOnTaskId)
                .param("now", now.toString())
                .update();
    }

    public void removeDependency(String taskId, String dependsOnTaskId) {
        jdbcClient.sql("DELETE FROM task_dependencies WHERE task_id = :taskId AND depends_on_task_id = :dependsOnId")
                .param("taskId", taskId)
                .param("dependsOnId", dependsOnTaskId)
                .update();
    }

    public List<String> findPrerequisiteIds(String taskId) {
        return jdbcClient.sql("SELECT depends_on_task_id FROM task_dependencies WHERE task_id = :taskId")
                .param("taskId", taskId)
                .query(String.class)
                .list();
    }

    public List<String> findDependentTaskIds(String prerequisiteTaskId) {
        return jdbcClient.sql("SELECT task_id FROM task_dependencies WHERE depends_on_task_id = :prereqId")
                .param("prereqId", prerequisiteTaskId)
                .query(String.class)
                .list();
    }

    public List<TaskDependencySummary> findPrerequisites(String taskId) {
        return jdbcClient.sql("""
                SELECT t.id, t.title, t.status
                FROM task_dependencies d
                JOIN tasks t ON t.id = d.depends_on_task_id
                WHERE d.task_id = :taskId
                ORDER BY t.title ASC
                """)
                .param("taskId", taskId)
                .query((rs, rowNum) -> new TaskDependencySummary(
                        rs.getString("id"),
                        rs.getString("title"),
                        TaskStatus.valueOf(rs.getString("status"))))
                .list();
    }

    public long countIncompletePrerequisites(String taskId) {
        return jdbcClient.sql("""
                SELECT COUNT(*)
                FROM task_dependencies d
                JOIN tasks t ON t.id = d.depends_on_task_id
                WHERE d.task_id = :taskId AND t.status != 'COMPLETED'
                """)
                .param("taskId", taskId)
                .query(Long.class)
                .single();
    }

    /* Categories */
    public List<TaskCategory> listCategories() {
        return jdbcClient.sql("SELECT * FROM task_categories ORDER BY name ASC")
                .query(this::mapCategory)
                .list();
    }

    public Optional<TaskCategory> findCategoryById(String id) {
        return jdbcClient.sql("SELECT * FROM task_categories WHERE id = :id")
                .param("id", id)
                .query(this::mapCategory)
                .optional();
    }

    public void insertCategory(TaskCategory c) {
        jdbcClient.sql("""
                INSERT INTO task_categories (id, name, description, created_at, updated_at)
                VALUES (:id, :name, :description, :createdAt, :updatedAt)
                """)
                .param("id", c.id())
                .param("name", c.name())
                .param("description", c.description())
                .param("createdAt", c.createdAt().toString())
                .param("updatedAt", c.updatedAt().toString())
                .update();
    }

    public void updateCategory(TaskCategory c) {
        jdbcClient.sql("""
                UPDATE task_categories
                SET name = :name, description = :description, updated_at = :updatedAt
                WHERE id = :id
                """)
                .param("id", c.id())
                .param("name", c.name())
                .param("description", c.description())
                .param("updatedAt", c.updatedAt().toString())
                .update();
    }

    public void deleteCategory(String id) {
        jdbcClient.sql("DELETE FROM task_categories WHERE id = :id").param("id", id).update();
    }

    /* Tags */
    public List<TaskTag> listTags() {
        return jdbcClient.sql("SELECT * FROM task_tag_definitions ORDER BY name ASC")
                .query(this::mapTag)
                .list();
    }

    public Optional<TaskTag> findTagById(String id) {
        return jdbcClient.sql("SELECT * FROM task_tag_definitions WHERE id = :id")
                .param("id", id)
                .query(this::mapTag)
                .optional();
    }

    public void insertTag(TaskTag tag) {
        jdbcClient.sql("""
                INSERT INTO task_tag_definitions (id, name, created_at, updated_at)
                VALUES (:id, :name, :createdAt, :updatedAt)
                """)
                .param("id", tag.id())
                .param("name", tag.name())
                .param("createdAt", tag.createdAt().toString())
                .param("updatedAt", tag.updatedAt().toString())
                .update();
    }

    public void updateTag(TaskTag tag) {
        jdbcClient.sql("UPDATE task_tag_definitions SET name = :name, updated_at = :updatedAt WHERE id = :id")
                .param("id", tag.id())
                .param("name", tag.name())
                .param("updatedAt", tag.updatedAt().toString())
                .update();
    }

    public void deleteTag(String id) {
        jdbcClient.sql("DELETE FROM task_tag_definitions WHERE id = :id").param("id", id).update();
    }

    public List<TaskTag> findTagsForTask(String taskId) {
        return jdbcClient.sql("""
                SELECT td.* FROM task_tag_definitions td
                JOIN task_tags tt ON tt.tag_id = td.id
                WHERE tt.task_id = :taskId
                ORDER BY td.name ASC
                """)
                .param("taskId", taskId)
                .query(this::mapTag)
                .list();
    }

    public void replaceTaskTags(String taskId, List<String> tagIds) {
        jdbcClient.sql("DELETE FROM task_tags WHERE task_id = :taskId").param("taskId", taskId).update();
        if (tagIds == null) return;
        for (String tagId : tagIds) {
            jdbcClient.sql("INSERT OR IGNORE INTO task_tags (task_id, tag_id) VALUES (:taskId, :tagId)")
                    .param("taskId", taskId)
                    .param("tagId", tagId)
                    .update();
        }
    }

    /* Recurrence */
    public Optional<RecurringRule> findRecurrenceByTaskId(String taskId) {
        return jdbcClient.sql("SELECT * FROM recurring_task_rules WHERE task_id = :taskId")
                .param("taskId", taskId)
                .query(this::mapRecurrence)
                .optional();
    }

    public void upsertRecurrence(RecurringRule rule) {
        jdbcClient.sql("""
                INSERT INTO recurring_task_rules (
                    id, task_id, frequency, interval_value, timezone, next_occurrence_at, active, created_at, updated_at
                ) VALUES (
                    :id, :taskId, :freq, :interval, :tz, :nextAt, :active, :createdAt, :updatedAt
                )
                ON CONFLICT(task_id) DO UPDATE SET
                    frequency = excluded.frequency,
                    interval_value = excluded.interval_value,
                    timezone = excluded.timezone,
                    next_occurrence_at = excluded.next_occurrence_at,
                    active = excluded.active,
                    updated_at = excluded.updated_at
                """)
                .param("id", rule.id())
                .param("taskId", rule.taskId())
                .param("freq", rule.frequency().name())
                .param("interval", rule.intervalValue())
                .param("tz", rule.timezone())
                .param("nextAt", toIso(rule.nextOccurrenceAt()))
                .param("active", rule.active() ? 1 : 0)
                .param("createdAt", rule.createdAt().toString())
                .param("updatedAt", rule.updatedAt().toString())
                .update();
    }

    public void deactivateRecurrence(String taskId, Instant now) {
        jdbcClient.sql("UPDATE recurring_task_rules SET active = 0, updated_at = :now WHERE task_id = :taskId")
                .param("taskId", taskId)
                .param("now", now.toString())
                .update();
    }

    public List<Task> findForCalendarRange(Instant from, Instant to, boolean includeCompleted) {
        String completedClause = includeCompleted ? "" : " AND status NOT IN ('COMPLETED', 'CANCELLED')";
        return jdbcClient.sql("""
                SELECT * FROM tasks
                WHERE archived_at IS NULL
                  AND (
                        (start_at IS NOT NULL AND start_at >= :from AND start_at <= :to)
                     OR (due_at IS NOT NULL AND due_at >= :from AND due_at <= :to)
                  )
                """ + completedClause + """
                 ORDER BY COALESCE(start_at, due_at) ASC
                LIMIT 500
                """)
                .param("from", from.toString())
                .param("to", to.toString())
                .query(this::mapTask)
                .list();
    }

    public List<Instant> findCompletedInstantsInRange(Instant from, Instant to) {
        return jdbcClient.sql("""
                SELECT completed_at FROM tasks
                WHERE archived_at IS NULL
                  AND status = 'COMPLETED'
                  AND completed_at IS NOT NULL
                  AND completed_at >= :from
                  AND completed_at <= :to
                """)
                .param("from", from.toString())
                .param("to", to.toString())
                .query((rs, rowNum) -> Instant.parse(rs.getString("completed_at")))
                .list();
    }

    public long countActivePending() {
        Long c = jdbcClient.sql("""
                SELECT COUNT(*) FROM tasks
                WHERE archived_at IS NULL
                  AND status IN ('TODO', 'IN_PROGRESS', 'BLOCKED')
                """)
                .query(Long.class)
                .single();
        return c != null ? c : 0L;
    }

    public long countOverdueActive(Instant now) {
        Long c = jdbcClient.sql("""
                SELECT COUNT(*) FROM tasks
                WHERE archived_at IS NULL
                  AND status IN ('TODO', 'IN_PROGRESS', 'BLOCKED')
                  AND due_at IS NOT NULL
                  AND due_at < :now
                """)
                .param("now", now.toString())
                .query(Long.class)
                .single();
        return c != null ? c : 0L;
    }

    public List<Task> findFocusTasks(Instant endOfToday, int limit) {
        int bounded = Math.min(Math.max(limit, 1), 50);
        return jdbcClient.sql("""
                SELECT * FROM tasks
                WHERE archived_at IS NULL
                  AND status IN ('TODO', 'IN_PROGRESS', 'BLOCKED')
                  AND (
                        (due_at IS NOT NULL AND due_at <= :endOfToday)
                     OR (start_at IS NOT NULL AND start_at <= :endOfToday)
                     OR priority IN ('URGENT', 'HIGH')
                  )
                ORDER BY
                    CASE WHEN due_at IS NOT NULL AND due_at <= :endOfToday THEN 0 ELSE 1 END ASC,
                    CASE priority WHEN 'URGENT' THEN 0 WHEN 'HIGH' THEN 1 WHEN 'MEDIUM' THEN 2 ELSE 3 END ASC,
                    COALESCE(due_at, start_at, created_at) ASC
                LIMIT :limit
                """)
                .param("endOfToday", endOfToday.toString())
                .param("limit", bounded)
                .query(this::mapTask)
                .list();
    }

    public void deleteRecurrence(String taskId) {
        jdbcClient.sql("DELETE FROM recurring_task_rules WHERE task_id = :taskId")
                .param("taskId", taskId)
                .update();
    }

    private Task mapTask(ResultSet rs, int rowNum) throws SQLException {
        Object est = rs.getObject("estimated_duration_minutes");
        Object act = rs.getObject("actual_duration_minutes");
        return new Task(
                rs.getString("id"),
                rs.getString("title"),
                rs.getString("description"),
                TaskStatus.valueOf(rs.getString("status")),
                TaskPriority.valueOf(rs.getString("priority")),
                fromIso(rs.getString("due_at")),
                fromIso(rs.getString("start_at")),
                est != null ? ((Number) est).intValue() : null,
                act != null ? ((Number) act).intValue() : null,
                rs.getString("category_id"),
                rs.getString("parent_task_id"),
                rs.getString("source_inbox_item_id"),
                rs.getInt("position"),
                fromIso(rs.getString("completed_at")),
                fromIso(rs.getString("archived_at")),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at"))
        );
    }

    private TaskCategory mapCategory(ResultSet rs, int rowNum) throws SQLException {
        return new TaskCategory(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("description"),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at"))
        );
    }

    private TaskTag mapTag(ResultSet rs, int rowNum) throws SQLException {
        return new TaskTag(
                rs.getString("id"),
                rs.getString("name"),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at"))
        );
    }

    private RecurringRule mapRecurrence(ResultSet rs, int rowNum) throws SQLException {
        return new RecurringRule(
                rs.getString("id"),
                rs.getString("task_id"),
                RecurrenceFrequency.valueOf(rs.getString("frequency")),
                rs.getInt("interval_value"),
                rs.getString("timezone"),
                fromIso(rs.getString("next_occurrence_at")),
                rs.getInt("active") == 1,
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
