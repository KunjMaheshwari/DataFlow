import { useState } from "react";
import {
  AlertTriangle,
  ArrowRight,
  CalendarClock,
  CheckCircle2,
  Clock,
  ListTodo,
  Plus,
} from "lucide-react";
import { cn } from "@/lib/utils";
import { Button } from "@/components/ui/Button";
import { Checkbox } from "@/components/ui/Controls";
import { Badge, Card, SectionHeader } from "@/components/ui/Surface";
import { useToast } from "@/components/feedback/Feedback";
import {
  MOCK_FOCUS_TASKS,
  MOCK_OVERVIEW_METRICS,
  MOCK_UPCOMING_SCHEDULE,
  MOCK_WEEKLY_ACTIVITY,
  type MockFocusTask,
} from "@/features/dashboard/mockDashboardData";

interface HomeDashboardProps {
  onOpenQuickCapture: (prefill?: string) => void;
}

function getGreeting(): string {
  const hour = new Date().getHours();
  if (hour < 12) return "Good morning";
  if (hour < 18) return "Good afternoon";
  return "Good evening";
}

function formatTodayDate(): string {
  return new Intl.DateTimeFormat(undefined, {
    weekday: "long",
    month: "long",
    day: "numeric",
    year: "numeric",
  }).format(new Date());
}

const PRIORITY_DOT: Record<MockFocusTask["priority"], string> = {
  urgent: "bg-[var(--status-error)]",
  high: "bg-[var(--status-warning)]",
  medium: "bg-[var(--accent)]",
  low: "bg-[var(--text-muted)]",
};

const METRIC_ICONS = {
  today: ListTodo,
  completed: CheckCircle2,
  upcoming: CalendarClock,
  overdue: AlertTriangle,
};

export function HomeDashboard({ onOpenQuickCapture }: HomeDashboardProps) {
  const [tasks, setTasks] = useState<MockFocusTask[]>(MOCK_FOCUS_TASKS);
  const [inlineInput, setInlineInput] = useState("");
  const { notify } = useToast();

  const togglePreviewTask = (id: string) => {
    setTasks((prev) =>
      prev.map((t) => (t.id === id ? { ...t, completed: !t.completed } : t))
    );
  };

  const handleInlineSubmit = (ev: React.FormEvent) => {
    ev.preventDefault();
    const trimmed = inlineInput.trim();
    if (!trimmed) {
      onOpenQuickCapture();
      return;
    }
    notify({
      title: "Preview capture recorded",
      description: `"${trimmed}" — Real Smart Inbox persistence arrives in Phase 3.`,
      tone: "info",
    });
    setInlineInput("");
  };

  const maxWeekly = Math.max(...MOCK_WEEKLY_ACTIVITY.map((d) => d.planned), 1);
  const totalCompleted = MOCK_WEEKLY_ACTIVITY.reduce((acc, d) => acc + d.completed, 0);

  return (
    <div className="space-y-6">
      {/* Welcome Header */}
      <section className="flex flex-wrap items-end justify-between gap-4">
        <div className="space-y-1 min-w-0">
          <div className="flex items-center gap-2.5 flex-wrap">
            <h1 className="text-[24px] font-semibold tracking-[-0.025em] text-[var(--text-primary)] leading-tight">
              {getGreeting()}
            </h1>
            <Badge tone="neutral">Preview Data</Badge>
          </div>
          <p className="text-[13px] text-[var(--text-secondary)]">
            {formatTodayDate()} · Your life, organized. Your data, yours. Forever free.
          </p>
        </div>

        <Button
          variant="outline"
          size="sm"
          leadingIcon={<Plus size={14} />}
          onClick={() => onOpenQuickCapture()}
        >
          Quick Capture
          <kbd className="ml-1 text-[10px] font-mono text-[var(--text-muted)]">⌘J</kbd>
        </Button>
      </section>

      {/* Overview Metric Cards */}
      <section aria-label="Daily overview" className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        {MOCK_OVERVIEW_METRICS.map((metric) => {
          const Icon = METRIC_ICONS[metric.id as keyof typeof METRIC_ICONS];
          const iconColor =
            metric.tone === "success"
              ? "text-[var(--status-success)]"
              : metric.tone === "warning"
                ? "text-[var(--status-warning)]"
                : metric.tone === "info"
                  ? "text-[var(--status-info)]"
                  : "text-[var(--accent)]";

          return (
            <Card key={metric.id} interactive padding="sm" className="space-y-2">
              <div className="flex items-center justify-between gap-2">
                <span className="text-xs font-medium text-[var(--text-secondary)] truncate">
                  {metric.label}
                </span>
                <Icon size={15} className={cn("shrink-0", iconColor)} />
              </div>
              <div className="flex items-baseline justify-between gap-2">
                <span className="text-[22px] font-semibold tracking-[-0.02em] text-[var(--text-primary)] tabular-nums">
                  {metric.value}
                </span>
                <span className="text-[11px] text-[var(--text-muted)] truncate">
                  {metric.meta}
                </span>
              </div>
            </Card>
          );
        })}
      </section>

      {/* Inline Quick Capture Bar */}
      <section aria-label="Inline quick capture">
        <form
          onSubmit={handleInlineSubmit}
          className="flex items-center gap-2 p-2 pl-3.5 bg-[var(--bg-elevated)] border border-[var(--border-default)] rounded-[var(--radius-lg)] shadow-[var(--shadow-xs)] focus-within:border-[var(--accent)] transition-colors"
        >
          <Plus size={15} className="text-[var(--text-muted)] shrink-0" />
          <input
            type="text"
            value={inlineInput}
            onChange={(e) => setInlineInput(e.target.value)}
            placeholder="Capture a thought, task, or reminder..."
            aria-label="Quick capture input"
            className="flex-1 min-w-0 bg-transparent text-[13px] text-[var(--text-primary)] placeholder:text-[var(--text-muted)] focus:outline-none"
          />
          <Button
            type="button"
            variant="ghost"
            size="xs"
            onClick={() => onOpenQuickCapture(inlineInput)}
          >
            Details
          </Button>
          <Button type="submit" variant="primary" size="xs" trailingIcon={<ArrowRight size={12} />}>
            Capture
          </Button>
        </form>
      </section>

      {/* Main Two-Column Content Grid */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        {/* Left Column: Today's Focus + Productivity Overview */}
        <div className="lg:col-span-7 space-y-5 min-w-0">
          <section aria-label="Today's focus">
            <SectionHeader
              title="Today's Focus"
              meta={`${tasks.filter((t) => !t.completed).length} remaining`}
            />
            <Card padding="none" className="divide-y divide-[var(--border-subtle)] overflow-hidden">
              {tasks.map((task) => (
                <div
                  key={task.id}
                  className="flex items-center gap-3 px-4 py-2.5 hover:bg-[var(--bg-hover)] transition-colors duration-[var(--duration-fast)]"
                >
                  <Checkbox
                    checked={task.completed}
                    onChange={() => togglePreviewTask(task.id)}
                    id={`preview-task-${task.id}`}
                  />
                  <div className="flex-1 min-w-0">
                    <p
                      className={cn(
                        "text-[13px] truncate transition-colors",
                        task.completed
                          ? "line-through text-[var(--text-muted)]"
                          : "text-[var(--text-primary)] font-medium"
                      )}
                    >
                      {task.title}
                    </p>
                    <p className="text-[11px] text-[var(--text-muted)]">{task.project}</p>
                  </div>
                  <div className="flex items-center gap-2.5 shrink-0">
                    <span
                      title={`Priority: ${task.priority}`}
                      className={cn("h-2 w-2 rounded-full", PRIORITY_DOT[task.priority])}
                    />
                    <span className="inline-flex items-center gap-1 text-[11px] font-mono text-[var(--text-muted)]">
                      <Clock size={11} />
                      {task.dueTime}
                    </span>
                  </div>
                </div>
              ))}
            </Card>
          </section>

          {/* Compact Weekly Activity Visualization */}
          <section aria-label="Productivity overview">
            <SectionHeader
              title="Productivity Overview"
              meta={`${totalCompleted} completed this week (preview)`}
            />
            <Card padding="md">
              <div className="grid grid-cols-7 gap-2.5 items-end h-[112px] pt-2">
                {MOCK_WEEKLY_ACTIVITY.map((item) => {
                  const plannedPct = Math.round((item.planned / maxWeekly) * 100);
                  const completedPct = Math.round((item.completed / maxWeekly) * 100);
                  return (
                    <div
                      key={item.day}
                      className="flex flex-col items-center gap-1.5 h-full justify-end"
                      title={`${item.day}: ${item.completed}/${item.planned} completed`}
                    >
                      <div className="relative w-full max-w-[30px] h-[78px] rounded-[var(--radius-sm)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] overflow-hidden flex items-end">
                        <div
                          style={{ height: `${plannedPct}%` }}
                          className="absolute inset-x-0 bottom-0 bg-[var(--accent-soft)]"
                        />
                        <div
                          style={{ height: `${completedPct}%` }}
                          className="relative w-full bg-[var(--accent)] rounded-t-[3px] transition-all duration-[var(--duration-normal)]"
                        />
                      </div>
                      <span className="text-[11px] font-medium text-[var(--text-muted)]">
                        {item.day}
                      </span>
                    </div>
                  );
                })}
              </div>
            </Card>
          </section>
        </div>

        {/* Right Column: Upcoming Schedule */}
        <div className="lg:col-span-5 min-w-0">
          <section aria-label="Upcoming schedule">
            <SectionHeader title="Upcoming Schedule" meta="Next 7 days" />
            <Card padding="none" className="divide-y divide-[var(--border-subtle)] overflow-hidden">
              {MOCK_UPCOMING_SCHEDULE.map((item) => {
                const statusTone =
                  item.status === "Action Needed"
                    ? "warning"
                    : item.status === "Confirmed"
                      ? "success"
                      : "neutral";

                return (
                  <div
                    key={item.id}
                    className="px-4 py-3 space-y-1.5 hover:bg-[var(--bg-hover)] transition-colors duration-[var(--duration-fast)]"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <p className="text-[13px] font-medium text-[var(--text-primary)] leading-snug">
                        {item.title}
                      </p>
                      <Badge tone={statusTone}>{item.status}</Badge>
                    </div>
                    <div className="flex items-center justify-between text-xs text-[var(--text-muted)]">
                      <span>
                        {item.dateLabel} · {item.timeLabel}
                      </span>
                      <span className="text-[11px] font-medium text-[var(--text-secondary)]">
                        {item.category}
                      </span>
                    </div>
                  </div>
                );
              })}
            </Card>
          </section>
        </div>
      </div>
    </div>
  );
}
