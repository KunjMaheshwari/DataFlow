package com.dayflow.zero.search.infrastructure;

import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.common.events.DomainEntityEvents.SearchIndexUpsertEvent;
import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.search.domain.SearchModels;
import com.dayflow.zero.search.domain.SearchModels.RecentSearchItem;
import com.dayflow.zero.search.domain.SearchModels.SearchEntityType;
import com.dayflow.zero.search.domain.SearchModels.SearchResultItem;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class GlobalSearchRepository {

    private static final int MAX_INDEXED_BODY_CHARS = 100_000;

    private final JdbcTemplate jdbc;

    public GlobalSearchRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void upsert(SearchIndexUpsertEvent ev, Instant now) {
        String title = ev.title() != null ? ev.title().trim() : "";
        if (title.isEmpty()) {
            remove(ev.entityType(), ev.entityId());
            return;
        }
        String body = ev.body() != null ? ev.body().trim() : "";
        if (body.length() > MAX_INDEXED_BODY_CHARS) {
            body = body.substring(0, MAX_INDEXED_BODY_CHARS);
        }
        String tagsText = ev.tagsText() != null ? ev.tagsText().trim() : "";
        String category = ev.category() != null ? ev.category().trim() : "";
        String status = ev.status() != null ? ev.status().trim() : "";
        String routeId = ev.routeId() != null && !ev.routeId().isBlank()
                ? ev.routeId().trim()
                : SearchEntityType.valueOf(ev.entityType()).defaultRouteId();

        // Idempotent FTS5 upsert (delete-then-insert prevents duplicate FTS rows)
        jdbc.update(
                "DELETE FROM search_index WHERE entity_type = ? AND entity_id = ?",
                ev.entityType(), ev.entityId());
        jdbc.update(
                "INSERT INTO search_index (entity_type, entity_id, title, body, tags_text) VALUES (?, ?, ?, ?, ?)",
                ev.entityType(), ev.entityId(), title, body, tagsText);

        jdbc.update("""
                INSERT INTO search_metadata (
                    entity_type, entity_id, title, category, status, relevant_date, archived, route_id, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(entity_type, entity_id) DO UPDATE SET
                    title = excluded.title,
                    category = excluded.category,
                    status = excluded.status,
                    relevant_date = excluded.relevant_date,
                    archived = excluded.archived,
                    route_id = excluded.route_id,
                    updated_at = excluded.updated_at
                """,
                ev.entityType(), ev.entityId(), title, category, status,
                ev.relevantDate(), ev.archived() ? 1 : 0, routeId, now.toString());
    }

    public void remove(String entityType, String entityId) {
        jdbc.update("DELETE FROM search_index WHERE entity_type = ? AND entity_id = ?", entityType, entityId);
        jdbc.update("DELETE FROM search_metadata WHERE entity_type = ? AND entity_id = ?", entityType, entityId);
    }

    public void clearAll() {
        jdbc.update("DELETE FROM search_index");
        jdbc.update("DELETE FROM search_metadata");
    }

    public Pagination.PageResponse<SearchResultItem> search(
            String normalizedQuery,
            Set<SearchEntityType> types,
            String category,
            String status,
            String fromDate,
            String toDate,
            boolean includeArchived,
            String sort,
            Pagination.PageRequest pageRequest) {
        String ftsMatch = SearchModels.buildSafeFtsMatch(normalizedQuery);
        if (ftsMatch == null) {
            return browseMetadata(types, category, status, fromDate, toDate, includeArchived, sort, pageRequest);
        }

        StringBuilder where = new StringBuilder("""
                FROM search_index si
                JOIN search_metadata m
                  ON m.entity_type = si.entity_type AND m.entity_id = si.entity_id
                WHERE search_index MATCH ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(ftsMatch);

        appendFilters(where, params, types, category, status, fromDate, toDate, includeArchived);

        long total = countQuery("SELECT COUNT(*) " + where, params);

        String orderClause = switch (sort != null ? sort : "relevance") {
            case "date" -> "CASE WHEN m.relevant_date IS NULL THEN 1 ELSE 0 END, m.relevant_date ASC, m.updated_at DESC";
            case "title" -> "m.title COLLATE NOCASE ASC, m.updated_at DESC";
            case "updatedAt" -> "m.updated_at DESC";
            default -> """
                    CASE
                        WHEN LOWER(m.title) = LOWER(?) THEN 0
                        WHEN LOWER(m.title) LIKE LOWER(?) THEN 1
                        ELSE 2
                    END ASC,
                    bm25(search_index, 0.0, 0.0, 10.0, 2.0, 4.0) ASC,
                    m.updated_at DESC
                    """;
        };

        List<Object> pageParams = new ArrayList<>(params);
        if (sort == null || "relevance".equals(sort)) {
            pageParams.add(normalizedQuery);
            pageParams.add(normalizedQuery + "%");
        }
        pageParams.add(pageRequest.size());
        pageParams.add(pageRequest.offset());

        List<SearchResultItem> items = jdbc.query(
                """
                SELECT m.entity_id,
                       m.entity_type,
                       m.title,
                       snippet(search_index, 3, '', '', '…', 18) AS snippet,
                       m.category,
                       m.status,
                       m.relevant_date,
                       m.archived,
                       m.route_id,
                       m.updated_at
                """ + where + " ORDER BY " + orderClause + " LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapResult(rs),
                pageParams.toArray());
        return Pagination.PageResponse.of(items, pageRequest, total);
    }

    private Pagination.PageResponse<SearchResultItem> browseMetadata(
            Set<SearchEntityType> types,
            String category,
            String status,
            String fromDate,
            String toDate,
            boolean includeArchived,
            String sort,
            Pagination.PageRequest pageRequest) {
        StringBuilder where = new StringBuilder(" FROM search_metadata m WHERE 1=1");
        List<Object> params = new ArrayList<>();
        appendFilters(where, params, types, category, status, fromDate, toDate, includeArchived);

        long total = countQuery("SELECT COUNT(*) " + where, params);
        String orderClause = switch (sort != null ? sort : "updatedAt") {
            case "date" -> "CASE WHEN m.relevant_date IS NULL THEN 1 ELSE 0 END, m.relevant_date ASC, m.updated_at DESC";
            case "title" -> "m.title COLLATE NOCASE ASC";
            default -> "m.updated_at DESC";
        };

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(pageRequest.size());
        pageParams.add(pageRequest.offset());

        List<SearchResultItem> items = jdbc.query(
                """
                SELECT m.entity_id,
                       m.entity_type,
                       m.title,
                       '' AS snippet,
                       m.category,
                       m.status,
                       m.relevant_date,
                       m.archived,
                       m.route_id,
                       m.updated_at
                """ + where + " ORDER BY " + orderClause + " LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapResult(rs),
                pageParams.toArray());
        return Pagination.PageResponse.of(items, pageRequest, total);
    }

    private static void appendFilters(
            StringBuilder where,
            List<Object> params,
            Set<SearchEntityType> types,
            String category,
            String status,
            String fromDate,
            String toDate,
            boolean includeArchived) {
        if (!includeArchived) {
            where.append(" AND m.archived = 0");
        }
        if (types != null && !types.isEmpty()) {
            String placeholders = types.stream().map(t -> "?").collect(Collectors.joining(", "));
            where.append(" AND m.entity_type IN (").append(placeholders).append(")");
            for (SearchEntityType t : types) {
                params.add(t.name());
            }
        }
        if (category != null && !category.isBlank()) {
            where.append(" AND LOWER(m.category) = LOWER(?)");
            params.add(category.trim());
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND LOWER(m.status) = LOWER(?)");
            params.add(status.trim());
        }
        if (fromDate != null && !fromDate.isBlank()) {
            where.append(" AND m.relevant_date IS NOT NULL AND m.relevant_date >= ?");
            params.add(fromDate.trim());
        }
        if (toDate != null && !toDate.isBlank()) {
            where.append(" AND m.relevant_date IS NOT NULL AND m.relevant_date <= ?");
            params.add(toDate.trim());
        }
    }

    // ==================== RECENT QUERIES & SUGGESTIONS ====================

    public void recordRecentQuery(String normalizedQuery, Instant now) {
        if (normalizedQuery == null || normalizedQuery.length() < 2) return;
        jdbc.update("""
                INSERT INTO search_recent_queries (id, query_text, last_used_at, use_count)
                VALUES (?, ?, ?, 1)
                ON CONFLICT(query_text) DO UPDATE SET
                    last_used_at = excluded.last_used_at,
                    use_count = search_recent_queries.use_count + 1
                """,
                TimeAndIdConfiguration.newEntityId(), normalizedQuery, now.toString());

        jdbc.update("""
                DELETE FROM search_recent_queries
                WHERE id NOT IN (
                    SELECT id FROM search_recent_queries ORDER BY last_used_at DESC LIMIT ?
                )
                """, SearchModels.MAX_RECENT_QUERIES);
    }

    public List<RecentSearchItem> listRecentQueries() {
        return jdbc.query(
                "SELECT id, query_text, last_used_at, use_count FROM search_recent_queries ORDER BY last_used_at DESC LIMIT ?",
                (rs, rowNum) -> new RecentSearchItem(
                        rs.getString("id"),
                        rs.getString("query_text"),
                        Instant.parse(rs.getString("last_used_at")),
                        rs.getInt("use_count")),
                SearchModels.MAX_RECENT_QUERIES);
    }

    public void clearRecentQueries() {
        jdbc.update("DELETE FROM search_recent_queries");
    }

    public List<SearchResultItem> listRecentEntities(int limit) {
        return jdbc.query("""
                SELECT entity_id, entity_type, title, '' AS snippet, category, status,
                       relevant_date, archived, route_id, updated_at
                FROM search_metadata
                WHERE archived = 0
                ORDER BY updated_at DESC
                LIMIT ?
                """,
                (rs, rowNum) -> mapResult(rs),
                limit);
    }

    public List<String> listDistinctCategories(int limit) {
        return jdbc.query(
                "SELECT DISTINCT category FROM search_metadata WHERE archived = 0 AND category != '' ORDER BY category COLLATE NOCASE ASC LIMIT ?",
                (rs, rowNum) -> rs.getString("category"),
                limit);
    }

    private long countQuery(String sql, List<Object> params) {
        Long count = jdbc.queryForObject(sql, Long.class, params.toArray());
        return count != null ? count : 0L;
    }

    private static SearchResultItem mapResult(ResultSet rs) throws SQLException {
        return new SearchResultItem(
                rs.getString("entity_id"),
                SearchEntityType.valueOf(rs.getString("entity_type")),
                rs.getString("title"),
                rs.getString("snippet") != null ? rs.getString("snippet") : "",
                rs.getString("category"),
                rs.getString("status"),
                rs.getString("relevant_date"),
                rs.getInt("archived") == 1,
                rs.getString("route_id"),
                Instant.parse(rs.getString("updated_at")));
    }
}
