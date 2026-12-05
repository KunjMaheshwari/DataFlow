package com.dayflow.zero.inbox.infrastructure;

import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.inbox.domain.CaptureType;
import com.dayflow.zero.inbox.domain.ExtractionMethod;
import com.dayflow.zero.inbox.domain.InboxItem;
import com.dayflow.zero.inbox.domain.InboxOverview;
import com.dayflow.zero.inbox.domain.ProcessingStatus;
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
public class InboxRepository {

    public static final Pagination.SortAllowlist SORT_ALLOWLIST = new Pagination.SortAllowlist(
            Map.of(
                    "capturedAt", "captured_at",
                    "title", "title",
                    "fileSizeBytes", "file_size_bytes",
                    "updatedAt", "updated_at"
            ),
            "capturedAt"
    );

    private final JdbcClient jdbcClient;

    public InboxRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void insert(InboxItem item) {
        jdbcClient.sql("""
                INSERT INTO inbox_items (
                    id, title, capture_type, original_filename, storage_reference,
                    mime_type, file_size_bytes, sha256_checksum, processing_status,
                    extracted_text, extracted_text_length, page_count, extraction_method,
                    extraction_error_code, extraction_error_message,
                    captured_at, processing_started_at, processing_completed_at,
                    reviewed_at, archived_at, created_at, updated_at
                ) VALUES (
                    :id, :title, :captureType, :originalFilename, :storageReference,
                    :mimeType, :fileSizeBytes, :sha256Checksum, :processingStatus,
                    :extractedText, :extractedTextLength, :pageCount, :extractionMethod,
                    :extractionErrorCode, :extractionErrorMessage,
                    :capturedAt, :processingStartedAt, :processingCompletedAt,
                    :reviewedAt, :archivedAt, :createdAt, :updatedAt
                )
                """)
                .param("id", item.id())
                .param("title", item.title())
                .param("captureType", item.captureType().name())
                .param("originalFilename", item.originalFilename())
                .param("storageReference", item.storageReference())
                .param("mimeType", item.mimeType())
                .param("fileSizeBytes", item.fileSizeBytes())
                .param("sha256Checksum", item.sha256Checksum())
                .param("processingStatus", item.processingStatus().name())
                .param("extractedText", item.extractedText())
                .param("extractedTextLength", item.extractedTextLength())
                .param("pageCount", item.pageCount())
                .param("extractionMethod", item.extractionMethod() != null ? item.extractionMethod().name() : null)
                .param("extractionErrorCode", item.extractionErrorCode())
                .param("extractionErrorMessage", item.extractionErrorMessage())
                .param("capturedAt", item.capturedAt().toString())
                .param("processingStartedAt", toIso(item.processingStartedAt()))
                .param("processingCompletedAt", toIso(item.processingCompletedAt()))
                .param("reviewedAt", toIso(item.reviewedAt()))
                .param("archivedAt", toIso(item.archivedAt()))
                .param("createdAt", item.createdAt().toString())
                .param("updatedAt", item.updatedAt().toString())
                .update();
    }

    public Optional<InboxItem> findById(String id) {
        return jdbcClient.sql("SELECT * FROM inbox_items WHERE id = :id")
                .param("id", id)
                .query(this::mapRow)
                .optional();
    }

    public Optional<InboxItem> findActiveBySha256(String sha256) {
        return jdbcClient.sql("""
                SELECT * FROM inbox_items
                WHERE sha256_checksum = :sha256 AND archived_at IS NULL
                ORDER BY captured_at DESC
                LIMIT 1
                """)
                .param("sha256", sha256)
                .query(this::mapRow)
                .optional();
    }

    public Pagination.PageResponse<InboxItem> list(
            ProcessingStatus statusFilter,
            CaptureType typeFilter,
            String query,
            boolean includeArchived,
            Pagination.PageRequest pageRequest) {

        StringBuilder where = new StringBuilder("WHERE 1=1");
        Map<String, Object> params = new LinkedHashMap<>();

        if (statusFilter != null) {
            where.append(" AND processing_status = :status");
            params.put("status", statusFilter.name());
        } else if (!includeArchived) {
            where.append(" AND processing_status != 'ARCHIVED'");
        }

        if (typeFilter != null) {
            where.append(" AND capture_type = :captureType");
            params.put("captureType", typeFilter.name());
        }

        if (query != null && !query.isBlank()) {
            where.append(" AND (lower(title) LIKE :q OR lower(coalesce(original_filename, '')) LIKE :q)");
            params.put("q", "%" + query.trim().toLowerCase() + "%");
        }

        String orderBy = SORT_ALLOWLIST.resolveOrderByClause(pageRequest);

        var countSpec = jdbcClient.sql("SELECT COUNT(*) FROM inbox_items " + where);
        for (var e : params.entrySet()) {
            countSpec = countSpec.param(e.getKey(), e.getValue());
        }
        long total = countSpec.query(Long.class).single();

        var listSpec = jdbcClient.sql(
                "SELECT * FROM inbox_items " + where + " ORDER BY " + orderBy + " LIMIT :limit OFFSET :offset");
        for (var e : params.entrySet()) {
            listSpec = listSpec.param(e.getKey(), e.getValue());
        }
        List<InboxItem> items = listSpec
                .param("limit", pageRequest.size())
                .param("offset", pageRequest.offset())
                .query(this::mapRow)
                .list();

        return Pagination.PageResponse.of(items, pageRequest, total);
    }

    public InboxOverview getOverview() {
        return jdbcClient.sql("""
                SELECT
                    COUNT(*) AS total,
                    COALESCE(SUM(CASE WHEN processing_status = 'READY_FOR_REVIEW' AND reviewed_at IS NULL THEN 1 ELSE 0 END), 0) AS awaiting_review,
                    COALESCE(SUM(CASE WHEN processing_status IN ('RECEIVED', 'QUEUED', 'PROCESSING') THEN 1 ELSE 0 END), 0) AS processing,
                    COALESCE(SUM(CASE WHEN processing_status = 'READY_FOR_REVIEW' THEN 1 ELSE 0 END), 0) AS processed,
                    COALESCE(SUM(CASE WHEN processing_status = 'NEEDS_OCR' THEN 1 ELSE 0 END), 0) AS needs_ocr,
                    COALESCE(SUM(CASE WHEN processing_status = 'FAILED' THEN 1 ELSE 0 END), 0) AS failed,
                    COALESCE(SUM(CASE WHEN processing_status = 'ARCHIVED' THEN 1 ELSE 0 END), 0) AS archived
                FROM inbox_items
                """)
                .query((rs, rowNum) -> new InboxOverview(
                        rs.getLong("total"),
                        rs.getLong("awaiting_review"),
                        rs.getLong("processing"),
                        rs.getLong("processed"),
                        rs.getLong("needs_ocr"),
                        rs.getLong("failed"),
                        rs.getLong("archived")
                ))
                .single();
    }

    public void markProcessingStarted(String id, Instant now) {
        jdbcClient.sql("""
                UPDATE inbox_items
                SET processing_status = 'PROCESSING',
                    processing_started_at = :now,
                    extraction_error_code = NULL,
                    extraction_error_message = NULL,
                    updated_at = :now
                WHERE id = :id
                """)
                .param("id", id)
                .param("now", now.toString())
                .update();
    }

    public void updateExtractionOutcome(
            String id,
            ProcessingStatus status,
            String extractedText,
            Integer pageCount,
            ExtractionMethod method,
            String errorCode,
            String errorMessage,
            Instant now) {
        String safeText = extractedText == null ? "" : extractedText;
        jdbcClient.sql("""
                UPDATE inbox_items
                SET processing_status = :status,
                    extracted_text = :text,
                    extracted_text_length = :len,
                    page_count = :pageCount,
                    extraction_method = :method,
                    extraction_error_code = :errCode,
                    extraction_error_message = :errMsg,
                    processing_completed_at = :now,
                    updated_at = :now
                WHERE id = :id
                """)
                .param("id", id)
                .param("status", status.name())
                .param("text", safeText)
                .param("len", safeText.length())
                .param("pageCount", pageCount)
                .param("method", method != null ? method.name() : null)
                .param("errCode", errorCode)
                .param("errMsg", errorMessage)
                .param("now", now.toString())
                .update();
    }

    public void markQueued(String id, Instant now) {
        jdbcClient.sql("""
                UPDATE inbox_items
                SET processing_status = 'QUEUED',
                    extraction_error_code = NULL,
                    extraction_error_message = NULL,
                    updated_at = :now
                WHERE id = :id
                """)
                .param("id", id)
                .param("now", now.toString())
                .update();
    }

    public void updateEdits(String id, String title, String extractedText, Instant now) {
        jdbcClient.sql("""
                UPDATE inbox_items
                SET title = :title,
                    extracted_text = :text,
                    extracted_text_length = :len,
                    updated_at = :now
                WHERE id = :id
                """)
                .param("id", id)
                .param("title", title)
                .param("text", extractedText)
                .param("len", extractedText.length())
                .param("now", now.toString())
                .update();
    }

    public void markReviewed(String id, Instant now) {
        jdbcClient.sql("""
                UPDATE inbox_items
                SET reviewed_at = :now,
                    updated_at = :now
                WHERE id = :id
                """)
                .param("id", id)
                .param("now", now.toString())
                .update();
    }

    public void markArchived(String id, Instant now) {
        jdbcClient.sql("""
                UPDATE inbox_items
                SET processing_status = 'ARCHIVED',
                    archived_at = :now,
                    updated_at = :now
                WHERE id = :id
                """)
                .param("id", id)
                .param("now", now.toString())
                .update();
    }

    public int deleteById(String id) {
        return jdbcClient.sql("DELETE FROM inbox_items WHERE id = :id")
                .param("id", id)
                .update();
    }

    /**
     * Finds items left in RECEIVED, QUEUED, or PROCESSING due to an abrupt shutdown,
     * resets PROCESSING items back to QUEUED, and returns their IDs for safe re-execution.
     */
    public List<String> recoverInterruptedItems(Instant now) {
        jdbcClient.sql("""
                UPDATE inbox_items
                SET processing_status = 'QUEUED',
                    updated_at = :now
                WHERE processing_status IN ('RECEIVED', 'PROCESSING')
                """)
                .param("now", now.toString())
                .update();

        return jdbcClient.sql("""
                SELECT id FROM inbox_items
                WHERE processing_status = 'QUEUED' AND capture_type != 'TEXT'
                ORDER BY captured_at ASC
                """)
                .query(String.class)
                .list();
    }

    private InboxItem mapRow(ResultSet rs, int rowNum) throws SQLException {
        String methodStr = rs.getString("extraction_method");
        Object pageObj = rs.getObject("page_count");
        return new InboxItem(
                rs.getString("id"),
                rs.getString("title"),
                CaptureType.valueOf(rs.getString("capture_type")),
                rs.getString("original_filename"),
                rs.getString("storage_reference"),
                rs.getString("mime_type"),
                rs.getLong("file_size_bytes"),
                rs.getString("sha256_checksum"),
                ProcessingStatus.valueOf(rs.getString("processing_status")),
                rs.getString("extracted_text"),
                rs.getInt("extracted_text_length"),
                pageObj != null ? ((Number) pageObj).intValue() : null,
                methodStr != null ? ExtractionMethod.valueOf(methodStr) : null,
                rs.getString("extraction_error_code"),
                rs.getString("extraction_error_message"),
                Instant.parse(rs.getString("captured_at")),
                fromIso(rs.getString("processing_started_at")),
                fromIso(rs.getString("processing_completed_at")),
                fromIso(rs.getString("reviewed_at")),
                fromIso(rs.getString("archived_at")),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at"))
        );
    }

    private static String toIso(Instant instant) {
        return instant != null ? instant.toString() : null;
    }

    private static Instant fromIso(String raw) {
        return raw != null && !raw.isBlank() ? Instant.parse(raw) : null;
    }
}
