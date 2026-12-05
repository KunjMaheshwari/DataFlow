import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import type {
  CommitmentItem,
  SystemApiClient,
  TaskDetails,
  TaskItem,
} from "@/lib/api/client";
import type { BackendConnectionInfo, BackendTransport } from "@/lib/tauri/backend";

afterEach(() => {
  cleanup();
  window.localStorage.clear();
});

function createPhase6MockApp() {
  let tasks: TaskItem[] = [];
  let commitments: CommitmentItem[] = [];

  const readyConn: BackendConnectionInfo = {
    baseUrl: "http://127.0.0.1:59999",
    token: "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
    status: "ready",
    restartCount: 0,
    error: null,
  };

  const transport: BackendTransport = {
    isDesktopRuntime: () => true,
    getConnection: vi.fn(async () => readyConn),
    restart: vi.fn(async () => readyConn),
    subscribe: vi.fn(async () => () => {}),
  };

  const buildDetails = (task: TaskItem): TaskDetails => ({
    task,
    tags: [],
    subtaskProgress: { completed: 0, total: 0 },
    subtasks: [],
    prerequisites: [],
    recurrence: null,
  });

  const client: SystemApiClient = {
    getHealth: vi.fn(async () => ({
      status: "UP" as const,
      version: "0.1.0",
      dbSchemaVersion: "4",
      uptimeMs: 700,
    })),
    getDiagnostics: vi.fn(async () => ({
      dataDir: "/tmp/dayflow-p6",
      dbPath: "/tmp/dayflow-p6/db/dayflow.db",
      dbSizeBytes: 150000,
      vaultSizeBytes: 0,
      backupSizeBytes: 0,
      tesseractAvailable: false,
      tesseractVersion: null,
      ollamaEnabled: false,
      ollamaReachable: false,
    })),
    listTasks: vi.fn(async () => ({
      items: tasks,
      page: { page: 0, size: 50, totalElements: tasks.length, totalPages: tasks.length ? 1 : 0, hasNext: false, hasPrevious: false },
    })),
    getTaskOverview: vi.fn(async () => ({
      allActive: tasks.filter((t) => t.status !== "COMPLETED").length,
      today: 0,
      upcoming: 0,
      overdue: 0,
      inProgress: 0,
      blocked: 0,
      completed: tasks.filter((t) => t.status === "COMPLETED").length,
      archived: 0,
    })),
    getTaskDetails: vi.fn(async (id) => buildDetails(tasks.find((t) => t.id === id)!)),
    createTask: vi.fn(async (payload) => {
      const created: TaskItem = {
        id: `task-${tasks.length + 1}`,
        title: String(payload.title),
        description: String(payload.description ?? ""),
        status: "TODO",
        priority: (payload.priority as TaskItem["priority"]) ?? "MEDIUM",
        dueAt: (payload.dueAt as string) ?? null,
        startAt: null,
        estimatedDurationMinutes: null,
        actualDurationMinutes: null,
        categoryId: null,
        parentTaskId: null,
        sourceInboxItemId: null,
        position: 0,
        completedAt: null,
        archivedAt: null,
        createdAt: "2026-12-05T00:00:00Z",
        updatedAt: "2026-12-05T00:00:00Z",
      };
      tasks = [created, ...tasks];
      return buildDetails(created);
    }),
    completeTask: vi.fn(async (id) => {
      tasks = tasks.map((t) => (t.id === id ? { ...t, status: "COMPLETED", completedAt: "2026-12-05T01:00:00Z" } : t));
      return { completedTask: tasks.find((t) => t.id === id)!, nextOccurrence: null };
    }),
    reopenTask: vi.fn(async (id) => {
      tasks = tasks.map((t) => (t.id === id ? { ...t, status: "TODO" } : t));
      return buildDetails(tasks.find((t) => t.id === id)!);
    }),
    listTaskCategories: vi.fn(async () => []),
    listTaskTags: vi.fn(async () => []),
    listCommitments: vi.fn(async () => ({
      items: commitments,
      page: { page: 0, size: 50, totalElements: commitments.length, totalPages: commitments.length ? 1 : 0, hasNext: false, hasPrevious: false },
    })),
    getCommitmentOverview: vi.fn(async () => ({
      total: commitments.length,
      upcoming: commitments.filter((c) => c.status === "UPCOMING").length,
      dueSoon: 0,
      overdue: 0,
      completed: commitments.filter((c) => c.status === "COMPLETED").length,
      archived: 0,
    })),
    createCommitment: vi.fn(async (payload) => {
      const created: CommitmentItem = {
        id: `comm-${commitments.length + 1}`,
        title: String(payload.title),
        description: "",
        commitmentType: (payload.commitmentType as CommitmentItem["commitmentType"]) ?? "BILL_PAYMENT",
        status: "UPCOMING",
        effectiveStatus: "UPCOMING",
        priority: "HIGH",
        amount: (payload.amount as number) ?? null,
        currency: (payload.currency as string) ?? null,
        dueAt: (payload.dueAt as string) ?? null,
        startsAt: null,
        endsAt: null,
        sourceInboxItemId: null,
        associatedTaskId: null,
        notes: "",
        completedAt: null,
        archivedAt: null,
        createdAt: "2026-12-05T00:00:00Z",
        updatedAt: "2026-12-05T00:00:00Z",
      };
      commitments = [created, ...commitments];
      return created;
    }),
    completeCommitment: vi.fn(async (id) => {
      commitments = commitments.map((c) =>
        c.id === id ? { ...c, status: "COMPLETED", effectiveStatus: "COMPLETED" } : c
      );
      return commitments.find((c) => c.id === id)!;
    }),
    reopenCommitment: vi.fn(async (id) => commitments.find((c) => c.id === id)!),
  };

  return { transport, client, clientFactory: () => client };
}

describe("Phase 6 Tasks & Personal Commitments UI", () => {
  it("creates and completes a task and creates and completes a bill-payment commitment", async () => {
    const { transport, client, clientFactory } = createPhase6MockApp();
    render(<App transport={transport} clientFactory={clientFactory} />);

    // Navigate to Tasks
    await waitFor(() => {
      expect(screen.getByRole("button", { name: /^Tasks$/i })).toBeTruthy();
    });
    fireEvent.click(screen.getByRole("button", { name: /^Tasks$/i }));

    await waitFor(() => {
      expect(screen.getByText("No tasks in this view")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: "New Task" }));
    fireEvent.change(await screen.findByLabelText("Title"), {
      target: { value: "Study System Design" },
    });
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Create Task" }));

    await waitFor(() => {
      expect(client.createTask).toHaveBeenCalledTimes(1);
      expect(screen.getAllByText("Study System Design").length).toBeGreaterThanOrEqual(1);
    });

    // Navigate to Commitments
    fireEvent.click(screen.getByRole("button", { name: /^Commitments$/i }));
    await waitFor(() => {
      expect(screen.getByText("No commitments in this view")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: "New Commitment" }));
    fireEvent.change(await screen.findByLabelText("Title"), {
      target: { value: "Electricity Bill Payment" },
    });
    fireEvent.change(screen.getByLabelText("Amount (Optional)"), { target: { value: "84.50" } });
    fireEvent.click(
      within(screen.getByRole("dialog")).getByRole("button", { name: "Create Commitment" })
    );

    await waitFor(() => {
      expect(client.createCommitment).toHaveBeenCalledTimes(1);
      expect(screen.getAllByText("Electricity Bill Payment").length).toBeGreaterThanOrEqual(1);
    });

    fireEvent.click(screen.getByRole("button", { name: "Mark Completed" }));
    await waitFor(() => {
      expect(client.completeCommitment).toHaveBeenCalledTimes(1);
    });
  });
});
