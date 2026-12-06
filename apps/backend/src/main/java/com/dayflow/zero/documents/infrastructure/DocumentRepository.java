package com.dayflow.zero.documents.infrastructure;

import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentAuditEntry;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentCategory;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentExtractionInfo;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentFolder;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentReference;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentSourceType;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentSummary;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentVersion;
import com.dayflow.zero.documents.domain.DocumentModels.ExtractionMethod;
import com.dayflow.zero.documents.domain.DocumentModels.ExtractionStatus;
import com.dayflow.zero.documents.domain.DocumentModels.ReferenceTargetType;
import com.dayflow.zero.documents.domain.DocumentModels.StorageCategoryBreakdown;
import com.dayflow.zero.documents.domain.DocumentModels.StorageOverview;
import com.dayflow.zero.documents.domain.DocumentModels.StorageTypeBreakdown;
import com.dayflow.zero.documents.domain.DocumentModels.SupportedFileFormat;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class DocumentRepository {

    private static final String SUMMARY_SELECT = """
            SELECT d.*,
                   f.name AS folder_name,
                   c.name AS category_name,
                   v.version_number AS current_version_number,
                   v.original_filename,
                   v.mime_type,
                   v.file_extension,
                   v.file_size_bytes,
                   v.sha256_checksum,
                   v.page_count,
                   COALESCE(e.status, 'NOT_APPLICABLE') AS extraction_status,
                   (SELECT COUNT(*) FROM document_references r WHERE r.document_id = d.id) AS reference_count
            FROM documents d
            LEFT JOIN document_folders f ON f.id = d.folder_id
            LEFT JOIN document_categories c ON c.id = d.category_id
            LEFT JOIN document_versions v ON v.id = d.current_version_id
            LEFT JOIN document_extraction_metadata e ON e.document_id = d.id
            """;

    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "displayName", "d.display_name COLLATE NOCASE",
            "createdAt", "d.created_at",
            "updatedAt", "d.updated_at",
            "lastAccessedAt", "COALESCE(d.last_accessed_at, d.updated_at)",
            "fileSizeBytes", "COALESCE(v.file_size_bytes, 0)"
    );

    private final JdbcTemplate jdbc;

    public DocumentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ==================== DOCUMENTS ====================

    public void insertDocument(
            String id,
            String displayName,
            String description,
            String folderId,
            String categoryId,
            String currentVersionId,
            DocumentSourceType sourceType,
            String sourceInboxItemId,
            boolean starred,
            Instant now) {
        jdbc.update("""
                INSERT INTO documents (
                    id, display_name, description, folder_id, category_id, current_version_id,
                    source_type, source_inbox_item_id, is_starred, last_accessed_at, archived_at,
                    created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, ?, ?)
                """,
                id, displayName, description, folderId, categoryId, currentVersionId,
                sourceType.name(), sourceInboxItemId, starred ? 1 : 0, now.toString(),
                now.toString(), now.toString());
    }

    public void updateDocumentMetadata(
            String id,
            String displayName,
            String description,
            String folderId,
            String categoryId,
            Instant now) {
        jdbc.update("""
                UPDATE documents
                SET display_name = ?, description = ?, folder_id = ?, category_id = ?, updated_at = ?
                WHERE id = ?
                """,
                displayName, description, folderId, categoryId, now.toString(), id);
    }

    public void updateCurrentVersion(String documentId, String versionId, Instant now) {
        jdbc.update(
                "UPDATE documents SET current_version_id = ?, updated_at = ? WHERE id = ?",
                versionId, now.toString(), documentId);
    }

    public void updateStarred(String documentId, boolean starred, Instant now) {
        jdbc.update(
                "UPDATE documents SET is_starred = ?, updated_at = ? WHERE id = ?",
                starred ? 1 : 0, now.toString(), documentId);
    }

    public void updateLastAccessed(String documentId, Instant accessedAt) {
        jdbc.update(
                "UPDATE documents SET last_accessed_at = ? WHERE id = ?",
                accessedAt.toString(), documentId);
    }

    public void updateArchived(String documentId, Instant archivedAt, Instant now) {
        jdbc.update(
                "UPDATE documents SET archived_at = ?, updated_at = ? WHERE id = ?",
                archivedAt != null ? archivedAt.toString() : null, now.toString(), documentId);
    }

    public void deleteDocumentById(String documentId) {
        jdbc.update("DELETE FROM documents WHERE id = ?", documentId);
    }

    public Optional<DocumentSummary> findSummaryById(String id) {
        List<DocumentSummary> rows = jdbc.query(
                SUMMARY_SELECT + " WHERE d.id = ?",
                (rs, rowNum) -> mapSummary(rs),
                id);
        return rows.stream().findFirst();
    }

    public Optional<DocumentSummary> findActiveBySha256(String sha256) {
        List<DocumentSummary> rows = jdbc.query(
                SUMMARY_SELECT + " WHERE d.archived_at IS NULL AND v.sha256_checksum = ? ORDER BY d.created_at ASC LIMIT 1",
                (rs, rowNum) -> mapSummary(rs),
                sha256);
        return rows.stream().findFirst();
    }

    public Pagination.PageResponse<DocumentSummary> listDocuments(
            String view,
            String folderId,
            String categoryId,
            String tag,
            String fileExtension,
            String query,
            Pagination.PageRequest pageRequest) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        String normalizedView = view != null ? view.trim().toLowerCase(Locale.ROOT) : "all";
        switch (normalizedView) {
            case "archived" -> where.append(" AND d.archived_at IS NOT NULL");
            case "starred" -> where.append(" AND d.archived_at IS NULL AND d.is_starred = 1");
            case "references", "shared" -> where.append(
                    " AND d.archived_at IS NULL AND EXISTS (SELECT 1 FROM document_references r WHERE r.document_id = d.id)");
            default -> where.append(" AND d.archived_at IS NULL");
        }

        if (folderId != null && !folderId.isBlank()) {
            if ("__root__".equals(folderId)) {
                where.append(" AND d.folder_id IS NULL");
            } else {
                where.append(" AND d.folder_id = ?");
                params.add(folderId.trim());
            }
        }
        if (categoryId != null && !categoryId.isBlank()) {
            where.append(" AND d.category_id = ?");
            params.add(categoryId.trim());
        }
        if (tag != null && !tag.isBlank()) {
            where.append("""
                     AND EXISTS (
                        SELECT 1 FROM document_tag_assignments dta
                        JOIN document_tags dt ON dt.id = dta.tag_id
                        WHERE dta.document_id = d.id AND LOWER(dt.name) = LOWER(?)
                    )
                    """);
            params.add(tag.trim());
        }
        if (fileExtension != null && !fileExtension.isBlank()) {
            where.append(" AND LOWER(v.file_extension) = LOWER(?)");
            params.add(fileExtension.trim());
        }
        if (query != null && !query.isBlank()) {
            String like = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
            where.append(" AND (LOWER(d.display_name) LIKE ? OR LOWER(d.description) LIKE ? OR LOWER(COALESCE(e.extracted_text,'')) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
        }

        long total = countQuery(
                """
                SELECT COUNT(*)
                FROM documents d
                LEFT JOIN document_versions v ON v.id = d.current_version_id
                LEFT JOIN document_extraction_metadata e ON e.document_id = d.id
                """ + where,
                params);

        String defaultSort = "recent".equals(normalizedView) ? "lastAccessedAt" : "updatedAt";
        String defaultDir = "recent".equals(normalizedView) ? "desc" : "desc";
        String sortKey = pageRequest.sortBy() != null ? pageRequest.sortBy() : defaultSort;
        String dir = pageRequest.sortBy() != null ? pageRequest.direction().name() : defaultDir;
        String orderBy = resolveOrderBy(sortKey, dir);

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(pageRequest.size());
        pageParams.add(pageRequest.offset());

        List<DocumentSummary> items = jdbc.query(
                SUMMARY_SELECT + where + " ORDER BY " + orderBy + " LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapSummary(rs),
                pageParams.toArray());
        return Pagination.PageResponse.of(items, pageRequest, total);
    }

    // ==================== FTS5 SEARCH ====================

    public void upsertSearchIndex(DocumentSummary doc, String extractedText) {
        deleteSearchIndex(doc.id());
        if (doc.archivedAt() != null) {
            return;
        }
        String body = (doc.description() + "\n" + (extractedText != null ? extractedText : "")).trim();
        String tagsText = String.join(" ",
                doc.categoryName() != null ? doc.categoryName() : "",
                doc.folderName() != null ? doc.folderName() : "",
                String.join(" ", doc.tags()));
        jdbc.update(
                "INSERT INTO search_index (entity_type, entity_id, title, body, tags_text) VALUES ('DOCUMENT', ?, ?, ?, ?)",
                doc.id(), doc.displayName(), body, tagsText.trim());
    }

    public void deleteSearchIndex(String documentId) {
        jdbc.update("DELETE FROM search_index WHERE entity_type = 'DOCUMENT' AND entity_id = ?", documentId);
    }

    public Pagination.PageResponse<DocumentSummary> searchFts(
            String rawQuery,
            String categoryId,
            String folderId,
            String fileExtension,
            Pagination.PageRequest pageRequest) {
        String matchExpr = buildFtsMatchExpression(rawQuery);
        if (matchExpr == null) {
            return listDocuments("all", folderId, categoryId, null, fileExtension, null, pageRequest);
        }

        StringBuilder where = new StringBuilder("""
                FROM search_index si
                JOIN documents d ON d.id = si.entity_id AND si.entity_type = 'DOCUMENT'
                LEFT JOIN document_folders f ON f.id = d.folder_id
                LEFT JOIN document_categories c ON c.id = d.category_id
                LEFT JOIN document_versions v ON v.id = d.current_version_id
                LEFT JOIN document_extraction_metadata e ON e.document_id = d.id
                WHERE search_index MATCH ? AND d.archived_at IS NULL
                """);
        List<Object> params = new ArrayList<>();
        params.add(matchExpr);

        if (categoryId != null && !categoryId.isBlank()) {
            where.append(" AND d.category_id = ?");
            params.add(categoryId.trim());
        }
        if (folderId != null && !folderId.isBlank()) {
            where.append(" AND d.folder_id = ?");
            params.add(folderId.trim());
        }
        if (fileExtension != null && !fileExtension.isBlank()) {
            where.append(" AND LOWER(v.file_extension) = LOWER(?)");
            params.add(fileExtension.trim());
        }

        long total = countQuery("SELECT COUNT(*) " + where, params);
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(pageRequest.size());
        pageParams.add(pageRequest.offset());

        List<DocumentSummary> items = jdbc.query(
                """
                SELECT d.*,
                       f.name AS folder_name,
                       c.name AS category_name,
                       v.version_number AS current_version_number,
                       v.original_filename,
                       v.mime_type,
                       v.file_extension,
                       v.file_size_bytes,
                       v.sha256_checksum,
                       v.page_count,
                       COALESCE(e.status, 'NOT_APPLICABLE') AS extraction_status,
                       (SELECT COUNT(*) FROM document_references r WHERE r.document_id = d.id) AS reference_count
                """ + where + " ORDER BY bm25(search_index), d.updated_at DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapSummary(rs),
                pageParams.toArray());
        return Pagination.PageResponse.of(items, pageRequest, total);
    }

    private static String buildFtsMatchExpression(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String[] tokens = raw.trim().split("\\s+");
        List<String> terms = new ArrayList<>();
        for (String tok : tokens) {
            String cleaned = tok.replace("\"", "").replaceAll("[\\p{Cntrl}]", "").trim();
            if (!cleaned.isEmpty()) {
                terms.add("\"" + cleaned + "\"*");
            }
        }
        return terms.isEmpty() ? null : String.join(" ", terms);
    }

    // ==================== VERSIONS ====================

    public void insertVersion(DocumentVersion v) {
        jdbc.update("""
                INSERT INTO document_versions (
                    id, document_id, version_number, original_filename, storage_ref,
                    mime_type, file_extension, file_size_bytes, sha256_checksum,
                    page_count, change_note, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                v.id(), v.documentId(), v.versionNumber(), v.originalFilename(), v.storageRef(),
                v.mimeType(), v.fileExtension(), v.fileSizeBytes(), v.sha256Checksum(),
                v.pageCount(), v.changeNote(), v.createdAt().toString());
    }

    public int nextVersionNumber(String documentId) {
        Integer max = jdbc.queryForObject(
                "SELECT COALESCE(MAX(version_number), 0) FROM document_versions WHERE document_id = ?",
                Integer.class,
                documentId);
        return (max != null ? max : 0) + 1;
    }

    public List<DocumentVersion> listVersions(String documentId, String currentVersionId) {
        return jdbc.query(
                "SELECT * FROM document_versions WHERE document_id = ? ORDER BY version_number DESC",
                (rs, rowNum) -> new DocumentVersion(
                        rs.getString("id"),
                        rs.getString("document_id"),
                        rs.getInt("version_number"),
                        rs.getString("original_filename"),
                        rs.getString("storage_ref"),
                        rs.getString("mime_type"),
                        rs.getString("file_extension"),
                        rs.getLong("file_size_bytes"),
                        rs.getString("sha256_checksum"),
                        getNullableInt(rs, "page_count"),
                        rs.getString("change_note"),
                        rs.getString("id").equals(currentVersionId),
                        Instant.parse(rs.getString("created_at"))),
                documentId);
    }

    public Optional<DocumentVersion> findVersionById(String documentId, String versionId, String currentVersionId) {
        List<DocumentVersion> rows = jdbc.query(
                "SELECT * FROM document_versions WHERE document_id = ? AND id = ?",
                (rs, rowNum) -> new DocumentVersion(
                        rs.getString("id"),
                        rs.getString("document_id"),
                        rs.getInt("version_number"),
                        rs.getString("original_filename"),
                        rs.getString("storage_ref"),
                        rs.getString("mime_type"),
                        rs.getString("file_extension"),
                        rs.getLong("file_size_bytes"),
                        rs.getString("sha256_checksum"),
                        getNullableInt(rs, "page_count"),
                        rs.getString("change_note"),
                        rs.getString("id").equals(currentVersionId),
                        Instant.parse(rs.getString("created_at"))),
                documentId, versionId);
        return rows.stream().findFirst();
    }

    public long countReferencesToStorageRef(String storageRef) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM document_versions WHERE storage_ref = ?",
                Long.class,
                storageRef);
        return count != null ? count : 0L;
    }

    // ==================== FOLDERS ====================

    public void insertFolder(String id, String name, String parentFolderId, Instant now) {
        jdbc.update("""
                INSERT INTO document_folders (id, name, parent_folder_id, archived_at, created_at, updated_at)
                VALUES (?, ?, ?, NULL, ?, ?)
                """,
                id, name, parentFolderId, now.toString(), now.toString());
    }

    public void updateFolder(String id, String name, String parentFolderId, Instant archivedAt, Instant now) {
        jdbc.update("""
                UPDATE document_folders
                SET name = ?, parent_folder_id = ?, archived_at = ?, updated_at = ?
                WHERE id = ?
                """,
                name, parentFolderId, archivedAt != null ? archivedAt.toString() : null, now.toString(), id);
    }

    public void deleteFolderById(String id) {
        jdbc.update("DELETE FROM document_folders WHERE id = ?", id);
    }

    public Optional<DocumentFolder> findFolderById(String id) {
        List<DocumentFolder> rows = jdbc.query("""
                SELECT f.*,
                       (SELECT COUNT(*) FROM documents d WHERE d.folder_id = f.id AND d.archived_at IS NULL) AS doc_count
                FROM document_folders f
                WHERE f.id = ?
                """,
                (rs, rowNum) -> mapFolder(rs),
                id);
        return rows.stream().findFirst();
    }

    public List<DocumentFolder> listFolders(boolean includeArchived) {
        String where = includeArchived ? "" : " WHERE f.archived_at IS NULL";
        return jdbc.query("""
                SELECT f.*,
                       (SELECT COUNT(*) FROM documents d WHERE d.folder_id = f.id AND d.archived_at IS NULL) AS doc_count
                FROM document_folders f
                """ + where + " ORDER BY f.name COLLATE NOCASE ASC",
                (rs, rowNum) -> mapFolder(rs));
    }

    public long countDocumentsInFolder(String folderId) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM documents WHERE folder_id = ?",
                Long.class,
                folderId);
        return count != null ? count : 0L;
    }

    public long countChildFolders(String folderId) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM document_folders WHERE parent_folder_id = ?",
                Long.class,
                folderId);
        return count != null ? count : 0L;
    }

    // ==================== CATEGORIES ====================

    public List<DocumentCategory> listCategories() {
        return jdbc.query("""
                SELECT c.*,
                       (SELECT COUNT(*) FROM documents d WHERE d.category_id = c.id AND d.archived_at IS NULL) AS doc_count
                FROM document_categories c
                ORDER BY c.is_system DESC, c.name COLLATE NOCASE ASC
                """,
                (rs, rowNum) -> mapCategory(rs));
    }

    public Optional<DocumentCategory> findCategoryById(String id) {
        List<DocumentCategory> rows = jdbc.query("""
                SELECT c.*,
                       (SELECT COUNT(*) FROM documents d WHERE d.category_id = c.id AND d.archived_at IS NULL) AS doc_count
                FROM document_categories c
                WHERE c.id = ?
                """,
                (rs, rowNum) -> mapCategory(rs),
                id);
        return rows.stream().findFirst();
    }

    public Optional<DocumentCategory> findCategoryByName(String name) {
        List<DocumentCategory> rows = jdbc.query("""
                SELECT c.*,
                       (SELECT COUNT(*) FROM documents d WHERE d.category_id = c.id AND d.archived_at IS NULL) AS doc_count
                FROM document_categories c
                WHERE LOWER(c.name) = LOWER(?)
                """,
                (rs, rowNum) -> mapCategory(rs),
                name);
        return rows.stream().findFirst();
    }

    public void insertCategory(String id, String name, Instant now) {
        jdbc.update(
                "INSERT INTO document_categories (id, name, is_system, created_at, updated_at) VALUES (?, ?, 0, ?, ?)",
                id, name, now.toString(), now.toString());
    }

    public void updateCategoryName(String id, String name, Instant now) {
        jdbc.update(
                "UPDATE document_categories SET name = ?, updated_at = ? WHERE id = ?",
                name, now.toString(), id);
    }

    // ==================== TAGS ====================

    public List<String> listTagsForDocument(String documentId) {
        return jdbc.query(
                """
                SELECT dt.name
                FROM document_tags dt
                JOIN document_tag_assignments dta ON dta.tag_id = dt.id
                WHERE dta.document_id = ?
                ORDER BY dt.name COLLATE NOCASE ASC
                """,
                (rs, rowNum) -> rs.getString("name"),
                documentId);
    }

    public void replaceTagsForDocument(String documentId, List<String> normalizedTags, Instant now) {
        jdbc.update("DELETE FROM document_tag_assignments WHERE document_id = ?", documentId);
        for (String tagName : normalizedTags) {
            List<String> existing = jdbc.query(
                    "SELECT id FROM document_tags WHERE LOWER(name) = LOWER(?)",
                    (rs, rowNum) -> rs.getString("id"),
                    tagName);
            String tagId;
            if (existing.isEmpty()) {
                tagId = TimeAndIdConfiguration.newEntityId();
                jdbc.update(
                        "INSERT INTO document_tags (id, name, created_at) VALUES (?, ?, ?)",
                        tagId, tagName, now.toString());
            } else {
                tagId = existing.get(0);
            }
            jdbc.update(
                    "INSERT OR IGNORE INTO document_tag_assignments (document_id, tag_id) VALUES (?, ?)",
                    documentId, tagId);
        }
    }

    // ==================== EXTRACTION METADATA ====================

    public void upsertExtraction(DocumentExtractionInfo info) {
        jdbc.update("""
                INSERT INTO document_extraction_metadata (
                    document_id, version_id, status, method, extracted_text, extracted_text_length,
                    page_count, error_code, error_message, extracted_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(document_id) DO UPDATE SET
                    version_id = excluded.version_id,
                    status = excluded.status,
                    method = excluded.method,
                    extracted_text = excluded.extracted_text,
                    extracted_text_length = excluded.extracted_text_length,
                    page_count = excluded.page_count,
                    error_code = excluded.error_code,
                    error_message = excluded.error_message,
                    extracted_at = excluded.extracted_at,
                    updated_at = excluded.updated_at
                """,
                info.documentId(), info.versionId(), info.status().name(), info.method().name(),
                info.extractedText(), info.extractedTextLength(), info.pageCount(),
                info.errorCode(), info.errorMessage(),
                info.extractedAt() != null ? info.extractedAt().toString() : null,
                info.updatedAt().toString());
    }

    public Optional<DocumentExtractionInfo> findExtractionByDocumentId(String documentId) {
        List<DocumentExtractionInfo> rows = jdbc.query(
                "SELECT * FROM document_extraction_metadata WHERE document_id = ?",
                (rs, rowNum) -> new DocumentExtractionInfo(
                        rs.getString("document_id"),
                        rs.getString("version_id"),
                        ExtractionStatus.valueOf(rs.getString("status")),
                        ExtractionMethod.valueOf(rs.getString("method")),
                        rs.getString("extracted_text"),
                        rs.getInt("extracted_text_length"),
                        getNullableInt(rs, "page_count"),
                        rs.getString("error_code"),
                        rs.getString("error_message"),
                        parseNullableInstant(rs.getString("extracted_at")),
                        Instant.parse(rs.getString("updated_at"))),
                documentId);
        return rows.stream().findFirst();
    }

    // ==================== REFERENCES ====================

    public void insertReference(DocumentReference ref) {
        jdbc.update("""
                INSERT INTO document_references (id, document_id, target_type, target_id, target_label, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                ref.id(), ref.documentId(), ref.targetType().name(), ref.targetId(),
                ref.targetLabel(), ref.createdAt().toString());
    }

    public List<DocumentReference> listReferences(String documentId) {
        return jdbc.query(
                "SELECT * FROM document_references WHERE document_id = ? ORDER BY created_at DESC",
                (rs, rowNum) -> new DocumentReference(
                        rs.getString("id"),
                        rs.getString("document_id"),
                        ReferenceTargetType.valueOf(rs.getString("target_type")),
                        rs.getString("target_id"),
                        rs.getString("target_label"),
                        Instant.parse(rs.getString("created_at"))),
                documentId);
    }

    public int deleteReference(String documentId, String referenceId) {
        return jdbc.update(
                "DELETE FROM document_references WHERE document_id = ? AND id = ?",
                documentId, referenceId);
    }

    public boolean referenceExists(String documentId, ReferenceTargetType targetType, String targetId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM document_references WHERE document_id = ? AND target_type = ? AND target_id = ?",
                Integer.class,
                documentId, targetType.name(), targetId);
        return count != null && count > 0;
    }

    // ==================== AUDIT LOG ====================

    public void insertAudit(String documentId, String action, String summary, Instant now) {
        jdbc.update(
                "INSERT INTO document_audit_log (id, document_id, action, summary, created_at) VALUES (?, ?, ?, ?, ?)",
                TimeAndIdConfiguration.newEntityId(), documentId, action, summary, now.toString());
    }

    public List<DocumentAuditEntry> listAuditLog(String documentId) {
        return jdbc.query(
                "SELECT * FROM document_audit_log WHERE document_id = ? ORDER BY created_at DESC LIMIT 50",
                (rs, rowNum) -> new DocumentAuditEntry(
                        rs.getString("id"),
                        rs.getString("document_id"),
                        rs.getString("action"),
                        rs.getString("summary"),
                        Instant.parse(rs.getString("created_at"))),
                documentId);
    }

    // ==================== STORAGE OVERVIEW ====================

    public StorageOverview getStorageOverview() {
        long totalDocs = countQuery("SELECT COUNT(*) FROM documents", List.of());
        long totalVersions = countQuery("SELECT COUNT(*) FROM document_versions", List.of());
        long activeDocs = countQuery("SELECT COUNT(*) FROM documents WHERE archived_at IS NULL", List.of());
        long archivedDocs = countQuery("SELECT COUNT(*) FROM documents WHERE archived_at IS NOT NULL", List.of());
        long starredDocs = countQuery("SELECT COUNT(*) FROM documents WHERE archived_at IS NULL AND is_starred = 1", List.of());

        Long totalBytes = jdbc.queryForObject(
                "SELECT COALESCE(SUM(file_size_bytes), 0) FROM document_versions",
                Long.class);

        List<StorageTypeBreakdown> byType = jdbc.query("""
                SELECT COALESCE(v.file_extension, 'unknown') AS ext,
                       COALESCE(v.mime_type, 'application/octet-stream') AS mime,
                       COUNT(DISTINCT d.id) AS doc_count,
                       COALESCE(SUM(v.file_size_bytes), 0) AS total_bytes
                FROM documents d
                LEFT JOIN document_versions v ON v.id = d.current_version_id
                GROUP BY ext, mime
                ORDER BY total_bytes DESC
                """,
                (rs, rowNum) -> new StorageTypeBreakdown(
                        rs.getString("ext"),
                        rs.getString("mime"),
                        rs.getLong("doc_count"),
                        rs.getLong("total_bytes")));

        List<StorageCategoryBreakdown> byCategory = jdbc.query("""
                SELECT COALESCE(c.id, 'uncategorized') AS cat_id,
                       COALESCE(c.name, 'Uncategorized') AS cat_name,
                       COUNT(DISTINCT d.id) AS doc_count,
                       COALESCE(SUM(v.file_size_bytes), 0) AS total_bytes
                FROM documents d
                LEFT JOIN document_categories c ON c.id = d.category_id
                LEFT JOIN document_versions v ON v.id = d.current_version_id
                GROUP BY cat_id, cat_name
                ORDER BY total_bytes DESC
                """,
                (rs, rowNum) -> new StorageCategoryBreakdown(
                        rs.getString("cat_id"),
                        rs.getString("cat_name"),
                        rs.getLong("doc_count"),
                        rs.getLong("total_bytes")));

        long dupGroups = countQuery("""
                SELECT COUNT(*) FROM (
                    SELECT v.sha256_checksum
                    FROM documents d
                    JOIN document_versions v ON v.id = d.current_version_id
                    WHERE d.archived_at IS NULL
                    GROUP BY v.sha256_checksum
                    HAVING COUNT(*) > 1
                )
                """, List.of());

        Long dupExtraBytes = jdbc.queryForObject("""
                SELECT COALESCE(SUM(extra_bytes), 0) FROM (
                    SELECT (COUNT(*) - 1) * MIN(v.file_size_bytes) AS extra_bytes
                    FROM documents d
                    JOIN document_versions v ON v.id = d.current_version_id
                    WHERE d.archived_at IS NULL
                    GROUP BY v.sha256_checksum
                    HAVING COUNT(*) > 1
                )
                """, Long.class);

        return new StorageOverview(
                totalDocs,
                totalVersions,
                totalBytes != null ? totalBytes : 0L,
                activeDocs,
                archivedDocs,
                starredDocs,
                dupGroups,
                dupExtraBytes != null ? dupExtraBytes : 0L,
                "Local Vault (vault/documents)",
                "Totals reflect persisted document versions stored in the DayFlow Zero local vault.",
                byType,
                byCategory);
    }

    // ==================== MAPPERS & HELPERS ====================

    private DocumentSummary mapSummary(ResultSet rs) throws SQLException {
        String id = rs.getString("id");
        String ext = rs.getString("file_extension");
        String mime = rs.getString("mime_type");
        SupportedFileFormat fmt = SupportedFileFormat.fromMimeOrExtension(mime, "file." + ext);
        return new DocumentSummary(
                id,
                rs.getString("display_name"),
                rs.getString("description"),
                rs.getString("folder_id"),
                rs.getString("folder_name"),
                rs.getString("category_id"),
                rs.getString("category_name"),
                rs.getString("current_version_id"),
                rs.getInt("current_version_number"),
                rs.getString("original_filename"),
                mime,
                ext,
                rs.getLong("file_size_bytes"),
                rs.getString("sha256_checksum"),
                getNullableInt(rs, "page_count"),
                DocumentSourceType.valueOf(rs.getString("source_type")),
                rs.getString("source_inbox_item_id"),
                rs.getInt("is_starred") == 1,
                fmt != null && fmt.previewable(),
                ExtractionStatus.valueOf(rs.getString("extraction_status")),
                listTagsForDocument(id),
                rs.getLong("reference_count"),
                parseNullableInstant(rs.getString("last_accessed_at")),
                parseNullableInstant(rs.getString("archived_at")),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at")));
    }

    private static DocumentFolder mapFolder(ResultSet rs) throws SQLException {
        return new DocumentFolder(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("parent_folder_id"),
                rs.getLong("doc_count"),
                parseNullableInstant(rs.getString("archived_at")),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at")));
    }

    private static DocumentCategory mapCategory(ResultSet rs) throws SQLException {
        return new DocumentCategory(
                rs.getString("id"),
                rs.getString("name"),
                rs.getInt("is_system") == 1,
                rs.getLong("doc_count"),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at")));
    }

    private long countQuery(String sql, List<Object> params) {
        Long count = jdbc.queryForObject(sql, Long.class, params.toArray());
        return count != null ? count : 0L;
    }

    private static String resolveOrderBy(String requestedSort, String dir) {
        String col = (requestedSort != null && SORT_COLUMNS.containsKey(requestedSort))
                ? SORT_COLUMNS.get(requestedSort)
                : SORT_COLUMNS.get("updatedAt");
        String direction = "asc".equalsIgnoreCase(dir) ? "ASC" : "DESC";
        return col + " " + direction + ", d.created_at DESC";
    }

    private static Instant parseNullableInstant(String raw) {
        return (raw == null || raw.isBlank()) ? null : Instant.parse(raw);
    }

    private static Integer getNullableInt(ResultSet rs, String col) throws SQLException {
        int val = rs.getInt(col);
        return rs.wasNull() ? null : val;
    }
}
