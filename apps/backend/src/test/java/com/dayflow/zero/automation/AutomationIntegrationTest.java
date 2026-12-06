package com.dayflow.zero.automation;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayflow.zero.automation.application.AutomationEngine;
import com.dayflow.zero.common.events.DomainEntityEvents.AutomationTriggerEvent;
import com.dayflow.zero.security.LocalSecurityFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AutomationIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-automation-test-");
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
    private AutomationEngine automationEngine;

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void shouldValidateExecutePreventRecursionDeduplicateRequireApprovalHandleFailuresAndSupportManualTests() throws Exception {
        // 1. Metadata returns allowlisted triggers, fields, operators, and actions
        JsonNode meta = getJson("/api/v1/automations/metadata");
        assertThat(meta.get("triggers").size()).isEqualTo(10);
        assertThat(meta.get("actions").size()).isEqualTo(8);

        // 2. Reject disallowed / arbitrary script or shell action
        postJson("/api/v1/automations/rules", """
                {"name": "Unsafe Rule", "triggerType": "TASK_CREATED",
                 "actions": [{"type": "EXECUTE_SHELL", "params": {"cmd": "rm -rf /"}}]}
                """, 400);

        // 3. Create rule on TASK_CREATED (priority=URGENT) -> CREATE_TASK + ADD_TAG (tests recursion prevention!)
        JsonNode urgentRule = postJson("/api/v1/automations/rules", """
                {"name": "Urgent Follow-Up",
                 "description": "Create follow-up and tag urgent tasks",
                 "triggerType": "TASK_CREATED",
                 "conditions": [{"field": "TASK_PRIORITY", "operator": "EQUALS", "value": "URGENT"}],
                 "actions": [
                   {"type": "ADD_TAG", "params": {"tag": "escalated"}},
                   {"type": "CREATE_TASK", "params": {"title": "Follow-up: {{title}}", "priority": "URGENT"}}
                 ]}
                """, 201);
        String urgentRuleId = urgentRule.get("id").asText();

        // Trigger via real task creation: MUST execute ONCE and NOT recurse infinitely on the created URGENT follow-up!
        JsonNode createdTask = postJson("/api/v1/tasks", """
                {"title": "Server Outage", "priority": "URGENT"}
                """, 201);
        String taskId = createdTask.get("task").get("id").asText();

        JsonNode execs = getJson("/api/v1/automations/executions?ruleId=" + urgentRuleId);
        assertThat(execs.get("items").size()).isEqualTo(1);
        assertThat(execs.get("items").get(0).get("status").asText()).isEqualTo("SUCCEEDED");

        // Verify follow-up task was created and only 2 tasks exist total (no infinite loop!)
        JsonNode tasks = getJson("/api/v1/tasks");
        assertThat(tasks.get("items").size()).isEqualTo(2);

        // 4. Duplicate / Idempotency prevention: re-emitting exact same event must NOT re-execute
        var dupResults = automationEngine.handleEvent(new AutomationTriggerEvent(
                "TASK_CREATED", "TASK", taskId,
                Map.of("title", "Server Outage", "TASK_PRIORITY", "URGENT", "TASK_STATUS", "TODO"),
                "created"));
        assertThat(dupResults).isEmpty();
        assertThat(getJson("/api/v1/automations/executions?ruleId=" + urgentRuleId).get("items").size()).isEqualTo(1);

        // 5. Disabled rule must NOT execute automatically
        postJson("/api/v1/automations/rules/" + urgentRuleId + "/toggle", "{\"enabled\": false}", 200);
        postJson("/api/v1/tasks", """
                {"title": "Another Urgent Task", "priority": "URGENT"}
                """, 201);
        assertThat(getJson("/api/v1/automations/executions?ruleId=" + urgentRuleId).get("items").size()).isEqualTo(1);

        // 6. Approval-required consequential action (ARCHIVE_INBOX_ITEM)
        JsonNode archiveRule = postJson("/api/v1/automations/rules", """
                {"name": "Archive Ready Inbox",
                 "triggerType": "INBOX_ITEM_READY_FOR_REVIEW",
                 "conditions": [{"field": "INBOX_PROCESSING_STATUS", "operator": "EQUALS", "value": "READY_FOR_REVIEW"}],
                 "actions": [{"type": "ARCHIVE_INBOX_ITEM", "params": {}}]}
                """, 201);
        String archiveRuleId = archiveRule.get("id").asText();

        JsonNode inboxItem = postJson("/api/v1/inbox/text", """
                {"title": "Auto Archive Candidate", "content": "Needs explicit user approval"}
                """, 201);
        String inboxId = inboxItem.get("id").asText();

        JsonNode pendingExecs = getJson("/api/v1/automations/executions?ruleId=" + archiveRuleId + "&status=PENDING_APPROVAL");
        assertThat(pendingExecs.get("items").size()).isEqualTo(1);
        String pendingId = pendingExecs.get("items").get(0).get("id").asText();

        // Item must STILL be unarchived until explicitly approved
        assertThat(getJson("/api/v1/inbox/" + inboxId).get("archivedAt").isNull()).isTrue();

        // Approve -> archives inbox item & marks SUCCEEDED
        JsonNode approved = postJson("/api/v1/automations/executions/" + pendingId + "/approve", "{}", 200);
        assertThat(approved.get("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(getJson("/api/v1/inbox/" + inboxId).get("archivedAt").isNull()).isFalse();

        // 7. Manual dry-run test & SKIPPED when condition doesn't match
        JsonNode dryRun = postJson("/api/v1/automations/rules/" + urgentRuleId + "/test", """
                {"entityType": "TASK", "entityId": "sample-1",
                 "sampleAttributes": {"title": "Test", "TASK_PRIORITY": "URGENT"}, "dryRun": true}
                """, 200);
        assertThat(dryRun.get("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(dryRun.get("actionsSummary").get(0).asText()).startsWith("[DRY-RUN]");

        JsonNode skipped = postJson("/api/v1/automations/rules/" + urgentRuleId + "/test", """
                {"entityType": "TASK", "entityId": "sample-2",
                 "sampleAttributes": {"title": "Low Task", "TASK_PRIORITY": "LOW"}, "dryRun": false}
                """, 200);
        assertThat(skipped.get("status").asText()).isEqualTo("SKIPPED");

        // 8. Failure handling (invalid target task ID records FAILED with errorMessage, never silently lost)
        JsonNode failRule = postJson("/api/v1/automations/rules", """
                {"name": "Broken Target Rule", "enabled": false, "triggerType": "DAILY_SCHEDULED",
                 "actions": [{"type": "CHANGE_TASK_PRIORITY", "params": {"taskId": "nonexistent-id", "priority": "HIGH"}}]}
                """, 201);
        JsonNode failedExec = postJson("/api/v1/automations/rules/" + failRule.get("id").asText() + "/test", """
                {"dryRun": false}
                """, 200);
        assertThat(failedExec.get("status").asText()).isEqualTo("FAILED");
        assertThat(failedExec.get("errorMessage").asText()).isNotBlank();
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
