package com.dayflow.zero.search.domain;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.pagination.Pagination;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure, framework-independent domain models and deterministic query normalization
 * for DayFlow Zero Global Search.
 */
public final class SearchModels {

    public static final int MAX_QUERY_LENGTH = 200;
    public static final int MAX_RECENT_QUERIES = 15;

    private SearchModels() {}

    public enum SearchEntityType {
        TASK("tasks"),
        COMMITMENT("commitments"),
        CALENDAR_EVENT("calendar"),
        REMINDER("calendar"),
        INBOX_ITEM("inbox"),
        DOCUMENT("documents"),
        BILL("personal-admin"),
        SUBSCRIPTION("personal-admin"),
        INSURANCE("personal-admin"),
        WARRANTY("personal-admin"),
        EXPIRING_DOCUMENT("personal-admin");

        private final String defaultRouteId;

        SearchEntityType(String defaultRouteId) {
            this.defaultRouteId = defaultRouteId;
        }

        public String defaultRouteId() {
            return defaultRouteId;
        }

        public static Set<SearchEntityType> parseTypes(String rawCsv) {
            if (rawCsv == null || rawCsv.isBlank()) {
                return Set.of();
            }
            Set<SearchEntityType> resolved = new LinkedHashSet<>();
            for (String part : rawCsv.split(",")) {
                String token = part.trim().toUpperCase(Locale.ROOT);
                if (token.isEmpty() || "ALL".equals(token)) continue;
                switch (token) {
                    case "PERSONAL_ADMIN", "PERSONAL-ADMIN" -> {
                        resolved.add(BILL);
                        resolved.add(SUBSCRIPTION);
                        resolved.add(INSURANCE);
                        resolved.add(WARRANTY);
                        resolved.add(EXPIRING_DOCUMENT);
                    }
                    case "TASKS" -> resolved.add(TASK);
                    case "COMMITMENTS" -> resolved.add(COMMITMENT);
                    case "CALENDAR" -> resolved.add(CALENDAR_EVENT);
                    case "REMINDERS" -> resolved.add(REMINDER);
                    case "INBOX" -> resolved.add(INBOX_ITEM);
                    case "DOCUMENTS" -> resolved.add(DOCUMENT);
                    default -> {
                        try {
                            resolved.add(SearchEntityType.valueOf(token));
                        } catch (IllegalArgumentException e) {
                            throw new DomainValidationException(
                                    "Invalid search entity type",
                                    "Unsupported search type '" + token + "'.");
                        }
                    }
                }
            }
            return resolved;
        }
    }

    /**
     * Normalizes user search input: trims, collapses whitespace, strips control characters,
     * and enforces MAX_QUERY_LENGTH (200 chars).
     */
    public static String normalizeQuery(String raw) {
        if (raw == null) return "";
        String cleaned = raw.replaceAll("[\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim();
        if (cleaned.length() > MAX_QUERY_LENGTH) {
            cleaned = cleaned.substring(0, MAX_QUERY_LENGTH).trim();
        }
        return cleaned;
    }

    /**
     * Builds a safe SQLite FTS5 MATCH expression by quoting each non-empty token
     * with prefix matching ("token"*), preventing FTS5 syntax errors on quotes, colons,
     * hyphens, parentheses, or boolean keywords (AND/OR/NOT).
     */
    public static String buildSafeFtsMatch(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return null;
        }
        String[] rawTokens = normalizedQuery.split("\\s+");
        List<String> safeTokens = new ArrayList<>();
        for (String tok : rawTokens) {
            String stripped = tok.replace("\"", "").replace("*", "").trim();
            if (!stripped.isEmpty()) {
                safeTokens.add("\"" + stripped + "\"*");
            }
            if (safeTokens.size() >= 12) break;
        }
        return safeTokens.isEmpty() ? null : String.join(" ", safeTokens);
    }

    public record SearchResultItem(
            String entityId,
            SearchEntityType entityType,
            String title,
            String snippet,
            String category,
            String status,
            String relevantDate,
            boolean archived,
            String routeId,
            Instant updatedAt
    ) {}

    public record SearchResponse(
            String query,
            Pagination.PageResponse<SearchResultItem> results,
            long latencyMs
    ) {}

    public record RecentSearchItem(
            String id,
            String queryText,
            Instant lastUsedAt,
            int useCount
    ) {}

    public record SearchSuggestionsResponse(
            List<SearchResultItem> recentItems,
            List<String> categories
    ) {}

    public record ReindexSummary(
            long indexedCount,
            long durationMs
    ) {}
}
