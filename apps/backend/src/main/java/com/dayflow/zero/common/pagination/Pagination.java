package com.dayflow.zero.common.pagination;

import com.dayflow.zero.common.DomainValidationException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Safe, bounded pagination and allowlisted sorting conventions shared across all backend modules.
 * Never concatenates untrusted user input into SQL.
 */
public final class Pagination {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 25;
    public static final int MAX_SIZE = 100;

    private Pagination() {}

    public enum SortDirection {
        ASC,
        DESC;

        public static SortDirection parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return ASC;
            }
            return switch (raw.trim().toUpperCase(Locale.ROOT)) {
                case "ASC" -> ASC;
                case "DESC" -> DESC;
                default -> throw new DomainValidationException(
                        "Invalid sort direction",
                        "Sort direction must be 'asc' or 'desc'.");
            };
        }
    }

    public record PageRequest(
            int page,
            int size,
            String sortBy,
            SortDirection direction
    ) {
        public PageRequest {
            if (page < 0) {
                throw new DomainValidationException("Invalid page number", "Page number must be >= 0.");
            }
            if (size < 1 || size > MAX_SIZE) {
                throw new DomainValidationException(
                        "Invalid page size",
                        "Page size must be between 1 and " + MAX_SIZE + ".");
            }
            direction = direction == null ? SortDirection.ASC : direction;
        }

        public static PageRequest of(Integer page, Integer size, String sortBy, String direction) {
            int p = page == null ? DEFAULT_PAGE : page;
            int s = size == null ? DEFAULT_SIZE : size;
            return new PageRequest(p, s, sortBy, SortDirection.parse(direction));
        }

        public int offset() {
            return page * size;
        }
    }

    public record PageMetadata(
            int page,
            int size,
            long totalElements,
            int totalPages,
            boolean hasNext,
            boolean hasPrevious
    ) {
        public static PageMetadata of(PageRequest req, long totalElements) {
            int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / req.size());
            return new PageMetadata(
                    req.page(),
                    req.size(),
                    totalElements,
                    totalPages,
                    req.page() + 1 < totalPages,
                    req.page() > 0
            );
        }
    }

    public record PageResponse<T>(List<T> items, PageMetadata page) {
        public static <T> PageResponse<T> of(List<T> items, PageRequest req, long totalElements) {
            return new PageResponse<>(List.copyOf(items), PageMetadata.of(req, totalElements));
        }
    }

    /**
     * Maps public API sort field names strictly to compile-time allowlisted SQL column names.
     */
    public static final class SortAllowlist {
        private final Map<String, String> allowedColumns;
        private final String defaultField;

        public SortAllowlist(Map<String, String> allowedColumns, String defaultField) {
            if (!allowedColumns.containsKey(defaultField)) {
                throw new IllegalArgumentException("Default sort field must exist in allowlist: " + defaultField);
            }
            this.allowedColumns = Map.copyOf(allowedColumns);
            this.defaultField = defaultField;
        }

        public String resolveOrderByClause(PageRequest request) {
            String key = (request.sortBy() == null || request.sortBy().isBlank())
                    ? defaultField
                    : request.sortBy().trim();
            String column = allowedColumns.get(key);
            if (column == null) {
                throw new DomainValidationException(
                        "Invalid sort field",
                        "Sorting by '" + key + "' is not supported. Allowed fields: " + allowedColumns.keySet());
            }
            return column + " " + request.direction().name();
        }
    }
}
