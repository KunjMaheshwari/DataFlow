import { useCallback, useEffect, useState } from "react";
import {
  AlertTriangle,
  ArrowRight,
  Bell,
  Calendar as CalendarIcon,
  CalendarClock,
  CheckCircle2,
  Clock,
  Inbox,
  ListTodo,
  Plus,
  RefreshCw,
  RotateCcw,
} from "lucide-react";
import { cn } from "@/lib/utils";
import { Button } from "@/components/ui/Button";
import { Checkbox } from "@/components/ui/Controls";
import { Badge, Card, SectionHeader } from "@/components/ui/Surface";
import { EmptyState, ErrorState, LoadingState, useToast } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import { useSettings } from "@/features/settings/SettingsProvider";
import { useReminders } from "@/features/reminders/ReminderProvider";
import { formatDateTime } from "@/lib/datetime/format";
import type { NavRouteId } from "@/features/navigation/navConfig";
import type {
  DashboardOverview,
  DashboardProductivityMetrics,
} from "@/lib/api/client";
import { formatMinorAmount } from "@/features/personal-admin/currencyFormat";
import {
  MOCK_FOCUS_TASKS,
  MOCK_OVERVIEW_METRICS,
  MOCK_UPCOMING_SCHEDULE,
  MOCK_WEEKLY_ACTIVITY,
} from "@/features/dashboard/mockDashboardData";

interface HomeDashboardProps {
  onOpenQuickCapture: (prefill?: string) => void;
  onNavigateRoute?: (route: NavRouteId) => void;
  onOpenNotifications?: () => void;
}

const PRIORITY_DOT: Record<string, string> = {
  URGENT: "bg-[var(--status-error)]",
  HIGH: "bg-[var(--status-warning)]",
  MEDIUM: "bg-[var(--accent)]",
  LOW: "bg-[var(--text-muted)]",
};

function formatDaysRemaining(days: number | null): string {
  if (days === null) return "No due date";
  if (days < 0) return `${Math.abs(days)}d overdue`;
  if (days === 0) return "Due today";
  if (days === 1) return "Tomorrow";
  return `In ${days} days`;
}

export function HomeDashboard({
  onOpenQuickCapture,
  onNavigateRoute,
  onOpenNotifications,
}: HomeDashboardProps) {
  const { apiClient } = useBackendRuntime();
  const { settings } = useSettings();
  const { refresh: refreshReminders } = useReminders();
  const { notify } = useToast();

  const hasLiveDashboardApi = Boolean(apiClient?.getDashboardOverview);
  const timezone = settings.regional.timezone || "UTC";

  const [overview, setOverview] = useState<DashboardOverview | null>(null);
  const [productivity, setProductivity] = useState<DashboardProductivityMetrics | null>(null);
  const [period, setPeriod] = useState<"7d" | "14d">("7d");
  const [loading, setLoading] = useState(hasLiveDashboardApi);
  const [error, setError] = useState<string | null>(null);
  const [inlineInput, setInlineInput] = useState("");
  const [capturing, setCapturing] = useState(false);

  const loadDashboard = useCallback(async () => {
    if (!apiClient?.getDashboardOverview) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const data = await apiClient.getDashboardOverview(timezone);
      setOverview(data);
      setProductivity(data.productivity);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not load dashboard overview.");
    } finally {
      setLoading(false);
    }
  }, [apiClient, timezone]);

  useEffect(() => {
    void loadDashboard();
  }, [loadDashboard]);

  const handleSwitchPeriod = async (next: "7d" | "14d") => {
    setPeriod(next);
    if (!apiClient?.getDashboardProductivity) return;
    try {
      const prod = await apiClient.getDashboardProductivity({ period: next, timezone });
      setProductivity(prod);
    } catch {
      // Keep previous productivity state if range reload fails
    }
  };

  const handleInlineSubmit = async (ev: React.FormEvent) => {
    ev.preventDefault();
    const trimmed = inlineInput.trim();
    if (!trimmed) {
      onOpenQuickCapture();
      return;
    }
    if (!apiClient?.captureText) {
      notify({
        title: "Preview capture recorded",
        description: `"${trimmed}"`,
        tone: "info",
      });
      setInlineInput("");
      return;
    }
    setCapturing(true);
    try {
      await apiClient.captureText({ content: trimmed });
      setInlineInput("");
      notify({
        title: "Captured to Smart Inbox",
        description: trimmed,
        tone: "success",
      });
      await loadDashboard();
    } catch (err) {
      notify({
        title: "Could not capture item",
        description: err instanceof Error ? err.message : "Unknown error",
        tone: "error",
      });
    } finally {
      setCapturing(false);
    }
  };

  const handleCompleteTask = async (taskId: string) => {
    if (!apiClient?.completeTask) return;
    try {
      await apiClient.completeTask(taskId);
      notify({ title: "Task completed", tone: "success" });
      await loadDashboard();
    } catch (err) {
      notify({
        title: "Could not complete task",
        description: err instanceof Error ? err.message : "Unknown error",
        tone: "error",
      });
    }
  };

  const handleSnoozeReminder = async (reminderId: string) => {
    if (!apiClient?.snoozeReminder) return;
    try {
      await apiClient.snoozeReminder(reminderId, { snoozeMinutes: 15 });
      notify({ title: "Reminder snoozed for 15 minutes", tone: "info" });
      await Promise.all([loadDashboard(), refreshReminders()]);
    } catch (err) {
      notify({
        title: "Could not snooze reminder",
        description: err instanceof Error ? err.message : "Unknown error",
        tone: "error",
      });
    }
  };

  const handleDismissReminder = async (reminderId: string) => {
    if (!apiClient?.dismissReminder) return;
    try {
      await apiClient.dismissReminder(reminderId);
      notify({ title: "Reminder dismissed", tone: "info" });
      await Promise.all([loadDashboard(), refreshReminders()]);
    } catch (err) {
      notify({
        title: "Could not dismiss reminder",
        description: err instanceof Error ? err.message : "Unknown error",
        tone: "error",
      });
    }
  };

  const handleRetryInbox = async (itemId: string) => {
    if (!apiClient?.retryInboxItem) return;
    try {
      await apiClient.retryInboxItem(itemId);
      notify({ title: "Re-queued inbox item for processing", tone: "info" });
      await loadDashboard();
    } catch (err) {
      notify({
        title: "Retry failed",
        description: err instanceof Error ? err.message : "Unknown error",
        tone: "error",
      });
    }
  };

  const go = (route: NavRouteId) => onNavigateRoute?.(route);

  // Legacy Phase 2 shell-only test stub fallback (never used when live API client is active)
  if (!hasLiveDashboardApi) {
    const maxWeekly = Math.max(...MOCK_WEEKLY_ACTIVITY.map((d) => d.planned), 1);
    return (
      <div className="space-y-6">
        <section className="flex flex-wrap items-end justify-between gap-4">
          <div className="space-y-1">
            <div className="flex items-center gap-2.5">
              <h1 className="text-[24px] font-semibold tracking-[-0.025em] text-[var(--text-primary)]">
                Welcome back
              </h1>
              <Badge tone="neutral">Preview Data</Badge>
            </div>
            <p className="text-[13px] text-[var(--text-secondary)]">
              Your life, organized. Your data, yours. Forever free.
            </p>
          </div>
          <Button variant="outline" size="sm" leadingIcon={<Plus size={14} />} onClick={() => onOpenQuickCapture()}>
            Quick Capture
          </Button>
        </section>
        <section aria-label="Daily overview" className="grid grid-cols-2 lg:grid-cols-4 gap-3">
          {MOCK_OVERVIEW_METRICS.map((m) => (
            <Card key={m.id} padding="sm">
              <span className="text-xs text-[var(--text-secondary)]">{m.label}</span>
              <p className="text-[22px] font-semibold text-[var(--text-primary)]">{m.value}</p>
            </Card>
          ))}
        </section>
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
          <Card padding="md" className="lg:col-span-7">
            <SectionHeader title="Today's Focus" />
            <p className="text-xs text-[var(--text-muted)]">{MOCK_FOCUS_TASKS.length} items</p>
          </Card>
          <Card padding="md" className="lg:col-span-5">
            <SectionHeader title="Upcoming Schedule" />
            <p className="text-xs text-[var(--text-muted)]">{MOCK_UPCOMING_SCHEDULE.length} items</p>
          </Card>
        </div>
        <Card padding="md">
          <SectionHeader title="Productivity Overview" />
          <div className="h-10 flex items-end gap-2">
            {MOCK_WEEKLY_ACTIVITY.map((d) => (
              <div
                key={d.day}
                className="flex-1 bg-[var(--accent)]/50 rounded-t"
                style={{ height: `${Math.round((d.completed / maxWeekly) * 100)}%` }}
              />
            ))}
          </div>
        </Card>
      </div>
    );
  }

  if (loading && !overview) {
    return <LoadingState label="Loading your daily command center..." />;
  }

  if (error && !overview) {
    return (
      <ErrorState
        title="Could not load dashboard"
        message={error}
        onRetry={() => void loadDashboard()}
      />
    );
  }

  if (!overview) return null;

  const { dailySummary, focusItems, upcomingSchedule, inboxSnapshot, upcomingCommitments, reminderSnapshot } =
    overview;
  const prod = productivity ?? overview.productivity;
  const totalOverdue = dailySummary.overdueTasks + dailySummary.overdueCommitmentsCount;
  const displayName =
    overview.profileDisplayName && overview.profileDisplayName !== "Local User"
      ? `, ${overview.profileDisplayName}`
      : "";

  const maxTrend = Math.max(...prod.dailyTrend.map((d) => d.completedCount), 1);

  return (
    <div className="space-y-6">
      {/* A. Welcome & Daily Overview */}
      <section className="flex flex-wrap items-end justify-between gap-4">
        <div className="space-y-1 min-w-0">
          <h1 className="text-[24px] font-semibold tracking-[-0.025em] text-[var(--text-primary)] leading-tight">
            {overview.greeting}
            {displayName}.
          </h1>
          <p className="text-[13px] text-[var(--text-secondary)]">
            {overview.weekday}, {overview.currentDate} · You have{" "}
            <span className="font-medium text-[var(--text-primary)]">
              {dailySummary.tasksDueToday} task{dailySummary.tasksDueToday === 1 ? "" : "s"}
            </span>{" "}
            due today,{" "}
            <span className="font-medium text-[var(--text-primary)]">
              {dailySummary.upcomingCommitmentsCount} upcoming commitment
              {dailySummary.upcomingCommitmentsCount === 1 ? "" : "s"}
            </span>
            , and{" "}
            <span
              className={cn(
                "font-medium",
                totalOverdue > 0 ? "text-[var(--status-warning)]" : "text-[var(--text-primary)]"
              )}
            >
              {totalOverdue} overdue item{totalOverdue === 1 ? "" : "s"}
            </span>
            .
          </p>
        </div>

        <div className="flex items-center gap-2">
          <Button
            variant="ghost"
            size="sm"
            leadingIcon={<RefreshCw size={13} />}
            onClick={() => void loadDashboard()}
          >
            Refresh
          </Button>
          <Button
            variant="outline"
            size="sm"
            leadingIcon={<Plus size={14} />}
            onClick={() => onOpenQuickCapture()}
          >
            Quick Capture
            <kbd className="ml-1 text-[10px] font-mono text-[var(--text-muted)]">⌘J</kbd>
          </Button>
        </div>
      </section>

      {/* Top 4 Daily KPI Cards */}
      <section aria-label="Daily overview" className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <Card interactive padding="sm" className="space-y-2 cursor-pointer" onClick={() => go("tasks")}>
          <div className="flex items-center justify-between gap-2">
            <span className="text-xs font-medium text-[var(--text-secondary)]">Today&apos;s Tasks</span>
            <ListTodo size={15} className="text-[var(--accent)] shrink-0" />
          </div>
          <div className="flex items-baseline justify-between gap-2">
            <span className="text-[22px] font-semibold tracking-[-0.02em] text-[var(--text-primary)] tabular-nums">
              {dailySummary.tasksDueToday}
            </span>
            <span className="text-[11px] text-[var(--text-muted)] truncate">
              {dailySummary.activePendingTasks} pending total
            </span>
          </div>
        </Card>

        <Card interactive padding="sm" className="space-y-2 cursor-pointer" onClick={() => go("tasks")}>
          <div className="flex items-center justify-between gap-2">
            <span className="text-xs font-medium text-[var(--text-secondary)]">Completed Today</span>
            <CheckCircle2 size={15} className="text-[var(--status-success)] shrink-0" />
          </div>
          <div className="flex items-baseline justify-between gap-2">
            <span className="text-[22px] font-semibold tracking-[-0.02em] text-[var(--text-primary)] tabular-nums">
              {dailySummary.tasksCompletedToday}
            </span>
            <span className="text-[11px] text-[var(--text-muted)] truncate">
              {prod.completionRatePercent}% rate ({prod.period})
            </span>
          </div>
        </Card>

        <Card interactive padding="sm" className="space-y-2 cursor-pointer" onClick={() => go("commitments")}>
          <div className="flex items-center justify-between gap-2">
            <span className="text-xs font-medium text-[var(--text-secondary)]">Upcoming Commitments</span>
            <CalendarClock size={15} className="text-[var(--status-info)] shrink-0" />
          </div>
          <div className="flex items-baseline justify-between gap-2">
            <span className="text-[22px] font-semibold tracking-[-0.02em] text-[var(--text-primary)] tabular-nums">
              {dailySummary.upcomingCommitmentsCount}
            </span>
            <span className="text-[11px] text-[var(--text-muted)] truncate">
              {prod.commitmentsDueSoon} due soon
            </span>
          </div>
        </Card>

        <Card interactive padding="sm" className="space-y-2 cursor-pointer" onClick={() => go("tasks")}>
          <div className="flex items-center justify-between gap-2">
            <span className="text-xs font-medium text-[var(--text-secondary)]">Overdue Items</span>
            <AlertTriangle size={15} className="text-[var(--status-warning)] shrink-0" />
          </div>
          <div className="flex items-baseline justify-between gap-2">
            <span className="text-[22px] font-semibold tracking-[-0.02em] text-[var(--text-primary)] tabular-nums">
              {totalOverdue}
            </span>
            <span className="text-[11px] text-[var(--text-muted)] truncate">
              {dailySummary.dueRemindersCount} due reminders
            </span>
          </div>
        </Card>
      </section>

      {/* Inline Quick Capture Bar (Persists directly to Smart Inbox) */}
      <section aria-label="Inline quick capture">
        <form
          onSubmit={(e) => void handleInlineSubmit(e)}
          className="flex items-center gap-2 p-2 pl-3.5 bg-[var(--bg-elevated)] border border-[var(--border-default)] rounded-[var(--radius-lg)] shadow-[var(--shadow-xs)] focus-within:border-[var(--accent)] transition-colors"
        >
          <Plus size={15} className="text-[var(--text-muted)] shrink-0" />
          <input
            type="text"
            value={inlineInput}
            onChange={(e) => setInlineInput(e.target.value)}
            placeholder="Capture a thought, note, or obligation directly into Smart Inbox..."
            aria-label="Quick capture input"
            className="flex-1 bg-transparent text-[13px] text-[var(--text-primary)] placeholder:text-[var(--text-muted)] focus:outline-none min-w-0"
          />
          <Button type="submit" variant="primary" size="xs" disabled={capturing}>
            Capture
            <ArrowRight size={12} />
          </Button>
        </form>
      </section>

      {/* Main Workspace Grid: Today's Focus + Upcoming Schedule */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
        {/* B. Today's Focus */}
        <section className="lg:col-span-7">
          <Card padding="none" className="overflow-hidden">
            <div className="px-4 py-3 border-b border-[var(--border-subtle)] flex items-center justify-between">
              <SectionHeader
                title="Today's Focus"
                meta={`${focusItems.length} prioritized item${focusItems.length === 1 ? "" : "s"}`}
              />
              <Button variant="ghost" size="xs" onClick={() => go("tasks")}>
                View Tasks
              </Button>
            </div>
            {focusItems.length === 0 ? (
              <div className="p-4">
                <EmptyState
                  icon={<ListTodo size={18} />}
                  title="Nothing urgent in your focus list"
                  description="Create a task or schedule a commitment to plan your day."
                  action={
                    <Button variant="primary" size="xs" onClick={() => go("tasks")}>
                      Create Task
                    </Button>
                  }
                />
              </div>
            ) : (
              <div className="divide-y divide-[var(--border-subtle)]">
                {focusItems.map((item) => (
                  <div
                    key={`${item.sourceType}-${item.id}`}
                    className="px-4 py-2.5 flex items-center justify-between gap-3 hover:bg-[var(--bg-hover)]/50 transition-colors"
                  >
                    <div className="flex items-center gap-3 min-w-0 flex-1">
                      {item.sourceType === "TASK" ? (
                        <Checkbox
                          checked={item.completed}
                          onChange={() => void handleCompleteTask(item.id)}
                          aria-label={`Complete task ${item.title}`}
                        />
                      ) : (
                        <CalendarClock
                          size={15}
                          className="text-[var(--status-info)] shrink-0"
                          aria-label="Commitment item"
                        />
                      )}
                      <button
                        type="button"
                        onClick={() => go(item.sourceType === "COMMITMENT" ? "commitments" : "tasks")}
                        className="min-w-0 flex-1 text-left"
                      >
                        <p className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                          {item.title}
                        </p>
                        <div className="flex items-center gap-2 mt-0.5 text-[11px] text-[var(--text-muted)]">
                          <span>{item.categoryLabel}</span>
                          {item.dueAt && (
                            <>
                              <span>·</span>
                              <span className={item.overdue ? "text-[var(--status-error)] font-medium" : ""}>
                                {formatDateTime(item.dueAt, settings.regional)}
                              </span>
                            </>
                          )}
                        </div>
                      </button>
                    </div>
                    <div className="flex items-center gap-2 shrink-0">
                      <span
                        className={cn(
                          "h-2 w-2 rounded-full",
                          PRIORITY_DOT[item.priority] ?? "bg-[var(--text-muted)]"
                        )}
                        title={item.priority}
                      />
                      <Badge tone={item.overdue ? "error" : item.sourceType === "COMMITMENT" ? "info" : "neutral"}>
                        {item.overdue ? "OVERDUE" : item.sourceType}
                      </Badge>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </Card>
        </section>

        {/* C. Upcoming Schedule */}
        <section className="lg:col-span-5">
          <Card padding="none" className="overflow-hidden h-full flex flex-col">
            <div className="px-4 py-3 border-b border-[var(--border-subtle)] flex items-center justify-between">
              <SectionHeader title="Upcoming Schedule" meta="Next 7 days" />
              <Button variant="ghost" size="xs" onClick={() => go("calendar")}>
                View Calendar
              </Button>
            </div>
            {upcomingSchedule.length === 0 ? (
              <div className="p-4 flex-1 flex items-center justify-center">
                <EmptyState
                  icon={<CalendarIcon size={18} />}
                  title="Schedule is clear"
                  description="Tasks, commitments, and personal events in the next 7 days appear here."
                  action={
                    <Button variant="secondary" size="xs" onClick={() => go("calendar")}>
                      Open Calendar
                    </Button>
                  }
                />
              </div>
            ) : (
              <div className="divide-y divide-[var(--border-subtle)] flex-1 overflow-y-auto max-h-[340px]">
                {upcomingSchedule.map((ev) => (
                  <button
                    key={ev.id}
                    type="button"
                    onClick={() =>
                      go(
                        ev.sourceType === "COMMITMENT"
                          ? "commitments"
                          : ev.sourceType === "TASK" || ev.sourceType === "TASK_DEADLINE"
                            ? "tasks"
                            : "calendar"
                      )
                    }
                    className="w-full text-left px-4 py-2.5 hover:bg-[var(--bg-hover)]/50 transition-colors flex items-start justify-between gap-2"
                  >
                    <div className="min-w-0">
                      <p className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                        {ev.title}
                      </p>
                      <p className="text-[11px] text-[var(--text-muted)] mt-0.5 flex items-center gap-1">
                        <Clock size={11} />
                        {formatDateTime(ev.startsAt, settings.regional)}
                        {ev.location ? ` · ${ev.location}` : ""}
                      </p>
                    </div>
                    <Badge tone="neutral">{ev.category.replace("_", " ")}</Badge>
                  </button>
                ))}
              </div>
            )}
          </Card>
        </section>
      </div>

      {/* Secondary Grid: Upcoming Commitments + Smart Inbox + Reminder Snapshot */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
        {/* E. Upcoming Commitments */}
        <Card padding="none" className="overflow-hidden flex flex-col">
          <div className="px-4 py-3 border-b border-[var(--border-subtle)] flex items-center justify-between">
            <SectionHeader title="Upcoming Commitments" />
            <Button variant="ghost" size="xs" onClick={() => go("commitments")}>
              View All
            </Button>
          </div>
          {upcomingCommitments.length === 0 ? (
            <div className="p-4">
              <EmptyState
                icon={<CalendarClock size={18} />}
                title="No upcoming commitments"
                description="Track bills, renewals, appointments, and interviews locally."
                action={
                  <Button variant="secondary" size="xs" onClick={() => go("commitments")}>
                    Create Commitment
                  </Button>
                }
              />
            </div>
          ) : (
            <div className="divide-y divide-[var(--border-subtle)]">
              {upcomingCommitments.slice(0, 5).map((c) => (
                <button
                  key={c.id}
                  type="button"
                  onClick={() => go("commitments")}
                  className="w-full text-left px-4 py-2.5 hover:bg-[var(--bg-hover)]/50 transition-colors flex items-center justify-between gap-2"
                >
                  <div className="min-w-0">
                    <p className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                      {c.title}
                    </p>
                    <p className="text-[11px] text-[var(--text-muted)] mt-0.5">
                      {c.commitmentType.replace("_", " ")} · {formatDaysRemaining(c.daysRemaining)}
                    </p>
                  </div>
                  <Badge
                    tone={
                      c.effectiveStatus === "OVERDUE"
                        ? "error"
                        : c.effectiveStatus === "DUE"
                          ? "warning"
                          : "neutral"
                    }
                  >
                    {c.effectiveStatus}
                  </Badge>
                </button>
              ))}
            </div>
          )}
        </Card>

        {/* D. Smart Inbox Snapshot */}
        <Card padding="none" className="overflow-hidden flex flex-col">
          <div className="px-4 py-3 border-b border-[var(--border-subtle)] flex items-center justify-between">
            <SectionHeader title="Smart Inbox" meta={`${inboxSnapshot.awaitingReviewCount} to review`} />
            <Button variant="ghost" size="xs" onClick={() => go("inbox")}>
              Open Inbox
            </Button>
          </div>
          <div className="px-4 py-2.5 grid grid-cols-4 gap-2 border-b border-[var(--border-subtle)] bg-[var(--bg-secondary)]/50 text-center">
            <div>
              <p className="text-sm font-semibold text-[var(--text-primary)] tabular-nums">
                {inboxSnapshot.awaitingReviewCount}
              </p>
              <p className="text-[10px] text-[var(--text-muted)]">Review</p>
            </div>
            <div>
              <p className="text-sm font-semibold text-[var(--text-primary)] tabular-nums">
                {inboxSnapshot.processingCount}
              </p>
              <p className="text-[10px] text-[var(--text-muted)]">Active</p>
            </div>
            <div>
              <p className="text-sm font-semibold text-[var(--text-primary)] tabular-nums">
                {inboxSnapshot.needsOcrCount}
              </p>
              <p className="text-[10px] text-[var(--text-muted)]">OCR</p>
            </div>
            <div>
              <p className="text-sm font-semibold text-[var(--status-error)] tabular-nums">
                {inboxSnapshot.failedCount}
              </p>
              <p className="text-[10px] text-[var(--text-muted)]">Failed</p>
            </div>
          </div>
          {inboxSnapshot.recentItems.length === 0 ? (
            <div className="p-4">
              <EmptyState
                icon={<Inbox size={18} />}
                title="Inbox is clear"
                description="Use Universal Capture (⌘J) for notes, PDFs, or screenshots."
              />
            </div>
          ) : (
            <div className="divide-y divide-[var(--border-subtle)]">
              {inboxSnapshot.recentItems.map((it) => (
                <div
                  key={it.id}
                  className="px-4 py-2 flex items-center justify-between gap-2 text-xs"
                >
                  <button
                    type="button"
                    onClick={() => go("inbox")}
                    className="min-w-0 flex-1 text-left truncate text-[var(--text-primary)] hover:underline"
                  >
                    {it.title}
                  </button>
                  <div className="flex items-center gap-1.5 shrink-0">
                    {it.processingStatus === "FAILED" && (
                      <Button
                        variant="ghost"
                        size="xs"
                        leadingIcon={<RotateCcw size={11} />}
                        onClick={() => void handleRetryInbox(it.id)}
                      >
                        Retry
                      </Button>
                    )}
                    <Badge tone={it.processingStatus === "FAILED" ? "error" : "neutral"}>
                      {it.processingStatus.replace(/_/g, " ")}
                    </Badge>
                  </div>
                </div>
              ))}
            </div>
          )}
        </Card>

        {/* F. Reminder Center Snapshot */}
        <Card padding="none" className="overflow-hidden flex flex-col">
          <div className="px-4 py-3 border-b border-[var(--border-subtle)] flex items-center justify-between">
            <SectionHeader
              title="Reminders"
              meta={`${reminderSnapshot.upcomingCount} active · ${reminderSnapshot.dueCount} due`}
            />
            <Button
              variant="ghost"
              size="xs"
              onClick={() => (onOpenNotifications ? onOpenNotifications() : go("calendar"))}
            >
              Open Center
            </Button>
          </div>
          {reminderSnapshot.items.length === 0 ? (
            <div className="p-4">
              <EmptyState
                icon={<Bell size={18} />}
                title="No active reminders"
                description="Schedule local reminders from Calendar, Tasks, or Commitments."
              />
            </div>
          ) : (
            <div className="divide-y divide-[var(--border-subtle)]">
              {reminderSnapshot.items.slice(0, 5).map((r) => (
                <div key={r.id} className="px-4 py-2.5 space-y-1.5">
                  <div className="flex items-center justify-between gap-2">
                    <p className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                      {r.title}
                    </p>
                    <Badge tone={r.effectiveStatus === "DUE" ? "warning" : "neutral"}>
                      {r.effectiveStatus}
                    </Badge>
                  </div>
                  <div className="flex items-center justify-between gap-2 text-[11px] text-[var(--text-muted)]">
                    <span>
                      {formatDateTime(r.snoozedUntil ?? r.scheduledAt, settings.regional)}
                    </span>
                    <div className="flex items-center gap-1">
                      <button
                        type="button"
                        onClick={() => void handleSnoozeReminder(r.id)}
                        className="px-1.5 py-0.5 rounded hover:bg-[var(--bg-hover)] text-[var(--text-secondary)]"
                      >
                        Snooze 15m
                      </button>
                      <button
                        type="button"
                        onClick={() => void handleDismissReminder(r.id)}
                        className="px-1.5 py-0.5 rounded hover:bg-[var(--bg-hover)] text-[var(--text-secondary)]"
                      >
                        Dismiss
                      </button>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>

      {/* F2. Personal Admin & Financial Obligations Summary */}
      {hasLiveDashboardApi && overview?.personalAdminSnapshot && (
        <section aria-label="Personal Admin summary">
          <Card padding="md" className="space-y-3">
            <SectionHeader
              title="Personal Admin"
              meta={`${overview.personalAdminSnapshot.totalActiveObligations} active obligations`}
              action={
                <Button
                  variant="ghost"
                  size="xs"
                  trailingIcon={<ArrowRight size={12} />}
                  onClick={() => onNavigateRoute?.("personal-admin")}
                >
                  Open Personal Admin
                </Button>
              }
            />
            <div className="grid grid-cols-2 sm:grid-cols-6 gap-2.5 text-xs">
              <div className="p-2.5 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
                <p className="text-[var(--text-muted)]">Bills Due Soon</p>
                <p className="text-base font-semibold tabular-nums mt-0.5 text-[var(--status-warning)]">
                  {overview.personalAdminSnapshot.billsDueSoon}
                </p>
              </div>
              <div className="p-2.5 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
                <p className="text-[var(--text-muted)]">Sub Renewals</p>
                <p className="text-base font-semibold tabular-nums mt-0.5 text-[var(--accent)]">
                  {overview.personalAdminSnapshot.upcomingSubscriptionRenewals}
                </p>
              </div>
              <div className="p-2.5 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
                <p className="text-[var(--text-muted)]">Insurance</p>
                <p className="text-base font-semibold tabular-nums mt-0.5 text-[var(--text-primary)]">
                  {overview.personalAdminSnapshot.insuranceRenewals}
                </p>
              </div>
              <div className="p-2.5 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
                <p className="text-[var(--text-muted)]">Warranties</p>
                <p className="text-base font-semibold tabular-nums mt-0.5 text-[var(--text-primary)]">
                  {overview.personalAdminSnapshot.expiringWarranties}
                </p>
              </div>
              <div className="p-2.5 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
                <p className="text-[var(--text-muted)]">Doc Renewals</p>
                <p className="text-base font-semibold tabular-nums mt-0.5 text-[var(--text-primary)]">
                  {overview.personalAdminSnapshot.expiringDocuments}
                </p>
              </div>
              <div className="p-2.5 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
                <p className="text-[var(--text-muted)]">Overdue</p>
                <p
                  className={cn(
                    "text-base font-semibold tabular-nums mt-0.5",
                    overview.personalAdminSnapshot.overdueObligations > 0
                      ? "text-[var(--status-error)]"
                      : "text-[var(--status-success)]"
                  )}
                >
                  {overview.personalAdminSnapshot.overdueObligations}
                </p>
              </div>
            </div>

            {overview.personalAdminSnapshot.upcomingItems.length > 0 && (
              <div className="divide-y divide-[var(--border-subtle)] border-t border-[var(--border-subtle)] pt-1">
                {overview.personalAdminSnapshot.upcomingItems.slice(0, 4).map((item) => (
                  <div
                    key={`${item.obligationType}-${item.id}`}
                    className="py-2 flex items-center justify-between gap-3 text-xs"
                  >
                    <div className="min-w-0 flex items-center gap-2">
                      <Badge tone={item.daysRemaining < 0 ? "error" : "neutral"}>
                        {item.obligationType}
                      </Badge>
                      <span className="font-medium text-[var(--text-primary)] truncate">
                        {item.title}
                      </span>
                      {item.provider && (
                        <span className="text-[var(--text-muted)] truncate hidden sm:inline">
                          · {item.provider}
                        </span>
                      )}
                    </div>
                    <div className="flex items-center gap-2 shrink-0">
                      {item.amountMinor !== null && item.currency && (
                        <span className="font-mono text-[var(--text-primary)] tabular-nums">
                          {formatMinorAmount(
                            item.amountMinor,
                            item.currency,
                            item.minorUnitScale
                          )}
                        </span>
                      )}
                      <span className="text-[var(--text-muted)] tabular-nums">{item.date}</span>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </Card>
        </section>
      )}

      {/* G. Productivity Statistics & 7-Day Trend */}
      <section aria-label="Productivity overview">
        <Card padding="md" className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <SectionHeader
              title="Productivity Overview"
              meta={`${prod.completedInPeriod} tasks completed (${prod.fromDate} to ${prod.toDate}) · ${prod.completionRatePercent}% completion rate`}
            />
            <div className="inline-flex rounded-[var(--radius-md)] border border-[var(--border-default)] bg-[var(--bg-secondary)] p-0.5">
              {(["7d", "14d"] as const).map((p) => (
                <button
                  key={p}
                  type="button"
                  onClick={() => void handleSwitchPeriod(p)}
                  className={cn(
                    "px-2.5 py-1 text-[11px] font-medium rounded-[var(--radius-sm)] transition-colors",
                    period === p
                      ? "bg-[var(--bg-elevated)] text-[var(--text-primary)] shadow-[var(--shadow-xs)]"
                      : "text-[var(--text-muted)] hover:text-[var(--text-primary)]"
                  )}
                >
                  {p === "7d" ? "7 Days" : "14 Days"}
                </button>
              ))}
            </div>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-5 gap-3 text-xs">
            <div className="p-2.5 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
              <p className="text-[var(--text-muted)]">Completed Today</p>
              <p className="text-base font-semibold text-[var(--text-primary)] tabular-nums mt-0.5">
                {prod.completedToday}
              </p>
            </div>
            <div className="p-2.5 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
              <p className="text-[var(--text-muted)]">Completed ({prod.period})</p>
              <p className="text-base font-semibold text-[var(--text-primary)] tabular-nums mt-0.5">
                {prod.completedInPeriod}
              </p>
            </div>
            <div className="p-2.5 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
              <p className="text-[var(--text-muted)]">Pending Tasks</p>
              <p className="text-base font-semibold text-[var(--text-primary)] tabular-nums mt-0.5">
                {prod.pendingTasks}
              </p>
            </div>
            <div className="p-2.5 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
              <p className="text-[var(--text-muted)]">Overdue Tasks</p>
              <p className="text-base font-semibold text-[var(--status-warning)] tabular-nums mt-0.5">
                {prod.overdueTasks}
              </p>
            </div>
            <div className="p-2.5 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
              <p className="text-[var(--text-muted)]">Completion Rate</p>
              <p className="text-base font-semibold text-[var(--status-success)] tabular-nums mt-0.5">
                {prod.completionRatePercent}%
              </p>
            </div>
          </div>

          {/* Zero-dependency completion trend bar chart */}
          <div className="pt-2">
            <div
              role="img"
              aria-label={`Task completion trend over ${prod.period}`}
              className="h-[110px] flex items-end gap-2"
            >
              {prod.dailyTrend.map((point) => {
                const heightPct =
                  point.completedCount === 0
                    ? 6
                    : Math.max(14, Math.round((point.completedCount / maxTrend) * 100));
                return (
                  <div
                    key={point.date}
                    className="flex-1 flex flex-col items-center gap-1.5 h-full justify-end min-w-0"
                  >
                    <span className="text-[10px] font-mono text-[var(--text-muted)] tabular-nums">
                      {point.completedCount}
                    </span>
                    <div
                      title={`${point.date}: ${point.completedCount} completed`}
                      className={cn(
                        "w-full max-w-[36px] rounded-t-[4px] transition-all",
                        point.completedCount > 0
                          ? "bg-[var(--accent)]"
                          : "bg-[var(--border-subtle)]"
                      )}
                      style={{ height: `${heightPct}%` }}
                    />
                    <span className="text-[10px] text-[var(--text-muted)] truncate">
                      {point.dayLabel}
                    </span>
                  </div>
                );
              })}
            </div>
          </div>
        </Card>
      </section>
    </div>
  );
}
