import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import { DEFAULT_APPLICATION_SETTINGS, type SystemApiClient } from "@/lib/api/client";
import type { BackendConnectionInfo, BackendTransport } from "@/lib/tauri/backend";

afterEach(() => {
  cleanup();
  window.localStorage.clear();
});

function createTransport(): BackendTransport {
  const readyConn: BackendConnectionInfo = {
    status: "ready",
    baseUrl: "http://127.0.0.1:49600",
    token: "test-token",
    restartCount: 0,
    error: null,
  };
  return {
    isDesktopRuntime: () => true,
    getConnection: vi.fn().mockResolvedValue(readyConn),
    restart: vi.fn().mockResolvedValue(readyConn),
    subscribe: vi.fn().mockResolvedValue(() => {}),
  };
}

function createMockClient(): SystemApiClient {
  return {
    getHealth: vi.fn().mockResolvedValue({ status: "UP", version: "0.1.0", dbSchemaVersion: "9", uptimeMs: 100 }),
    getDiagnostics: vi.fn().mockResolvedValue({
      dataDir: "/tmp/dayflow",
      dbSizeBytes: 4096,
      vaultSizeBytes: 0,
      tesseractAvailable: false,
      tesseractVersion: null,
      ollamaEnabled: false,
      ollamaReachable: false,
    }),
    getSettings: vi.fn().mockResolvedValue(DEFAULT_APPLICATION_SETTINGS),
    listNotifications: vi.fn().mockResolvedValue([]),
    getReminderDiagnostics: vi.fn().mockResolvedValue({
      schedulerStatus: "RUNNING",
      pendingCount: 0,
      dueCount: 0,
      failedCount: 0,
      unreadNotificationCount: 0,
      lastSchedulerRunAt: null,
      nativeAdapterName: "local",
      nativeNotificationAvailable: false,
      notificationPermissionState: "UNKNOWN",
    }),
    getAutomationMetadata: vi.fn().mockResolvedValue({
      triggers: ["TASK_CREATED", "TASK_COMPLETED", "INBOX_ITEM_READY_FOR_REVIEW"],
      conditionFields: ["TASK_PRIORITY", "TASK_STATUS"],
      conditionOperators: ["EQUALS", "NOT_EQUALS"],
      actions: ["CREATE_TASK", "ADD_TAG", "ARCHIVE_INBOX_ITEM"],
    }),
    listAutomationRules: vi.fn().mockResolvedValue([
      {
        id: "rule-1",
        name: "Urgent Follow-Up",
        description: "Tag urgent tasks",
        enabled: true,
        triggerType: "TASK_CREATED",
        conditions: [{ field: "TASK_PRIORITY", operator: "EQUALS", value: "URGENT" }],
        actions: [{ type: "ADD_TAG", params: { tag: "escalated" } }],
        requiresApproval: false,
        executionCount: 2,
        lastExecutedAt: "2026-12-06T09:00:00Z",
        lastStatus: "SUCCEEDED",
        createdAt: "2026-12-06T08:00:00Z",
        updatedAt: "2026-12-06T09:00:00Z",
      },
    ]),
    createAutomationRule: vi.fn().mockResolvedValue({
      id: "rule-2",
      name: "New Rule",
      description: "",
      enabled: true,
      triggerType: "TASK_CREATED",
      conditions: [],
      actions: [{ type: "CREATE_TASK", params: { title: "Follow-up" } }],
      requiresApproval: false,
      executionCount: 0,
      lastExecutedAt: null,
      lastStatus: null,
      createdAt: "2026-12-06T09:00:00Z",
      updatedAt: "2026-12-06T09:00:00Z",
    }),
    testAutomationRule: vi.fn().mockResolvedValue({
      id: "exec-2",
      ruleId: "rule-1",
      ruleName: "Urgent Follow-Up",
      triggerType: "TASK_CREATED",
      triggerEntityType: "MANUAL",
      triggerEntityId: "test-1",
      idempotencyKey: null,
      mode: "MANUAL_TEST",
      status: "SUCCEEDED",
      actionsSummary: ["[DRY-RUN] Would execute ADD_TAG"],
      errorMessage: null,
      startedAt: "2026-12-06T09:05:00Z",
      completedAt: "2026-12-06T09:05:00Z",
    }),
    listAutomationExecutions: vi.fn().mockResolvedValue({
      items: [
        {
          id: "exec-1",
          ruleId: "rule-1",
          ruleName: "Archive Ready Inbox",
          triggerType: "INBOX_ITEM_READY_FOR_REVIEW",
          triggerEntityType: "INBOX_ITEM",
          triggerEntityId: "inbox-1",
          idempotencyKey: "k-1",
          mode: "AUTOMATIC",
          status: "PENDING_APPROVAL",
          actionsSummary: ["Awaiting approval: ARCHIVE_INBOX_ITEM"],
          errorMessage: null,
          startedAt: "2026-12-06T09:01:00Z",
          completedAt: null,
        },
      ],
      page: 0,
      size: 25,
      totalElements: 1,
      totalPages: 1,
    }),
    approveAutomationExecution: vi.fn().mockResolvedValue({
      id: "exec-1",
      ruleId: "rule-1",
      ruleName: "Archive Ready Inbox",
      triggerType: "INBOX_ITEM_READY_FOR_REVIEW",
      triggerEntityType: "INBOX_ITEM",
      triggerEntityId: "inbox-1",
      idempotencyKey: "k-1",
      mode: "APPROVAL_CONFIRMED",
      status: "SUCCEEDED",
      actionsSummary: ["Archived inbox item"],
      errorMessage: null,
      startedAt: "2026-12-06T09:01:00Z",
      completedAt: "2026-12-06T09:02:00Z",
    }),
  };
}

describe("Phase 12 Component C — Local Workflow Automations UI", () => {
  it("lists rules, runs manual dry-run test, approves pending execution, and creates a new rule", async () => {
    const client = createMockClient();
    render(<App transport={createTransport()} clientFactory={() => client} />);

    await waitFor(() => {
      expect(screen.getByText("Today's Focus")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: "Automations" }));
    expect(await screen.findByText("Local Workflow Automations")).toBeTruthy();
    expect(await screen.findByText("Urgent Follow-Up")).toBeTruthy();

    // Approve pending execution
    fireEvent.click(screen.getByRole("button", { name: /Approve/i }));
    await waitFor(() => expect(client.approveAutomationExecution).toHaveBeenCalledWith("exec-1"));

    // Manual dry-run test
    fireEvent.click(screen.getByRole("button", { name: /Test/i }));
    await waitFor(() => expect(client.testAutomationRule).toHaveBeenCalledWith("rule-1", expect.objectContaining({ dryRun: true })));

    // Create new rule
    fireEvent.click(screen.getByRole("button", { name: /New Rule/i }));
    fireEvent.change(screen.getByLabelText("Rule Name"), { target: { value: "Escalation Rule" } });
    fireEvent.click(screen.getByRole("button", { name: "Save Rule" }));
    await waitFor(() => {
      expect(client.createAutomationRule).toHaveBeenCalledWith(
        expect.objectContaining({ name: "Escalation Rule", triggerType: "TASK_CREATED" })
      );
    });
  });
});
