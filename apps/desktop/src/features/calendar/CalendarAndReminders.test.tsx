import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import type {
  AppNotificationItem,
  CalendarEntryItem,
  CalendarEventItem,
  ReminderItem,
  SystemApiClient,
} from "@/lib/api/client";
import type { BackendConnectionInfo, BackendTransport } from "@/lib/tauri/backend";

afterEach(() => {
  cleanup();
  window.localStorage.clear();
});

function createPhase7MockApp() {
  const connection: BackendConnectionInfo = {
    status: "ready",
    baseUrl: "http://127.0.0.1:49200",
    token: "test-token",
    restartCount: 0,
    error: null,
  };
  const transport: BackendTransport = {
    isDesktopRuntime: () => true,
    getConnection: vi.fn().mockResolvedValue(connection),
    restart: vi.fn().mockResolvedValue(connection),
    subscribe: vi.fn().mockResolvedValue(() => {}),
  };

  let events: CalendarEventItem[] = [];
  let reminders: ReminderItem[] = [];
  let notifications: AppNotificationItem[] = [
    {
      id: "notif-1",
      reminderId: "rem-1",
      title: "Electricity Bill Due Soon",
      body: "Due in 3 days",
      sourceType: "COMMITMENT",
      sourceEntityId: "comm-1",
      status: "UNREAD",
      nativeDelivered: true,
      deliveredAt: new Date().toISOString(),
      readAt: null,
      dismissedAt: null,
      createdAt: new Date().toISOString(),
    },
  ];

  const todayNoon = new Date();
  todayNoon.setHours(12, 0, 0, 0);

  const staticEntries: CalendarEntryItem[] = [
    {
      id: "task:t-1",
      sourceType: "TASK",
      sourceEntityId: "t-1",
      category: "TASK",
      title: "Prepare Architecture Review",
      description: "",
      startsAt: todayNoon.toISOString(),
      endsAt: new Date(todayNoon.getTime() + 3600_000).toISOString(),
      allDay: false,
      dateOnly: false,
      completed: false,
      status: "TODO",
      priority: "HIGH",
      location: "",
      color: "",
      amount: null,
      currency: null,
    },
  ];

  const client: SystemApiClient = {
    getHealth: vi.fn().mockResolvedValue({
      status: "UP",
      version: "0.1.0",
      dbSchemaVersion: "5",
      uptimeMs: 100,
    }),
    getDiagnostics: vi.fn().mockResolvedValue({
      dataDir: "/tmp/dayflow-test",
      dbSizeBytes: 1024,
      dbSchemaVersion: "5",
      javaVersion: "21.0.10",
      osName: "Mac OS X",
      ollamaEnabled: false,
      ollamaReachable: false,
      uptimeMs: 100,
    }),
    getCalendar: vi.fn(async () => {
      const dynamicEntries: CalendarEntryItem[] = events.map((ev) => ({
        id: `event:${ev.id}`,
        sourceType: "CALENDAR_EVENT",
        sourceEntityId: ev.id,
        category: "PERSONAL_EVENT",
        title: ev.title,
        description: ev.description,
        startsAt: ev.startsAt,
        endsAt: ev.endsAt,
        allDay: ev.allDay,
        dateOnly: false,
        completed: false,
        status: "SCHEDULED",
        priority: null,
        location: ev.location,
        color: ev.color,
        amount: null,
        currency: null,
      }));
      const all = [...staticEntries, ...dynamicEntries];
      return {
        from: new Date().toISOString(),
        to: new Date().toISOString(),
        timezone: "UTC",
        totalEntries: all.length,
        entries: all,
      };
    }),
    createCalendarEvent: vi.fn(async (payload) => {
      const ev: CalendarEventItem = {
        id: `ev-${events.length + 1}`,
        title: String(payload.title),
        description: String(payload.description ?? ""),
        startsAt: String(payload.startsAt),
        endsAt: String(payload.endsAt),
        allDay: Boolean(payload.allDay),
        timezone: "UTC",
        location: String(payload.location ?? ""),
        category: String(payload.category ?? ""),
        color: "",
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
      };
      events = [...events, ev];
      return ev;
    }),
    listNotifications: vi.fn(async () => notifications),
    markNotificationRead: vi.fn(async (id) => {
      notifications = notifications.map((n) =>
        n.id === id ? { ...n, status: "READ" as const } : n
      );
      return notifications.find((n) => n.id === id)!;
    }),
    dismissNotification: vi.fn(async (id: string): Promise<AppNotificationItem> => {
      notifications = notifications.filter((n) => n.id !== id);
      return {
        id,
        reminderId: null,
        title: "",
        body: "",
        sourceType: "CUSTOM",
        sourceEntityId: null,
        status: "DISMISSED",
        nativeDelivered: true,
        deliveredAt: new Date().toISOString(),
        readAt: null,
        dismissedAt: new Date().toISOString(),
        createdAt: new Date().toISOString(),
      };
    }),
    listReminders: vi.fn(async () => reminders),
    createReminder: vi.fn(async (payload) => {
      const r: ReminderItem = {
        id: `rem-${reminders.length + 2}`,
        title: String(payload.title),
        message: String(payload.message ?? ""),
        sourceType: "CUSTOM",
        sourceEntityId: null,
        scheduledAt: String(payload.scheduledAt),
        timezone: "UTC",
        scheduleKind: "FIXED_INSTANT",
        status: "SCHEDULED",
        effectiveStatus: "SCHEDULED",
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
        snoozedUntil: null,
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
      };
      reminders = [...reminders, r];
      return r;
    }),
    snoozeReminder: vi.fn(async (id: string): Promise<ReminderItem> => ({
      id,
      title: "Snoozed",
      message: "",
      sourceType: "COMMITMENT",
      sourceEntityId: "comm-1",
      scheduledAt: new Date().toISOString(),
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
      snoozedUntil: new Date(Date.now() + 900_000).toISOString(),
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
    })),
    getReminderDiagnostics: vi.fn().mockResolvedValue({
      schedulerStatus: "RUNNING",
      pendingCount: 1,
      dueCount: 0,
      failedCount: 0,
      unreadNotificationCount: 1,
      lastSchedulerRunAt: new Date().toISOString(),
      nativeAdapterName: "tauri-macos-local",
      nativeNotificationAvailable: true,
      notificationPermissionState: "granted",
    }),
    reportNotificationPermission: vi.fn().mockResolvedValue({
      schedulerStatus: "RUNNING",
      pendingCount: 1,
      dueCount: 0,
      failedCount: 0,
      unreadNotificationCount: 1,
      lastSchedulerRunAt: null,
      nativeAdapterName: "tauri-macos-local",
      nativeNotificationAvailable: false,
      notificationPermissionState: "unsupported",
    }),
  };

  return { transport, client, clientFactory: () => client };
}

describe("Phase 7 Calendar & Intelligent Reminder Engine UI", () => {
  it("switches Month/Week/Day views, creates a personal event, and manages notifications", async () => {
    const { transport, client, clientFactory } = createPhase7MockApp();
    render(<App transport={transport} clientFactory={clientFactory} />);

    // Navigate to Calendar
    await waitFor(() => {
      expect(screen.getByRole("button", { name: /^Calendar$/i })).toBeTruthy();
    });
    fireEvent.click(screen.getByRole("button", { name: /^Calendar$/i }));

    await waitFor(() => {
      expect(screen.getAllByText("Prepare Architecture Review").length).toBeGreaterThanOrEqual(1);
    });

    // Switch to Week and Day views
    fireEvent.click(screen.getByRole("button", { name: /^week$/i }));
    fireEvent.click(screen.getByRole("button", { name: /^day$/i }));
    fireEvent.click(screen.getByRole("button", { name: /^month$/i }));

    // Create independent personal event
    fireEvent.click(screen.getByRole("button", { name: "New Event" }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText("Title"), {
      target: { value: "Dentist Checkup" },
    });
    fireEvent.click(within(dialog).getByRole("button", { name: "Create Event" }));

    await waitFor(() => {
      expect(client.createCalendarEvent).toHaveBeenCalledTimes(1);
      expect(screen.getAllByText("Dentist Checkup").length).toBeGreaterThanOrEqual(1);
    });

    // Open Notification Center drawer and interact with unread notification
    fireEvent.click(screen.getByRole("button", { name: "Notifications and reminders" }));
    await waitFor(() => {
      expect(screen.getByText("Electricity Bill Due Soon")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: "Snooze" }));
    fireEvent.click(screen.getByRole("button", { name: "15m" }));
    await waitFor(() => {
      expect(client.snoozeReminder).toHaveBeenCalledWith("rem-1", { snoozeMinutes: 15 });
    });

    fireEvent.click(screen.getByRole("button", { name: "Mark Read" }));
    await waitFor(() => {
      expect(client.markNotificationRead).toHaveBeenCalledWith("notif-1");
    });
  });
});
