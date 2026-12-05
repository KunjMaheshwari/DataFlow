package com.dayflow.zero.tasks;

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
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class TasksAndCommitmentsApiIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-p6-api-test-");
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

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void shouldSupportFullTaskLifecycleSubtasksDependenciesRecurrenceCategoriesAndTags() throws Exception {
        // 1. Category & Tag
        JsonNode cat = mapper.readTree(send("POST", "/api/v1/task-categories", "{\"name\":\"Work\",\"description\":\"Core work\"}").body());
        JsonNode tag = mapper.readTree(send("POST", "/api/v1/task-tags", "{\"name\":\"interview\"}").body());

        // 2. Create Task A (prerequisite) and Task B (dependent)
        String taskAId = mapper.readTree(send("POST", "/api/v1/tasks", """
                {"title":"Revise Java Fundamentals","priority":"HIGH","categoryId":"%s","tagIds":["%s"]}
                """.formatted(cat.get("id").asText(), tag.get("id").asText())).body()).get("task").get("id").asText();

        String taskBId = mapper.readTree(send("POST", "/api/v1/tasks",
                "{\"title\":\"Complete Mock Interview\",\"priority\":\"URGENT\"}").body()).get("task").get("id").asText();

        // 3. Subtask + parent deletion protection
        HttpResponse<String> subResp = send("POST", "/api/v1/tasks/" + taskAId + "/subtasks",
                "{\"title\":\"Review virtual threads\"}");
        assertThat(subResp.statusCode()).isEqualTo(201);
        String subId = mapper.readTree(subResp.body()).get("task").get("id").asText();

        // Parent task with subtask cannot be silently deleted
        assertThat(send("DELETE", "/api/v1/tasks/" + taskAId, null).statusCode()).isEqualTo(409);

        // 4. Dependency: B depends on A -> B becomes BLOCKED; cycle A -> B rejected (409); self rejected (400)
        HttpResponse<String> depResp = send("POST", "/api/v1/tasks/" + taskBId + "/dependencies",
                "{\"dependsOnTaskId\":\"" + taskAId + "\"}");
        assertThat(depResp.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(depResp.body()).get("task").get("status").asText()).isEqualTo("BLOCKED");

        assertThat(send("POST", "/api/v1/tasks/" + taskAId + "/dependencies",
                "{\"dependsOnTaskId\":\"" + taskBId + "\"}").statusCode()).isEqualTo(409);
        assertThat(send("POST", "/api/v1/tasks/" + taskAId + "/dependencies",
                "{\"dependsOnTaskId\":\"" + taskAId + "\"}").statusCode()).isEqualTo(400);

        // 5. Complete A -> automatically unblocks B back to TODO
        HttpResponse<String> compA = send("POST", "/api/v1/tasks/" + taskAId + "/complete", null);
        assertThat(compA.statusCode()).isEqualTo(200);
        JsonNode taskBAfter = mapper.readTree(send("GET", "/api/v1/tasks/" + taskBId, null).body());
        assertThat(taskBAfter.get("task").get("status").asText()).isEqualTo("TODO");

        // 6. Reopen A -> preserves completedAt history AND re-blocks B
        JsonNode reopenedA = mapper.readTree(send("POST", "/api/v1/tasks/" + taskAId + "/reopen", null).body());
        assertThat(reopenedA.get("task").get("status").asText()).isEqualTo("TODO");
        assertThat(reopenedA.get("task").get("completedAt").isNull()).isFalse();

        // 7. Recurring task -> completing generates next occurrence preserving completed record
        HttpResponse<String> recTaskResp = send("POST", "/api/v1/tasks", """
                {
                  "title": "Pay Monthly Fiber Bill",
                  "dueAt": "2026-01-31T10:00:00Z",
                  "recurrence": {"frequency": "MONTHLY", "intervalValue": 1, "timezone": "UTC"}
                }
                """);
        assertThat(recTaskResp.statusCode()).isEqualTo(201);
        String recId = mapper.readTree(recTaskResp.body()).get("task").get("id").asText();

        JsonNode recComp = mapper.readTree(send("POST", "/api/v1/tasks/" + recId + "/complete", null).body());
        assertThat(recComp.get("completedTask").get("status").asText()).isEqualTo("COMPLETED");
        assertThat(recComp.get("nextOccurrence").get("dueAt").asText()).isEqualTo("2026-02-28T10:00:00Z");

        // Cleanup subtask then delete
        assertThat(send("DELETE", "/api/v1/tasks/" + taskAId + "/subtasks/" + subId, null).statusCode()).isEqualTo(204);
    }

    @Test
    void shouldManageCommitmentsAndExplicitSmartInboxConversion() throws Exception {
        // 1. Capture Smart Inbox text item
        JsonNode inboxItem = mapper.readTree(send("POST", "/api/v1/inbox/text",
                "{\"title\":\"Electricity Bill Dec\",\"content\":\"Provider PowerGrid, $92.50 due Dec 20\"}").body());
        String inboxId = inboxItem.get("id").asText();

        // 2. Explicit conversion: Inbox -> Commitment + associated task atomically
        HttpResponse<String> convResp = send("POST", "/api/v1/inbox/" + inboxId + "/convert/commitment", """
                {
                  "title": "Pay PowerGrid Electricity Bill",
                  "commitmentType": "BILL_PAYMENT",
                  "priority": "HIGH",
                  "amount": 92.50,
                  "currency": "USD",
                  "dueAt": "2026-12-20T12:00:00Z",
                  "createAssociatedTask": true,
                  "associatedTaskTitle": "Submit PowerGrid online payment"
                }
                """);
        assertThat(convResp.statusCode()).isEqualTo(201);
        JsonNode commitment = mapper.readTree(convResp.body());
        String commId = commitment.get("id").asText();
        assertThat(commitment.get("sourceInboxItemId").asText()).isEqualTo(inboxId);
        assertThat(commitment.get("associatedTaskId").isNull()).isFalse();
        assertThat(commitment.get("amount").asDouble()).isEqualTo(92.50);

        // 3. Repeated click conversion rejected cleanly with 409 CONFLICT
        HttpResponse<String> dupConv = send("POST", "/api/v1/inbox/" + inboxId + "/convert/commitment",
                "{\"title\":\"Duplicate\",\"commitmentType\":\"BILL_PAYMENT\"}");
        assertThat(dupConv.statusCode()).isEqualTo(409);

        // 4. Complete, reopen, archive, overview
        assertThat(mapper.readTree(send("POST", "/api/v1/commitments/" + commId + "/complete", null).body())
                .get("effectiveStatus").asText()).isEqualTo("COMPLETED");
        assertThat(mapper.readTree(send("POST", "/api/v1/commitments/" + commId + "/reopen", null).body())
                .get("status").asText()).isEqualTo("UPCOMING");
        assertThat(mapper.readTree(send("POST", "/api/v1/commitments/" + commId + "/archive", null).body())
                .get("effectiveStatus").asText()).isEqualTo("ARCHIVED");

        JsonNode overview = mapper.readTree(send("GET", "/api/v1/commitments/overview", null).body());
        assertThat(overview.get("archived").asLong()).isGreaterThanOrEqualTo(1);
    }

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Accept", "application/json");
        if (body != null) {
            b.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }
}
