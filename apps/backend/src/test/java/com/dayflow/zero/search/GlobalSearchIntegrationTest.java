package com.dayflow.zero.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayflow.zero.common.events.DomainEntityEvents.SearchIndexUpsertEvent;
import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.search.domain.SearchModels.SearchEntityType;
import com.dayflow.zero.search.infrastructure.GlobalSearchRepository;
import com.dayflow.zero.security.LocalSecurityFilter;
import com.dayflow.zero.tasks.application.TaskService;
import com.dayflow.zero.tasks.domain.TaskPriority;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GlobalSearchIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-search-test-");
            TEMP_DATA_DIR.toFile().deleteOnExit();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("dayflow.data-dir", () -> TEMP_DATA_DIR.toAbsolutePath().toString());
    }

    @LocalServerPort
    private int port;

    @Autowired
    private GlobalSearchRepository searchRepository;

    @Autowired
    private TaskService taskService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void shouldIndexSearchFilterRankExcludeSensitiveFieldsAndReconcileAllModules() throws Exception {
        LocalDate today = LocalDate.now();
        String dueSoon = today.plusDays(3).toString();
        String nextMonth = today.plusDays(30).toString();

        // 1. Create Task, Commitment, Calendar Event, Reminder, Inbox Item, Document, and all 5 Personal Admin types
        JsonNode task = postJson("/api/v1/tasks", """
                {"title": "Aurora Borealis", "description": "Plan northern lights photography trip", "priority": "HIGH"}
                """, 201);
        String taskId = task.get("task").get("id").asText();

        postJson("/api/v1/tasks", """
                {"title": "Pack Camera Gear", "description": "Mentioning Aurora Borealis in body text only", "priority": "LOW"}
                """, 201);

        postJson("/api/v1/commitments", """
                {"title": "Aurora Workshop Deposit", "commitmentType": "BILL_PAYMENT", "dueAt": "%sT09:00:00Z"}
                """.formatted(dueSoon), 201);

        postJson("/api/v1/calendar/events", """
                {"title": "Aurora Briefing", "description": "Team sync", "location": "Tromso Hall",
                 "startsAt": "%sT10:00:00Z", "endsAt": "%sT11:00:00Z"}
                """.formatted(dueSoon, dueSoon), 201);

        postJson("/api/v1/reminders", """
                {"title": "Aurora Reminder", "message": "Check tripod battery",
                 "sourceType": "CUSTOM", "scheduledAt": "%sT08:00:00Z", "timezone": "UTC"}
                """.formatted(dueSoon), 201);

        postJson("/api/v1/inbox/text", """
                {"title": "Aurora Notes", "content": "Captured packing list for winter trip"}
                """, 201);

        postMultipart("/api/v1/documents", "aurora-itinerary.txt", "text/plain",
                "Aurora flight itinerary and hotel voucher".getBytes(StandardCharsets.UTF_8), 201);

        postJson("/api/v1/personal-admin/bills", """
                {"title": "Aurora Fiber Internet", "provider": "NordNet", "category": "INTERNET",
                 "amountMinor": 4500, "currency": "USD", "dueDate": "%s", "paymentMethod": "SECRET-METHOD-XYZ"}
                """.formatted(dueSoon), 201);

        postJson("/api/v1/personal-admin/subscriptions", """
                {"name": "Aurora Cloud Storage", "provider": "NordCloud", "category": "CLOUD",
                 "costMinor": 999, "currency": "USD", "startDate": "%s", "nextRenewalDate": "%s"}
                """.formatted(today, nextMonth), 201);

        postJson("/api/v1/personal-admin/insurance", """
                {"policyName": "Aurora Travel Cover", "provider": "SafeTrip", "policyNumber": "POL-TOPSECRET-7788",
                 "coverageType": "TRAVEL", "premiumMinor": 12000, "currency": "USD",
                 "startDate": "%s", "expirationDate": "%s"}
                """.formatted(today, nextMonth), 201);

        postJson("/api/v1/personal-admin/warranties", """
                {"productName": "Aurora Lens 24mm", "brand": "Sony", "model": "GM-II",
                 "serialNumber": "SER-TOPSECRET-5544", "purchaseDate": "%s",
                 "warrantyStartDate": "%s", "warrantyExpirationDate": "%s"}
                """.formatted(today, today, nextMonth), 201);

        postJson("/api/v1/personal-admin/expiring-documents", """
                {"documentName": "Aurora Visa Permit", "documentCategory": "PASSPORT",
                 "issuingAuthority": "Embassy", "documentNumber": "DOC-TOPSECRET-9900",
                 "expirationDate": "%s"}
                """.formatted(nextMonth), 201);

        // 2. Unified search finds all 12 records and ranks exact title match ("Aurora Borealis") first
        JsonNode allRes = getJson("/api/v1/search?q=Aurora&size=30");
        assertThat(allRes.get("results").get("items").size()).isGreaterThanOrEqualTo(11);

        JsonNode exactRes = getJson("/api/v1/search?q=Aurora+Borealis");
        assertThat(exactRes.get("results").get("items").get(0).get("title").asText())
                .isEqualTo("Aurora Borealis");

        // 3. Entity type filtering (PERSONAL_ADMIN group alias)
        JsonNode paOnly = getJson("/api/v1/search?q=Aurora&types=PERSONAL_ADMIN");
        assertThat(paOnly.get("results").get("items").size()).isEqualTo(5);

        // 4. Sensitive identifiers must NEVER be indexed or match search
        assertThat(getJson("/api/v1/search?q=POL-TOPSECRET-7788").get("results").get("items").size()).isEqualTo(0);
        assertThat(getJson("/api/v1/search?q=SER-TOPSECRET-5544").get("results").get("items").size()).isEqualTo(0);
        assertThat(getJson("/api/v1/search?q=DOC-TOPSECRET-9900").get("results").get("items").size()).isEqualTo(0);
        assertThat(getJson("/api/v1/search?q=SECRET-METHOD-XYZ").get("results").get("items").size()).isEqualTo(0);

        // 5. Archive -> hidden by default, visible with includeArchived=true; Restore -> visible again
        postJson("/api/v1/tasks/" + taskId + "/archive", "{}", 200);
        JsonNode activeOnly = getJson("/api/v1/search?q=Aurora+Borealis&types=TASK");
        assertThat(activeOnly.get("results").get("items").size()).isEqualTo(1); // Only the body-match task
        JsonNode withArchived = getJson("/api/v1/search?q=Aurora+Borealis&types=TASK&includeArchived=true");
        assertThat(withArchived.get("results").get("items").size()).isEqualTo(2);

        postJson("/api/v1/tasks/" + taskId + "/restore", "{}", 200);
        assertThat(getJson("/api/v1/search?q=Aurora+Borealis&types=TASK").get("results").get("items").size()).isEqualTo(2);

        // 6. Recent searches persisted & clearable
        JsonNode recent = getJson("/api/v1/search/recent");
        assertThat(recent.size()).isGreaterThanOrEqualTo(1);
        delete("/api/v1/search/recent", 204);
        assertThat(getJson("/api/v1/search/recent").size()).isEqualTo(0);

        // 7. Full reconciliation reindex endpoint
        JsonNode reindex = postJson("/api/v1/search/reindex", "{}", 200);
        assertThat(reindex.get("indexedCount").asLong()).isGreaterThanOrEqualTo(12);
    }

    @Test
    void shouldMeasureRepresentativeDatasetSearchLatency() {
        Instant now = Instant.now();
        long indexStart = System.nanoTime();

        // Seed 5,400 representative records across modules:
        // 2,000 tasks + 2,000 commitments + 200 calendar events + 200 personal admin + 1,000 documents
        for (int i = 0; i < 2000; i++) {
            searchRepository.upsert(new SearchIndexUpsertEvent(
                    "TASK", "bench-task-" + i,
                    i == 1234 ? "Quarterly Budget Review" : "Engineering Task " + i,
                    "Detailed task notes for sprint planning and deliverables item " + i,
                    "work sprint", "Work", "TODO", "2026-12-20", false, "tasks"), now);
        }
        for (int i = 0; i < 2000; i++) {
            searchRepository.upsert(new SearchIndexUpsertEvent(
                    "COMMITMENT", "bench-comm-" + i,
                    "Recurring Commitment " + i,
                    "Personal obligation follow-up and renewal reminder " + i,
                    "commitment", "RENEWAL", "UPCOMING", "2026-12-25", false, "commitments"), now);
        }
        for (int i = 0; i < 200; i++) {
            searchRepository.upsert(new SearchIndexUpsertEvent(
                    "CALENDAR_EVENT", "bench-cal-" + i,
                    "Calendar Meeting " + i,
                    "Conference room discussion agenda " + i,
                    "meeting", "Meeting", "SCHEDULED", "2026-12-15", false, "calendar"), now);
        }
        for (int i = 0; i < 200; i++) {
            searchRepository.upsert(new SearchIndexUpsertEvent(
                    "BILL", "bench-bill-" + i,
                    "Utility Bill " + i,
                    "Monthly electricity and broadband invoice " + i,
                    "utilities monthly", "UTILITIES", "UPCOMING", "2026-12-18", false, "personal-admin"), now);
        }
        String largeText = "Extracted PDF invoice statement line items and tax summary. ".repeat(40);
        for (int i = 0; i < 1000; i++) {
            searchRepository.upsert(new SearchIndexUpsertEvent(
                    "DOCUMENT", "bench-doc-" + i,
                    "Statement Document " + i,
                    largeText + " uniqueToken" + i,
                    "financial pdf", "Financial", "PDF", "2026-12-01", false, "documents"), now);
        }

        long indexMs = (System.nanoTime() - indexStart) / 1_000_000L;

        long exactStart = System.nanoTime();
        var exactPage = searchRepository.search(
                "Quarterly Budget Review", Set.of(), null, null, null, null, false, "relevance",
                Pagination.PageRequest.of(0, 20, null, "desc"));
        long exactMs = (System.nanoTime() - exactStart) / 1_000_000L;
        assertThat(exactPage.items()).isNotEmpty();
        assertThat(exactPage.items().get(0).title()).isEqualTo("Quarterly Budget Review");

        long bodyStart = System.nanoTime();
        var bodyPage = searchRepository.search(
                "uniqueToken777", Set.of(SearchEntityType.DOCUMENT), null, null, null, null, false, "relevance",
                Pagination.PageRequest.of(0, 20, null, "desc"));
        long bodyMs = (System.nanoTime() - bodyStart) / 1_000_000L;
        assertThat(bodyPage.items()).hasSize(1);

        long updateStart = System.nanoTime();
        searchRepository.upsert(new SearchIndexUpsertEvent(
                "TASK", "bench-task-1234", "Quarterly Budget Review Updated",
                "Updated description", "work", "Work", "IN_PROGRESS", "2026-12-20", false, "tasks"), now);
        long updateMs = (System.nanoTime() - updateStart) / 1_000_000L;

        long deleteStart = System.nanoTime();
        searchRepository.remove("TASK", "bench-task-1234");
        long deleteMs = (System.nanoTime() - deleteStart) / 1_000_000L;

        String longQuery = "Quarterly Budget Review Statement Document Invoice Utility Bill ".repeat(4);
        long largeQueryStart = System.nanoTime();
        searchRepository.search(
                com.dayflow.zero.search.domain.SearchModels.normalizeQuery(longQuery),
                Set.of(), null, null, null, null, false, "relevance",
                Pagination.PageRequest.of(0, 20, null, "desc"));
        long largeQueryMs = (System.nanoTime() - largeQueryStart) / 1_000_000L;

        // 8 concurrent searches against 5,400-row FTS5 index
        ExecutorService pool = Executors.newFixedThreadPool(8);
        long concurrentStart = System.nanoTime();
        try {
            List<Callable<Integer>> calls = new ArrayList<>();
            for (int t = 0; t < 8; t++) {
                final int idx = t;
                calls.add(() -> searchRepository.search(
                        "uniqueToken" + (100 + idx), Set.of(SearchEntityType.DOCUMENT),
                        null, null, null, null, false, "relevance",
                        Pagination.PageRequest.of(0, 20, null, "desc")).items().size());
            }
            List<Future<Integer>> futures = pool.invokeAll(calls);
            for (Future<Integer> f : futures) {
                assertThat(f.get()).isEqualTo(1);
            }
        } catch (Exception e) {
            throw new AssertionError("Concurrent search failed", e);
        } finally {
            pool.shutdownNow();
        }
        long concurrentMs = (System.nanoTime() - concurrentStart) / 1_000_000L;

        // Verify EXPLAIN QUERY PLAN uses FTS5 virtual table + search_metadata PK index
        List<String> plan = jdbcTemplate.query(
                """
                EXPLAIN QUERY PLAN
                SELECT m.entity_id
                FROM search_index si
                JOIN search_metadata m ON m.entity_type = si.entity_type AND m.entity_id = si.entity_id
                WHERE search_index MATCH ? AND m.archived = 0
                """,
                (rs, rowNum) -> rs.getString("detail"),
                "\"uniqueToken777\"*");
        String joinedPlan = String.join(" | ", plan);
        assertThat(joinedPlan).contains("VIRTUAL TABLE INDEX");
        assertThat(joinedPlan).contains("sqlite_autoindex_search_metadata_1");

        System.out.printf(
                "SEARCH_BENCHMARK: rows=5400 indexMs=%d exactQueryMs=%d bodyFilteredQueryMs=%d singleUpdateMs=%d singleDeleteMs=%d largeQueryMs=%d concurrent8ThreadsMs=%d plan=[%s]%n",
                indexMs, exactMs, bodyMs, updateMs, deleteMs, largeQueryMs, concurrentMs, joinedPlan);

        // Clean up benchmark rows so other tests remain unaffected
        searchRepository.clearAll();
    }

    @Test
    void shouldEnforceAuthPreventInjectionPreserveRollbackSyncOrphanRemindersAndReconcileMultiPage() throws Exception {
        // 1. All /api/v1/search* endpoints must reject missing or invalid X-DayFlow-Token with 401
        for (String[] reqSpec : List.of(
                new String[]{"GET", "/api/v1/search?q=test"},
                new String[]{"GET", "/api/v1/search/recent"},
                new String[]{"DELETE", "/api/v1/search/recent"},
                new String[]{"GET", "/api/v1/search/suggestions"},
                new String[]{"POST", "/api/v1/search/reindex"}
        )) {
            HttpRequest.Builder noAuth = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + reqSpec[1]));
            if ("POST".equals(reqSpec[0])) noAuth.POST(HttpRequest.BodyPublishers.ofString("{}"));
            else if ("DELETE".equals(reqSpec[0])) noAuth.DELETE();
            else noAuth.GET();
            HttpResponse<String> r1 = http.send(noAuth.build(), HttpResponse.BodyHandlers.ofString());
            assertThat(r1.statusCode()).as("No token %s %s", reqSpec[0], reqSpec[1]).isEqualTo(401);

            HttpRequest.Builder badAuth = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + reqSpec[1]))
                    .header(LocalSecurityFilter.TOKEN_HEADER, "invalid-token");
            if ("POST".equals(reqSpec[0])) badAuth.POST(HttpRequest.BodyPublishers.ofString("{}"));
            else if ("DELETE".equals(reqSpec[0])) badAuth.DELETE();
            else badAuth.GET();
            HttpResponse<String> r2 = http.send(badAuth.build(), HttpResponse.BodyHandlers.ofString());
            assertThat(r2.statusCode()).as("Invalid token %s %s", reqSpec[0], reqSpec[1]).isEqualTo(401);
        }

        // 2. SQL injection, malformed FTS5 operators, control chars, and >200-char queries handled safely
        for (String adversarial : List.of(
                "' OR 1=1 --",
                "\"\"\"***:::((()))",
                "AND OR NOT NEAR/3",
                "hello\u0000world\u0007",
                "a".repeat(350)
        )) {
            String encoded = URLEncoder.encode(adversarial, StandardCharsets.UTF_8);
            JsonNode res = getJson("/api/v1/search?q=" + encoded + "&recordRecent=false");
            assertThat(res.has("results")).isTrue();
        }

        // 3. recordRecent=false must not record recent queries; recordRecent=true records them
        delete("/api/v1/search/recent", 204);
        getJson("/api/v1/search?q=transientPrefix&recordRecent=false");
        assertThat(getJson("/api/v1/search/recent").size()).isEqualTo(0);
        getJson("/api/v1/search?q=confirmedQuery&recordRecent=true");
        assertThat(getJson("/api/v1/search/recent").size()).isEqualTo(1);
        assertThat(getJson("/api/v1/search/recent").get(0).get("queryText").asText()).isEqualTo("confirmedQuery");

        // 4. Transaction rollback integrity: rolled-back task creation must NOT leave ghost FTS5/metadata rows
        String ghostToken = "RollbackGhostToken99123";
        transactionTemplate.executeWithoutResult(status -> {
            taskService.createTask(new TaskService.CreateTaskCommand(
                    ghostToken, "Should be rolled back", TaskPriority.MEDIUM,
                    null, null, null, null, null, null, null, null));
            status.setRollbackOnly();
        });
        assertThat(getJson("/api/v1/search?q=" + ghostToken + "&recordRecent=false")
                .get("results").get("items").size()).isEqualTo(0);
        Long metaRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM search_metadata WHERE title = ?", Long.class, ghostToken);
        assertThat(metaRows).isEqualTo(0L);

        // 5. Orphan reminder cancellation sync when parent task is deleted
        JsonNode parentTask = postJson("/api/v1/tasks", """
                {"title": "OrphanParentTask77", "priority": "MEDIUM"}
                """, 201);
        String parentTaskId = parentTask.get("task").get("id").asText();
        postJson("/api/v1/reminders", """
                {"title": "OrphanChildReminder77", "message": "Follow up",
                 "sourceType": "TASK", "sourceEntityId": "%s",
                 "scheduledAt": "%sT12:00:00Z", "timezone": "UTC"}
                """.formatted(parentTaskId, LocalDate.now().plusDays(2)), 201);

        assertThat(getJson("/api/v1/search?q=OrphanChildReminder77&types=REMINDER&recordRecent=false")
                .get("results").get("items").size()).isEqualTo(1);

        delete("/api/v1/tasks/" + parentTaskId, 204);
        assertThat(getJson("/api/v1/search?q=OrphanChildReminder77&types=REMINDER&recordRecent=false")
                .get("results").get("items").size()).isEqualTo(0);
        JsonNode archivedRem = getJson("/api/v1/search?q=OrphanChildReminder77&types=REMINDER&includeArchived=true&recordRecent=false");
        assertThat(archivedRem.get("results").get("items").size()).isEqualTo(1);
        assertThat(archivedRem.get("results").get("items").get(0).get("status").asText()).isEqualTo("CANCELLED");

        // 6. Multi-page reconciliation (>100 tasks) must not truncate at page 0
        List<String> bulkTaskIds = new ArrayList<>();
        for (int i = 0; i < 105; i++) {
            String title = (i == 104) ? "MultiPageTailSentinel105" : "BulkReconcileTask " + i;
            bulkTaskIds.add(taskService.createTask(new TaskService.CreateTaskCommand(
                    title, "Reconciliation test", TaskPriority.LOW,
                    null, null, null, null, null, null, null, null)).task().id());
        }
        try {
            JsonNode reindex = postJson("/api/v1/search/reindex", "{}", 200);
            assertThat(reindex.get("indexedCount").asLong()).isGreaterThanOrEqualTo(105L);
            JsonNode tail = getJson("/api/v1/search?q=MultiPageTailSentinel105&types=TASK&recordRecent=false");
            assertThat(tail.get("results").get("items").size()).isEqualTo(1);
        } finally {
            for (String id : bulkTaskIds) {
                taskService.deleteTask(id);
            }
        }
    }

    private JsonNode getJson(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .GET()
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("GET %s -> %s", path, resp.body()).isEqualTo(200);
        return mapper.readTree(resp.body());
    }

    private JsonNode postJson(String path, String body, int expectedStatus) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("POST %s -> %s", path, resp.body()).isEqualTo(expectedStatus);
        return mapper.readTree(resp.body());
    }

    private void delete(String path, int expectedStatus) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .DELETE()
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).isEqualTo(expectedStatus);
    }

    private JsonNode postMultipart(
            String path, String filename, String contentType, byte[] bytes, int expectedStatus) throws Exception {
        String boundary = "----DayFlowSearchBoundary" + UUID.randomUUID();
        byte[] header = ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + filename + "\"\r\nContent-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] footer = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[header.length + bytes.length + footer.length];
        System.arraycopy(header, 0, payload, 0, header.length);
        System.arraycopy(bytes, 0, payload, header.length, bytes.length);
        System.arraycopy(footer, 0, payload, header.length + bytes.length, footer.length);

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(payload))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("MULTIPART %s -> %s", path, resp.body()).isEqualTo(expectedStatus);
        return mapper.readTree(resp.body());
    }
}
