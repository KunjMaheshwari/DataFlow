package com.dayflow.zero.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayflow.zero.security.LocalSecurityFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AnalyticsIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-analytics-test-");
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
    private JdbcTemplate jdbcTemplate;

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void shouldComputeEmptyDailyWeeklyMonthlyTimezoneInsightsAndLargeDatasetPerformance() throws Exception {
        // 1. Empty dataset state (clear empty flags, zero invented metrics)
        JsonNode emptyOverview = getJson("/api/v1/analytics/overview?timezone=UTC");
        assertThat(emptyOverview.get("hasData").asBoolean()).isFalse();
        assertThat(emptyOverview.get("totalTasks").asLong()).isEqualTo(0L);
        assertThat(emptyOverview.get("completionPercentage").asDouble()).isEqualTo(0.0);

        JsonNode emptyInsights = getJson("/api/v1/analytics/insights?timezone=UTC");
        assertThat(emptyInsights.get("sufficientData").asBoolean()).isFalse();
        assertThat(emptyInsights.get("emptyStateMessage").asText()).isNotBlank();

        // 2. Create real tasks, overdue task, completed task, commitment, and bill
        JsonNode cat = postJson("/api/v1/task-categories", """
                {"name": "Engineering", "description": "Dev tasks"}
                """, 201);
        String catId = cat.get("id").asText();

        JsonNode t1 = postJson("/api/v1/tasks", """
                {"title": "Ship Analytics API", "priority": "HIGH", "categoryId": "%s"}
                """.formatted(catId), 201);
        String t1Id = t1.get("task").get("id").asText();
        postJson("/api/v1/tasks/" + t1Id + "/complete", "{}", 200);

        // Overdue task (due 2 days ago)
        Instant twoDaysAgo = Instant.now().minus(2, ChronoUnit.DAYS);
        postJson("/api/v1/tasks", """
                {"title": "Overdue Review", "priority": "URGENT", "categoryId": "%s", "dueAt": "%s"}
                """.formatted(catId, twoDaysAgo.toString()), 201);

        // Pending task due tomorrow
        postJson("/api/v1/tasks", """
                {"title": "Tomorrow Plan", "priority": "MEDIUM", "dueAt": "%s"}
                """.formatted(Instant.now().plus(1, ChronoUnit.DAYS).toString()), 201);

        // Commitment due today
        postJson("/api/v1/commitments", """
                {"title": "Insurance Call", "commitmentType": "APPOINTMENT", "dueAt": "%s"}
                """.formatted(Instant.now().plus(1, ChronoUnit.HOURS).toString()), 201);

        // Insert a historical completed task in previous month for historical comparison
        YearMonth prevMonth = YearMonth.now(ZoneOffset.UTC).minusMonths(1);
        Instant prevMid = prevMonth.atDay(15).atStartOfDay(ZoneOffset.UTC).toInstant();
        jdbcTemplate.update("""
                INSERT INTO tasks (id, title, description, status, priority, position, completed_at, created_at, updated_at)
                VALUES (?, 'Historical Task', '', 'COMPLETED', 'MEDIUM', 0, ?, ?, ?)
                """, UUID.randomUUID().toString(), prevMid.toString(), prevMid.minus(2, ChronoUnit.HOURS).toString(), prevMid.toString());

        // 3. Overview verification (4 total: 2 completed, 2 pending, 1 overdue -> 50.0%)
        JsonNode overview = getJson("/api/v1/analytics/overview?timezone=UTC");
        assertThat(overview.get("hasData").asBoolean()).isTrue();
        assertThat(overview.get("totalTasks").asLong()).isEqualTo(4L);
        assertThat(overview.get("completedTasks").asLong()).isEqualTo(2L);
        assertThat(overview.get("pendingTasks").asLong()).isEqualTo(2L);
        assertThat(overview.get("overdueTasks").asLong()).isEqualTo(1L);
        assertThat(overview.get("completionPercentage").asDouble()).isEqualTo(50.0);
        assertThat(overview.get("activeCommitments").asLong()).isEqualTo(1L);

        // 4. Daily & Weekly & Monthly & Timezone verification
        JsonNode dailyUtc = getJson("/api/v1/analytics/daily?timezone=UTC");
        assertThat(dailyUtc.get("tasksCompletedToday").asLong()).isGreaterThanOrEqualTo(1L);
        assertThat(dailyUtc.get("tasksCreatedToday").asLong()).isGreaterThanOrEqualTo(3L);

        JsonNode dailyIst = getJson("/api/v1/analytics/daily?timezone=Asia/Kolkata");
        assertThat(dailyIst.get("timezone").asText()).isEqualTo("Asia/Kolkata");
        JsonNode dailyNy = getJson("/api/v1/analytics/daily?timezone=America/New_York");
        assertThat(dailyNy.get("timezone").asText()).isEqualTo("America/New_York");

        JsonNode weekly = getJson("/api/v1/analytics/weekly?timezone=UTC");
        assertThat(weekly.get("days").size()).isEqualTo(7);
        assertThat(weekly.get("totalCompleted").asLong()).isGreaterThanOrEqualTo(1L);

        JsonNode monthly = getJson("/api/v1/analytics/monthly?timezone=UTC");
        assertThat(monthly.get("tasksCompleted").asLong()).isGreaterThanOrEqualTo(1L);
        assertThat(monthly.get("previousMonthCompleted").asLong()).isGreaterThanOrEqualTo(1L);
        assertThat(monthly.get("weeklyTrend").size()).isBetween(4, 5);

        // 5. Insights verification
        JsonNode insights = getJson("/api/v1/analytics/insights?timezone=UTC");
        assertThat(insights.get("sufficientData").asBoolean()).isTrue();
        assertThat(insights.get("mostProductiveDay").asText()).isNotBlank();
        assertThat(insights.get("frequentlyOverdueCategories").get(0).get("categoryName").asText())
                .isEqualTo("Engineering");
        assertThat(insights.get("workloadDistribution").size()).isGreaterThanOrEqualTo(1);

        // 6. Larger dataset performance (seed 500 additional tasks)
        Instant now = Instant.now();
        for (int i = 0; i < 500; i++) {
            boolean done = i % 2 == 0;
            Instant ts = now.minus(i % 20, ChronoUnit.DAYS);
            jdbcTemplate.update("""
                    INSERT INTO tasks (id, title, description, status, priority, position, completed_at, created_at, updated_at)
                    VALUES (?, ?, '', ?, 'MEDIUM', 0, ?, ?, ?)
                    """, UUID.randomUUID().toString(), "PerfTask " + i,
                    done ? "COMPLETED" : "TODO",
                    done ? ts.toString() : null,
                    ts.minus(1, ChronoUnit.HOURS).toString(),
                    ts.toString());
        }
        long startNs = System.nanoTime();
        JsonNode perfOverview = getJson("/api/v1/analytics/overview?timezone=UTC");
        JsonNode perfWeekly = getJson("/api/v1/analytics/weekly?timezone=UTC");
        JsonNode perfMonthly = getJson("/api/v1/analytics/monthly?timezone=UTC");
        JsonNode perfInsights = getJson("/api/v1/analytics/insights?timezone=UTC");
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        assertThat(perfOverview.get("totalTasks").asLong()).isGreaterThanOrEqualTo(504L);
        assertThat(perfWeekly.get("days").size()).isEqualTo(7);
        assertThat(perfMonthly.get("hasData").asBoolean()).isTrue();
        assertThat(perfInsights.get("sufficientData").asBoolean()).isTrue();
        assertThat(elapsedMs).isLessThan(2000L);
        System.out.printf("ANALYTICS_BENCHMARK: rows=504 fourEndpointsTotalMs=%d%n", elapsedMs);
    }

    private JsonNode getJson(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .GET().build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("GET %s -> %s", path, resp.body()).isEqualTo(200);
        return mapper.readTree(resp.body());
    }

    private JsonNode postJson(String path, String body, int expectedStatus) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("POST %s -> %s", path, resp.body()).isEqualTo(expectedStatus);
        return mapper.readTree(resp.body());
    }
}
