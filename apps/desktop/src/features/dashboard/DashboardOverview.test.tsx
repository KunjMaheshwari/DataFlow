import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import type { DashboardOverview, SystemApiClient } from "@/lib/api/client";
import type { BackendConnectionInfo, BackendTransport } from "@/lib/tauri/backend";

afterEach(() => {
  cleanup();
  window.localStorage.clear();
});

function createTransport(): BackendTransport {
  const readyConn: BackendConnectionInfo = {
    status: "ready",
    baseUrl: "http://127.0.0.1:49300",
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

function makePopulatedOverview(completedToday = 1): DashboardOverview {
  return {
    greeting: "Good morning",
    profileDisplayName: "Kunj",
    timezone: "UTC",
    currentDate: "2026-08-10",
    weekday: "Monday",
    dailySummary: {
      tasksDueToday: 2,
      tasksCompletedToday: completedToday,
      activePendingTasks: 3,
      overdueTasks: 1,
      upcomingCommitmentsCount: 1,
      overdueCommitmentsCount: 0,
      dueRemindersCount: 1,
    },
    focusItems: [
      {
        id: "t-1",
        sourceType: "TASK",
        title: "Ship Phase 8 Dashboard",
        priority: "HIGH",
        status: "TODO",
        dueAt: "2026-08-10T17:00:00Z",
        overdue: false,
        categoryLabel: "Engineering",
        completed: false,
      },
      {
        id: "c-1",
        sourceType: "COMMITMENT",
        title: "Electricity Bill",
        priority: "HIGH",
        status: "DUE",
        dueAt: "2026-08-10T18:00:00Z",
        overdue: false,
        categoryLabel: "BILL PAYMENT",
        completed: false,
      },
    ],
    upcomingSchedule: [
      {
        id: "event:ev-1",
        sourceType: "CALENDAR_EVENT",
        sourceEntityId: "ev-1",
        category: "PERSONAL_EVENT",
        title: "Dentist Appointment",
        startsAt: "2026-08-11T14:00:00Z",
        endsAt: "2026-08-11T15:00:00Z",
        allDay: false,
        dateOnly: false,
        completed: false,
        priority: null,
        location: "Clinic",
      },
    ],
    inboxSnapshot: {
      awaitingReviewCount: 2,
      processingCount: 0,
      needsOcrCount: 0,
      failedCount: 0,
      recentItems: [
        {
          id: "in-1",
          title: "Insurance Renewal Notice",
          captureType: "TEXT",
          processingStatus: "READY_FOR_REVIEW",
          capturedAt: "2026-08-10T08:00:00Z",
        },
      ],
    },
    upcomingCommitments: [
      {
        id: "c-1",
        title: "Electricity Bill",
        commitmentType: "BILL_PAYMENT",
        status: "UPCOMING",
        effectiveStatus: "DUE",
        priority: "HIGH",
        dueAt: "2026-08-10T18:00:00Z",
        daysRemaining: 0,
        amount: 84.5,
        currency: "USD",
      },
    ],
    reminderSnapshot: {
      upcomingCount: 1,
      dueCount: 1,
      failedCount: 0,
      unreadNotificationCount: 0,
      items: [
        {
          id: "rem-1",
          title: "Pay Electricity Bill",
          sourceType: "COMMITMENT",
          sourceEntityId: "c-1",
          status: "SCHEDULED",
          effectiveStatus: "DUE",
          scheduledAt: "2026-08-10T09:00:00Z",
          snoozedUntil: null,
        },
      ],
    },
    productivity: {
      period: "7d",
      fromDate: "2026-08-04",
      toDate: "2026-08-10",
      timezone: "UTC",
      completedToday,
      completedInPeriod: 4,
      pendingTasks: 3,
      overdueTasks: 1,
      commitmentsDueSoon: 1,
      completionRatePercent: 57.1,
      dailyTrend: [
        { date: "2026-08-04", dayLabel: "Tue", completedCount: 0 },
        { date: "2026-08-05", dayLabel: "Wed", completedCount: 1 },
        { date: "2026-08-06", dayLabel: "Thu", completedCount: 0 },
        { date: "2026-08-07", dayLabel: "Fri", completedCount: 2 },
        { date: "2026-08-08", dayLabel: "Sat", completedCount: 0 },
        { date: "2026-08-09", dayLabel: "Sun", completedCount: 0 },
        { date: "2026-08-10", dayLabel: "Mon", completedCount: completedToday },
      ],
    },
    degradedSections: [],
  };
}

describe("Phase 8 Dashboard & Productivity Overview UI", () => {
  it("renders live persisted overview, completes a task, captures inline to inbox, and snoozes a reminder", async () => {
    let completedToday = 1;
    const client: SystemApiClient = {
      getHealth: vi.fn().mockResolvedValue({
        status: "UP",
        version: "0.1.0",
        dbSchemaVersion: "5",
        uptimeMs: 100,
      }),
      getDiagnostics: vi.fn().mockResolvedValue({
        dataDir: "/tmp/dayflow",
        dbSizeBytes: 1024,
        vaultSizeBytes: 0,
        tesseractAvailable: false,
        tesseractVersion: null,
        ollamaEnabled: false,
        ollamaReachable: false,
      }),
      getDashboardOverview: vi.fn(async () => makePopulatedOverview(completedToday)),
      completeTask: vi.fn(async () => {
        completedToday += 1;
        return {
          completedTask: {
            id: "t-1",
            title: "Ship Phase 8 Dashboard",
            description: "",
            status: "COMPLETED" as const,
            priority: "HIGH" as const,
            dueAt: null,
            startAt: null,
            estimatedDurationMinutes: null,
            actualDurationMinutes: null,
            categoryId: null,
            parentTaskId: null,
            sourceInboxItemId: null,
            position: 0,
            completedAt: new Date().toISOString(),
            archivedAt: null,
            createdAt: new Date().toISOString(),
            updatedAt: new Date().toISOString(),
          },
          nextOccurrence: null,
        };
      }),
      captureText: vi.fn().mockResolvedValue({
        id: "in-2",
        title: "Call accountant",
        captureType: "TEXT",
        originalFilename: null,
        mimeType: "text/plain",
        fileSizeBytes: 15,
        processingStatus: "READY_FOR_REVIEW",
        extractedText: "Call accountant",
        extractionMethod: "DIRECT_TEXT",
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
      }),
      snoozeReminder: vi.fn().mockResolvedValue({
        id: "rem-1",
        title: "Pay Electricity Bill",
        message: "",
        sourceType: "COMMITMENT",
        sourceEntityId: "c-1",
        scheduledAt: "2026-08-10T09:00:00Z",
        timezone: "UTC",
        scheduleKind: "FIXED_INSTANT",
        status: "SNOOZED",
        effectiveStatus: "SNOOZED",
        deliveryChannel: "BOTH",
        repeatFrequency: null,
        repeatInterval: 1,
        repeatActive: false,
        attempts: 0,
        maxAttempts: 3,
        lastAttemptAt: null,
        lastError: null,
        deliveredAt: null,
        dismissedAt: null,
        snoozedUntil: "2026-08-10T09:15:00Z",
        createdAt: "2026-08-10T08:00:00Z",
        updatedAt: "2026-08-10T09:00:00Z",
      }),
    };

    render(<App transport={createTransport()} clientFactory={() => client} />);

    await waitFor(() => {
      expect(screen.getByText("Good morning, Kunj.")).toBeTruthy();
    });
    expect(screen.getByText("Ship Phase 8 Dashboard")).toBeTruthy();
    expect(screen.getByText("Dentist Appointment")).toBeTruthy();
    expect(screen.getByText("Insurance Renewal Notice")).toBeTruthy();
    expect(screen.getByText("Pay Electricity Bill")).toBeTruthy();
    expect(screen.getByText("57.1%")).toBeTruthy();

    // Complete task -> refreshes dashboard
    fireEvent.click(screen.getByRole("checkbox"));
    await waitFor(() => {
      expect(client.completeTask).toHaveBeenCalledWith("t-1");
    });

    // Inline Quick Capture -> calls captureText
    fireEvent.change(screen.getByLabelText("Quick capture input"), {
      target: { value: "Call accountant" },
    });
    fireEvent.submit(screen.getByLabelText("Quick capture input").closest("form")!);
    await waitFor(() => {
      expect(client.captureText).toHaveBeenCalledWith({ content: "Call accountant" });
    });

    // Snooze reminder from Reminder Snapshot
    fireEvent.click(screen.getByRole("button", { name: "Snooze 15m" }));
    await waitFor(() => {
      expect(client.snoozeReminder).toHaveBeenCalledWith("rem-1", { snoozeMinutes: 15 });
    });
  });

  it("renders error state and retries cleanly on dashboard API failure", async () => {
    const client: SystemApiClient = {
      getHealth: vi.fn().mockResolvedValue({
        status: "UP",
        version: "0.1.0",
        dbSchemaVersion: "5",
        uptimeMs: 100,
      }),
      getDiagnostics: vi.fn().mockResolvedValue({
        dataDir: "/tmp/dayflow",
        dbSizeBytes: 1024,
        vaultSizeBytes: 0,
        tesseractAvailable: false,
        tesseractVersion: null,
        ollamaEnabled: false,
        ollamaReachable: false,
      }),
      getDashboardOverview: vi
        .fn()
        .mockRejectedValueOnce(new Error("Local backend busy"))
        .mockResolvedValueOnce(makePopulatedOverview(1)),
    };

    render(<App transport={createTransport()} clientFactory={() => client} />);

    await waitFor(() => {
      expect(screen.getByText("Could not load dashboard")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: /Try again/i }));
    await waitFor(() => {
      expect(screen.getByText("Good morning, Kunj.")).toBeTruthy();
    });
  });
});
