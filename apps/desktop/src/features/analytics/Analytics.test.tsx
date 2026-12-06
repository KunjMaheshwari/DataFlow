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
    baseUrl: "http://127.0.0.1:49500",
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
    getHealth: vi.fn().mockResolvedValue({ status: "UP", version: "0.1.0", dbSchemaVersion: "8", uptimeMs: 100 }),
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
    getAnalyticsOverview: vi.fn().mockResolvedValue({
      timezone: "UTC",
      totalTasks: 10,
      completedTasks: 7,
      pendingTasks: 3,
      overdueTasks: 1,
      completionPercentage: 70.0,
      activeCommitments: 2,
      upcomingObligations: 4,
      hasData: true,
    }),
    getDailyAnalytics: vi.fn().mockResolvedValue({
      date: "2026-12-06",
      timezone: "UTC",
      tasksCompletedToday: 3,
      tasksCreatedToday: 4,
      tasksOverdueToday: 1,
      commitmentsDueToday: 1,
      completionRate: 60.0,
      hasData: true,
    }),
    getWeeklyAnalytics: vi.fn().mockResolvedValue({
      fromDate: "2026-11-30",
      toDate: "2026-12-06",
      timezone: "UTC",
      totalCompleted: 7,
      totalCreated: 9,
      totalCommitmentsCompleted: 2,
      days: [
        { date: "2026-12-05", label: "Sat", tasksCompleted: 4, tasksCreated: 5, overdueTasks: 0, commitmentsCompleted: 1 },
        { date: "2026-12-06", label: "Sun", tasksCompleted: 3, tasksCreated: 4, overdueTasks: 1, commitmentsCompleted: 1 },
      ],
      hasData: true,
    }),
    getMonthlyAnalytics: vi.fn().mockResolvedValue({
      month: "2026-12",
      fromDate: "2026-12-01",
      toDate: "2026-12-31",
      timezone: "UTC",
      tasksCompleted: 7,
      tasksCreated: 10,
      completionPercentage: 70.0,
      outstandingCommitments: 2,
      previousMonthCompleted: 5,
      changeVsPreviousMonthPercent: 40.0,
      weeklyTrend: [
        { date: "2026-12-01", label: "W1", tasksCompleted: 7, tasksCreated: 10, overdueTasks: 1, commitmentsCompleted: 2 },
      ],
      hasData: true,
    }),
    getAnalyticsInsights: vi.fn().mockResolvedValue({
      timezone: "UTC",
      sufficientData: true,
      mostProductiveDay: "Saturday",
      mostProductiveDayCount: 4,
      averageCompletionHours: 3.5,
      frequentlyOverdueCategories: [{ categoryName: "Engineering", count: 1 }],
      workloadDistribution: [{ priority: "HIGH", count: 2 }],
      trendSummary: "Most tasks completed on Saturday (4 in the last 30 days).",
      emptyStateMessage: null,
    }),
  };
}

describe("Phase 12 Component B — Productivity Analytics UI", () => {
  it("renders overview, switches Daily/Weekly/Monthly tabs, and displays deterministic insights", async () => {
    const client = createMockClient();
    render(<App transport={createTransport()} clientFactory={() => client} />);

    await waitFor(() => {
      expect(screen.getByText("Today's Focus")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: "Analytics" }));
    expect(await screen.findByText("Productivity Analytics")).toBeTruthy();
    expect(await screen.findByText("70%")).toBeTruthy();
    expect(screen.getByText("Saturday")).toBeTruthy();
    expect(screen.getByText("3.5 hrs")).toBeTruthy();

    fireEvent.click(screen.getByRole("tab", { name: "Daily" }));
    expect(await screen.findByText(/Daily Breakdown \(2026-12-06\)/)).toBeTruthy();

    fireEvent.click(screen.getByRole("tab", { name: "Monthly" }));
    expect(await screen.findByText(/Monthly Overview \(2026-12\)/)).toBeTruthy();
    expect(screen.getByText(/\+40% vs last month/)).toBeTruthy();
  });
});
