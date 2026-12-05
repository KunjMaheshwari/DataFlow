package com.dayflow.zero.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayflow.zero.calendar.application.CalendarService;
import com.dayflow.zero.commitments.application.CommitmentService;
import com.dayflow.zero.commitments.domain.CommitmentType;
import com.dayflow.zero.dashboard.application.DashboardService;
import com.dayflow.zero.inbox.application.InboxService;
import com.dayflow.zero.profile.application.ProfileService;
import com.dayflow.zero.reminders.application.ReminderService;
import com.dayflow.zero.reminders.domain.DeliveryChannel;
import com.dayflow.zero.reminders.domain.ReminderSourceType;
import com.dayflow.zero.reminders.domain.ScheduleKind;
import com.dayflow.zero.security.LocalSecurityFilter;
import com.dayflow.zero.tasks.application.TaskService;
import com.dayflow.zero.tasks.domain.TaskPriority;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "dayflow.reminders.scheduler.enabled=false"
        }
)
@ActiveProfiles("test")
class DashboardIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    static class MutableClock extends Clock {
        private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-08-10T09:00:00Z"));

        void set(Instant i) {
            now.set(i);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        MutableClock dashboardTestClock() {
            return new MutableClock();
        }
    }

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-phase8-test-");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        registry.add("dayflow.data-dir", () -> TEMP_DATA_DIR.toAbsolutePath().toString());
    }

    @LocalServerPort int port;
    @Autowired MutableClock clock;
    @Autowired DashboardService dashboardService;
    @Autowired ProfileService profileService;
    @Autowired TaskService taskService;
    @Autowired CommitmentService commitmentService;
    @Autowired CalendarService calendarService;
    @Autowired InboxService inboxService;
    @Autowired ReminderService reminderService;
    @Autowired ObjectMapper mapper;

    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void resetClock() {
        clock.set(Instant.parse("2026-08-10T09:00:00Z"));
    }

    @Test
    void shouldAggregateRealPersistedDataAndUpdateMetricsDeterministically() throws Exception {
        // 1. Empty database check
        var emptyOverview = dashboardService.getOverview("UTC");
        assertThat(emptyOverview.greeting()).isEqualTo("Good morning");
        assertThat(emptyOverview.dailySummary().activePendingTasks()).isEqualTo(0);
        assertThat(emptyOverview.productivity().completionRatePercent()).isEqualTo(0.0);
        assertThat(emptyOverview.productivity().dailyTrend()).hasSize(7);

        // 2. Populate profile, tasks (overdue, due today, completed, archived), commitment, inbox, event, reminder
        profileService.updateProfile(new ProfileService.ProfileUpdateCommand(
                "Kunj", false, null, "en", "UTC"));

        var dueToday = taskService.createTask(new TaskService.CreateTaskCommand(
                "Finalize Q3 Roadmap", "", TaskPriority.HIGH,
                Instant.parse("2026-08-10T17:00:00Z"), null, 60, null, null, null, null, null
        )).task();

        var overdue = taskService.createTask(new TaskService.CreateTaskCommand(
                "Overdue Bug Fix", "", TaskPriority.URGENT,
                Instant.parse("2026-08-08T12:00:00Z"), null, 30, null, null, null, null, null
        )).task();

        var archived = taskService.createTask(new TaskService.CreateTaskCommand(
                "Archived Idea", "", TaskPriority.LOW,
                Instant.parse("2026-08-10T12:00:00Z"), null, null, null, null, null, null, null
        )).task();
        taskService.archiveTask(archived.id());

        var bill = commitmentService.create(new CommitmentService.CreateCommitmentCommand(
                "Internet Bill", "", CommitmentType.BILL_PAYMENT, "HIGH",
                BigDecimal.valueOf(65.00), "USD",
                Instant.parse("2026-08-12T18:00:00Z"), null, null, null, null, "", false, null
        ));

        calendarService.createEvent(new CalendarService.CreateEventCommand(
                "Dentist Visit", "", Instant.parse("2026-08-11T14:00:00Z"),
                Instant.parse("2026-08-11T15:00:00Z"), false, "UTC", "Clinic", "Health", ""
        ));

        inboxService.captureText("Passport scan note", "Renew passport before November");

        reminderService.create(new ReminderService.CreateReminderCommand(
                "Pay Internet Bill", "", ReminderSourceType.COMMITMENT, bill.id(),
                Instant.parse("2026-08-11T09:00:00Z"), "UTC", ScheduleKind.FIXED_INSTANT,
                DeliveryChannel.BOTH, null, 1
        ));

        // 3. Verify overview reflects all persisted data (archived excluded from pending)
        var beforeComplete = dashboardService.getOverview("UTC");
        assertThat(beforeComplete.profileDisplayName()).isEqualTo("Kunj");
        assertThat(beforeComplete.dailySummary().activePendingTasks()).isEqualTo(2);
        assertThat(beforeComplete.dailySummary().overdueTasks()).isEqualTo(1);
        assertThat(beforeComplete.dailySummary().upcomingCommitmentsCount()).isEqualTo(1);
        assertThat(beforeComplete.focusItems()).anyMatch(f -> f.id().equals(dueToday.id()) && f.sourceType().equals("TASK"));
        assertThat(beforeComplete.focusItems()).anyMatch(f -> f.id().equals(overdue.id()) && f.overdue());
        assertThat(beforeComplete.upcomingCommitments()).hasSize(1);
        assertThat(beforeComplete.upcomingCommitments().get(0).daysRemaining()).isEqualTo(2L);
        assertThat(beforeComplete.inboxSnapshot().awaitingReviewCount()).isEqualTo(1);
        assertThat(beforeComplete.reminderSnapshot().upcomingCount()).isEqualTo(1);
        assertThat(beforeComplete.degradedSections()).isEmpty();

        // 4. Complete dueToday task -> completionRate = 1 / (1 + 1) * 100 = 50.0%
        taskService.completeTask(dueToday.id());
        var afterComplete = dashboardService.getOverview("UTC");
        assertThat(afterComplete.dailySummary().tasksCompletedToday()).isEqualTo(1);
        assertThat(afterComplete.dailySummary().activePendingTasks()).isEqualTo(1);
        assertThat(afterComplete.productivity().completedToday()).isEqualTo(1);
        assertThat(afterComplete.productivity().completionRatePercent()).isEqualTo(50.0);

        // 5. Verify authenticated HTTP endpoints & 401/400 error handling
        HttpResponse<String> unauth = http.send(
                HttpRequest.newBuilder().uri(URI.create("http://127.0.0.1:" + port + "/api/v1/dashboard/overview")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(unauth.statusCode()).isEqualTo(401);

        HttpResponse<String> okOverview = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/dashboard/overview?timezone=UTC"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(okOverview.statusCode()).isEqualTo(200);
        JsonNode body = mapper.readTree(okOverview.body());
        assertThat(body.get("profileDisplayName").asText()).isEqualTo("Kunj");
        assertThat(body.get("productivity").get("completionRatePercent").asDouble()).isEqualTo(50.0);

        HttpResponse<String> badPeriod = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/dashboard/productivity?period=999d"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(badPeriod.statusCode()).isEqualTo(400);

        HttpResponse<String> todayResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/dashboard/today?timezone=UTC"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(todayResp.statusCode()).isEqualTo(200);

        HttpResponse<String> upcomingResp = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/dashboard/upcoming?days=7&timezone=UTC"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(upcomingResp.statusCode()).isEqualTo(200);
    }
}
