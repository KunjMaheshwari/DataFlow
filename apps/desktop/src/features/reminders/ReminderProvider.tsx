import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import { useSettings } from "@/features/settings/SettingsProvider";
import { useToast } from "@/components/feedback/Feedback";
import type {
  AppNotificationItem,
  ReminderDiagnostics,
  ReminderItem,
} from "@/lib/api/client";
import {
  getNativeNotificationStatus,
  sendNativeDesktopNotification,
  setNativeNotificationPermission,
  type NativeNotificationStatus,
  type NotificationPermissionState,
} from "@/lib/tauri/notifications";

interface ReminderContextValue {
  notifications: AppNotificationItem[];
  reminders: ReminderItem[];
  diagnostics: ReminderDiagnostics | null;
  nativeStatus: NativeNotificationStatus;
  unreadCount: number;
  loading: boolean;
  refresh: () => Promise<void>;
  updatePermission: (next: NotificationPermissionState) => Promise<void>;
  sendTestNotification: () => Promise<void>;
}

const DEFAULT_NATIVE_STATUS: NativeNotificationStatus = {
  platform: "web",
  nativeAvailable: false,
  permission: "unsupported",
};

const ReminderContext = createContext<ReminderContextValue | null>(null);

export function ReminderProvider({ children }: { children: ReactNode }) {
  const { apiClient: client, phase } = useBackendRuntime();
  const { settings } = useSettings();
  const { notify } = useToast();

  const [notifications, setNotifications] = useState<AppNotificationItem[]>([]);
  const [reminders, setReminders] = useState<ReminderItem[]>([]);
  const [diagnostics, setDiagnostics] = useState<ReminderDiagnostics | null>(null);
  const [nativeStatus, setNativeStatus] = useState<NativeNotificationStatus>(DEFAULT_NATIVE_STATUS);
  const [loading, setLoading] = useState(false);

  const dispatchedIdsRef = useRef<Set<string>>(new Set());

  const refresh = useCallback(async () => {
    if (phase !== "ready" || !client) return;
    setLoading(true);
    try {
      const [notifs, rems, diag] = await Promise.all([
        client.listNotifications ? client.listNotifications({ includeDismissed: false, limit: 100 }) : Promise.resolve([]),
        client.listReminders ? client.listReminders({ includeTerminal: false, limit: 100 }) : Promise.resolve([]),
        client.getReminderDiagnostics ? client.getReminderDiagnostics() : Promise.resolve(null),
      ]);
      setNotifications(notifs);
      setReminders(rems);
      setDiagnostics(diag);

      // Dispatch any unread notifications not yet sent natively
      if (settings.notifications.enabled && client.markNotificationNativeDelivered) {
        for (const n of notifs) {
          if (n.status === "UNREAD" && !n.nativeDelivered && !dispatchedIdsRef.current.has(n.id)) {
            dispatchedIdsRef.current.add(n.id);
            if (nativeStatus.nativeAvailable && nativeStatus.permission === "granted") {
              const res = await sendNativeDesktopNotification(
                n.title,
                n.body,
                settings.notifications.soundEnabled
              );
              if (!res.delivered) {
                notify({ title: n.title, description: n.body, tone: "info" });
              }
            } else {
              notify({ title: n.title, description: n.body, tone: "info" });
            }
            await client.markNotificationNativeDelivered(n.id).catch(() => {});
          }
        }
      }
    } catch {
      // Non-fatal background sync error
    } finally {
      setLoading(false);
    }
  }, [client, phase, settings.notifications.enabled, settings.notifications.soundEnabled, nativeStatus, notify]);

  // Probe OS notification status once on mount and report to backend
  useEffect(() => {
    let active = true;
    void (async () => {
      const status = await getNativeNotificationStatus();
      if (!active) return;
      setNativeStatus(status);
      if (phase === "ready" && client?.reportNotificationPermission) {
        const diag = await client
          .reportNotificationPermission({
            nativeAvailable: status.nativeAvailable,
            permissionState: status.permission,
          })
          .catch(() => null);
        if (active && diag) setDiagnostics(diag);
      }
    })();
    return () => {
      active = false;
    };
  }, [client, phase]);

  // Initial load + gentle 15s background refresh while workspace is open
  useEffect(() => {
    if (phase !== "ready" || !client) return;
    void refresh();
    const timer = window.setInterval(() => {
      void refresh();
    }, 15_000);
    return () => window.clearInterval(timer);
  }, [phase, client, refresh]);

  const updatePermission = useCallback(
    async (next: NotificationPermissionState) => {
      const updated = await setNativeNotificationPermission(next);
      setNativeStatus(updated);
      if (client?.reportNotificationPermission) {
        const diag = await client
          .reportNotificationPermission({
            nativeAvailable: updated.nativeAvailable,
            permissionState: updated.permission,
          })
          .catch(() => null);
        if (diag) setDiagnostics(diag);
      }
    },
    [client]
  );

  const sendTestNotification = useCallback(async () => {
    const title = settings.notifications.genericNotificationText
      ? "Kunj’s Productivity App Reminder"
      : "Kunj’s Productivity App Test Notification";
    const body = settings.notifications.genericNotificationText
      ? "You have a local reminder notification."
      : "Local desktop notifications are configured and working offline.";
    const res = await sendNativeDesktopNotification(
      title,
      body,
      settings.notifications.soundEnabled
    );
    if (res.delivered) {
      notify({
        title: "Native notification dispatched",
        description: "Delivered via macOS/OS local notification center.",
        tone: "success",
      });
    } else {
      notify({
        title,
        description: res.fallbackReason ?? "Showing in-app notification fallback.",
        tone: "info",
      });
    }
  }, [settings.notifications.genericNotificationText, settings.notifications.soundEnabled, notify]);

  const unreadCount = useMemo(
    () => notifications.filter((n) => n.status === "UNREAD").length,
    [notifications]
  );

  const value = useMemo<ReminderContextValue>(
    () => ({
      notifications,
      reminders,
      diagnostics,
      nativeStatus,
      unreadCount,
      loading,
      refresh,
      updatePermission,
      sendTestNotification,
    }),
    [
      notifications,
      reminders,
      diagnostics,
      nativeStatus,
      unreadCount,
      loading,
      refresh,
      updatePermission,
      sendTestNotification,
    ]
  );

  return <ReminderContext.Provider value={value}>{children}</ReminderContext.Provider>;
}

export function useReminders(): ReminderContextValue {
  const ctx = useContext(ReminderContext);
  if (!ctx) {
    return {
      notifications: [],
      reminders: [],
      diagnostics: null,
      nativeStatus: DEFAULT_NATIVE_STATUS,
      unreadCount: 0,
      loading: false,
      refresh: async () => {},
      updatePermission: async () => {},
      sendTestNotification: async () => {},
    };
  }
  return ctx;
}
