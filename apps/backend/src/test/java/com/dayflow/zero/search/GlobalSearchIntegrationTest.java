package com.dayflow.zero.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayflow.zero.common.events.DomainEntityEvents.SearchIndexUpsertEvent;
import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.search.domain.SearchModels.SearchEntityType;
import com.dayflow.zero.search.infrastructure.GlobalSearchRepository;
import com.dayflow.zero.security.LocalSecurityFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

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

        System.out.printf("SEARCH_BENCHMARK: rows=5400 indexMs=%d exactQueryMs=%d bodyFilteredQueryMs=%d singleUpdateMs=%d%n",
                indexMs, exactMs, bodyMs, updateMs);

        // Clean up benchmark rows so other tests remain unaffected
        searchRepository.clearAll();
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
