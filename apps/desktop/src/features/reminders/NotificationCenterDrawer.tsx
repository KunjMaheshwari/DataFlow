import { useState } from "react";
import {
  AlertTriangle,
  Bell,
  BellOff,
  Check,
  Clock,
  ExternalLink,
  Plus,
  RefreshCw,
  X,
} from "lucide-react";
import { Button, IconButton } from "@/components/ui/Button";
import { Badge } from "@/components/ui/Surface";
import { EmptyState } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import { useSettings } from "@/features/settings/SettingsProvider";
import { useToast } from "@/components/feedback/Feedback";
import { useReminders } from "@/features/reminders/ReminderProvider";
import { ReminderQuickDialog } from "@/features/reminders/ReminderQuickDialog";
import { formatDateTime } from "@/lib/datetime/format";
import type { NavRouteId } from "@/features/navigation/navConfig";
import type { ReminderSourceType } from "@/lib/api/client";

interface NotificationCenterDrawerProps {
  open: boolean;
  onClose: () => void;
  onNavigateRoute: (route: NavRouteId) => void;
}

const SNOOZE_OPTIONS = [
  { label: "5m", minutes: 5 },
  { label: "15m", minutes: 15 },
  { label: "30m", minutes: 30 },
  { label: "1h", minutes: 60 },
  { label: "Tomorrow", minutes: 1440 },
];

export function NotificationCenterDrawer({
  open,
  onClose,
  onNavigateRoute,
}: NotificationCenterDrawerProps) {
  const { apiClient: client } = useBackendRuntime();
  const { settings } = useSettings();
  const { notify } = useToast();
  const { notifications, reminders, diagnostics, nativeStatus, refresh } = useReminders();

  const [tab, setTab] = useState<"notifications" | "upcoming" | "diagnostics">("notifications");
  const [createOpen, setCreateOpen] = useState(false);
  const [snoozeTargetId, setSnoozeTargetId] = useState<string | null>(null);

  if (!open) return null;

  const navigateToSource = (sourceType: ReminderSourceType) => {
    if (sourceType === "TASK" || sourceType === "TASK_DEADLINE") {
      onNavigateRoute("tasks");
    } else if (sourceType === "COMMITMENT") {
      onNavigateRoute("commitments");
    } else if (sourceType === "CALENDAR_EVENT") {
      onNavigateRoute("calendar");
    }
    onClose();
  };

  const handleMarkRead = async (id: string) => {
    if (!client?.markNotificationRead) return;
    await client.markNotificationRead(id);
    await refresh();
  };

  const handleDismissNotif = async (id: string) => {
    if (!client?.dismissNotification) return;
    await client.dismissNotification(id);
    await refresh();
  };

  const handleSnoozeReminder = async (reminderId: string, minutes: number) => {
    if (!client?.snoozeReminder) return;
    try {
      await client.snoozeReminder(reminderId, { snoozeMinutes: minutes });
      setSnoozeTargetId(null);
      notify({
        title: "Reminder snoozed",
        description: `Rescheduled for ${minutes >= 1440 ? "tomorrow" : `${minutes} minutes from now`}.`,
        tone: "info",
      });
      await refresh();
    } catch (err) {
      notify({
        title: "Could not snooze reminder",
        description: err instanceof Error ? err.message : "Unknown error",
        tone: "error",
      });
    }
  };

  const handleDismissReminder = async (reminderId: string) => {
    if (!client?.dismissReminder) return;
    await client.dismissReminder(reminderId);
    notify({ title: "Reminder dismissed", tone: "info" });
    await refresh();
  };

  return (
    <>
      <div
        className="fixed inset-0 z-40 bg-black/30"
        onClick={onClose}
        aria-hidden="true"
      />
      <aside
        role="dialog"
        aria-label="Notification Center"
        className="fixed top-0 right-0 bottom-0 z-50 w-full max-w-[420px] bg-[var(--bg-elevated)] border-l border-[var(--border-subtle)] shadow-[var(--shadow-lg)] flex flex-col"
      >
        {/* Header */}
        <div className="px-4 py-3.5 border-b border-[var(--border-subtle)] flex items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Bell size={16} className="text-[var(--accent)]" />
            <h2 className="text-[14px] font-semibold text-[var(--text-primary)]">
              Notifications & Reminders
            </h2>
          </div>
          <div className="flex items-center gap-1">
            <Button
              variant="secondary"
              size="xs"
              leadingIcon={<Plus size={12} />}
              onClick={() => setCreateOpen(true)}
            >
              New Reminder
            </Button>
            <IconButton label="Refresh reminders" size="xs" onClick={() => void refresh()}>
              <RefreshCw size={13} />
            </IconButton>
            <IconButton label="Close notification center" size="xs" onClick={onClose}>
              <X size={14} />
            </IconButton>
          </div>
        </div>

        {/* Permission Denied Banner (graceful fallback) */}
        {nativeStatus.permission === "denied" && (
          <div className="mx-4 mt-3 px-3 py-2.5 rounded-[var(--radius-md)] bg-[var(--warning-subtle)] border border-[var(--border-subtle)] flex items-start gap-2 text-xs text-[var(--text-primary)]">
            <BellOff size={14} className="text-[var(--warning)] shrink-0 mt-0.5" />
            <div>
              <p className="font-medium">Desktop notifications are disabled</p>
              <p className="text-[var(--text-secondary)] mt-0.5">
                Reminders are still delivered here in-app. You can update notification permissions in Settings.
              </p>
            </div>
          </div>
        )}

        {/* Tabs */}
        <div className="px-4 pt-3 flex items-center gap-1 border-b border-[var(--border-subtle)]">
          {(
            [
              { id: "notifications", label: `Inbox (${notifications.length})` },
              { id: "upcoming", label: `Upcoming (${reminders.length})` },
              { id: "diagnostics", label: "Diagnostics" },
            ] as const
          ).map((t) => (
            <button
              key={t.id}
              type="button"
              onClick={() => setTab(t.id)}
              className={`px-3 py-2 text-xs font-medium border-b-2 transition-colors ${
                tab === t.id
                  ? "border-[var(--accent)] text-[var(--text-primary)]"
                  : "border-transparent text-[var(--text-muted)] hover:text-[var(--text-primary)]"
              }`}
            >
              {t.label}
            </button>
          ))}
        </div>

        {/* Body */}
        <div className="flex-1 overflow-y-auto p-4 space-y-2.5">
          {tab === "notifications" && (
            <>
              {notifications.length === 0 ? (
                <EmptyState
                  icon={<Bell size={20} />}
                  title="All caught up"
                  description="Delivered local reminders and alerts will appear here."
                />
              ) : (
                notifications.map((n) => (
                  <div
                    key={n.id}
                    className={`p-3 rounded-[var(--radius-md)] border transition-colors ${
                      n.status === "UNREAD"
                        ? "bg-[var(--bg-secondary)] border-[var(--accent)]/40"
                        : "bg-[var(--bg-primary)] border-[var(--border-subtle)]"
                    }`}
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <div className="flex items-center gap-1.5">
                          {n.status === "UNREAD" && (
                            <span className="h-1.5 w-1.5 rounded-full bg-[var(--accent)] shrink-0" />
                          )}
                          <p className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                            {n.title}
                          </p>
                        </div>
                        {n.body && (
                          <p className="text-xs text-[var(--text-secondary)] mt-1 leading-relaxed">
                            {n.body}
                          </p>
                        )}
                        <p className="text-[11px] text-[var(--text-muted)] mt-1.5">
                          {formatDateTime(n.deliveredAt, settings.regional)}
                        </p>
                      </div>
                      <Badge tone={n.status === "UNREAD" ? "accent" : "neutral"}>
                        {n.status}
                      </Badge>
                    </div>
                    <div className="mt-2.5 flex flex-wrap items-center gap-1.5">
                      {n.status === "UNREAD" && (
                        <Button
                          variant="ghost"
                          size="xs"
                          leadingIcon={<Check size={12} />}
                          onClick={() => void handleMarkRead(n.id)}
                        >
                          Mark Read
                        </Button>
                      )}
                      {n.reminderId && (
                        <Button
                          variant="ghost"
                          size="xs"
                          leadingIcon={<Clock size={12} />}
                          onClick={() =>
                            setSnoozeTargetId(snoozeTargetId === n.reminderId ? null : n.reminderId)
                          }
                        >
                          Snooze
                        </Button>
                      )}
                      <Button
                        variant="ghost"
                        size="xs"
                        onClick={() => void handleDismissNotif(n.id)}
                      >
                        Dismiss
                      </Button>
                      {n.sourceType !== "CUSTOM" && (
                        <Button
                          variant="ghost"
                          size="xs"
                          leadingIcon={<ExternalLink size={12} />}
                          onClick={() => navigateToSource(n.sourceType)}
                        >
                          Open
                        </Button>
                      )}
                    </div>

                    {n.reminderId && snoozeTargetId === n.reminderId && (
                      <div className="mt-2 pt-2 border-t border-[var(--border-subtle)] flex flex-wrap gap-1.5">
                        {SNOOZE_OPTIONS.map((opt) => (
                          <Button
                            key={opt.minutes}
                            variant="secondary"
                            size="xs"
                            onClick={() => void handleSnoozeReminder(n.reminderId!, opt.minutes)}
                          >
                            {opt.label}
                          </Button>
                        ))}
                      </div>
                    )}
                  </div>
                ))
              )}
            </>
          )}

          {tab === "upcoming" && (
            <>
              {reminders.length === 0 ? (
                <EmptyState
                  icon={<Clock size={20} />}
                  title="No upcoming reminders"
                  description="Schedule a reminder from Calendar, Tasks, Commitments, or click New Reminder."
                  action={
                    <Button variant="primary" size="sm" onClick={() => setCreateOpen(true)}>
                      Schedule Reminder
                    </Button>
                  }
                />
              ) : (
                reminders.map((r) => (
                  <div
                    key={r.id}
                    className="p-3 rounded-[var(--radius-md)] bg-[var(--bg-primary)] border border-[var(--border-subtle)] space-y-2"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <p className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                          {r.title}
                        </p>
                        <p className="text-[11px] text-[var(--text-muted)] mt-0.5">
                          {r.status === "SNOOZED" && r.snoozedUntil
                            ? `Snoozed until ${formatDateTime(r.snoozedUntil, settings.regional)}`
                            : formatDateTime(r.scheduledAt, settings.regional)}
                          {r.repeatActive && r.repeatFrequency
                            ? ` • Repeats ${r.repeatFrequency.toLowerCase()}`
                            : ""}
                        </p>
                      </div>
                      <Badge
                        tone={
                          r.effectiveStatus === "DUE"
                            ? "warning"
                            : r.status === "FAILED"
                              ? "error"
                              : "neutral"
                        }
                      >
                        {r.effectiveStatus}
                      </Badge>
                    </div>
                    <div className="flex flex-wrap items-center gap-1.5">
                      <Button
                        variant="ghost"
                        size="xs"
                        leadingIcon={<Clock size={12} />}
                        onClick={() => setSnoozeTargetId(snoozeTargetId === r.id ? null : r.id)}
                      >
                        Snooze
                      </Button>
                      <Button
                        variant="ghost"
                        size="xs"
                        onClick={() => void handleDismissReminder(r.id)}
                      >
                        Dismiss
                      </Button>
                      {r.sourceType !== "CUSTOM" && (
                        <Button
                          variant="ghost"
                          size="xs"
                          leadingIcon={<ExternalLink size={12} />}
                          onClick={() => navigateToSource(r.sourceType)}
                        >
                          Open Source
                        </Button>
                      )}
                    </div>
                    {snoozeTargetId === r.id && (
                      <div className="pt-2 border-t border-[var(--border-subtle)] flex flex-wrap gap-1.5">
                        {SNOOZE_OPTIONS.map((opt) => (
                          <Button
                            key={opt.minutes}
                            variant="secondary"
                            size="xs"
                            onClick={() => void handleSnoozeReminder(r.id, opt.minutes)}
                          >
                            {opt.label}
                          </Button>
                        ))}
                      </div>
                    )}
                  </div>
                ))
              )}
            </>
          )}

          {tab === "diagnostics" && (
            <div className="space-y-3 text-xs">
              <div className="p-3 rounded-[var(--radius-md)] bg-[var(--bg-primary)] border border-[var(--border-subtle)] space-y-2">
                <p className="font-semibold text-[var(--text-primary)]">Local Reminder Scheduler</p>
                <div className="grid grid-cols-2 gap-y-1.5 text-[var(--text-secondary)]">
                  <span>Status</span>
                  <span className="font-mono text-right text-[var(--text-primary)]">
                    {diagnostics?.schedulerStatus ?? "UNKNOWN"}
                  </span>
                  <span>Pending reminders</span>
                  <span className="font-mono text-right text-[var(--text-primary)]">
                    {diagnostics?.pendingCount ?? 0}
                  </span>
                  <span>Due now</span>
                  <span className="font-mono text-right text-[var(--text-primary)]">
                    {diagnostics?.dueCount ?? 0}
                  </span>
                  <span>Failed deliveries</span>
                  <span className="font-mono text-right text-[var(--text-primary)]">
                    {diagnostics?.failedCount ?? 0}
                  </span>
                  <span>Native adapter</span>
                  <span className="font-mono text-right text-[var(--text-primary)]">
                    {diagnostics?.nativeAdapterName ?? nativeStatus.platform}
                  </span>
                  <span>Permission state</span>
                  <span className="font-mono text-right text-[var(--text-primary)]">
                    {nativeStatus.permission}
                  </span>
                </div>
              </div>
              {diagnostics && diagnostics.failedCount > 0 && (
                <div className="p-2.5 rounded-[var(--radius-md)] bg-[var(--danger-subtle)] text-[var(--danger)] flex items-center gap-2">
                  <AlertTriangle size={14} />
                  <span>{diagnostics.failedCount} reminder(s) exhausted retry attempts.</span>
                </div>
              )}
            </div>
          )}
        </div>
      </aside>

      <ReminderQuickDialog
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        onCreated={() => void refresh()}
      />
    </>
  );
}
