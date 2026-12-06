import { useCallback, useEffect, useState } from "react";
import { BarChart3, CheckCircle2, Clock, RefreshCw, TrendingUp } from "lucide-react";
import { Button } from "@/components/ui/Button";
import { Badge, Card, PageHeader, SectionHeader } from "@/components/ui/Surface";
import { EmptyState, ErrorState, LoadingState } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import { useSettings } from "@/features/settings/SettingsProvider";
import type {
  AnalyticsOverviewResponse,
  AnalyticsTrendPoint,
  DailyAnalyticsResponse,
  MonthlyAnalyticsResponse,
  ProductivityInsightsResponse,
  WeeklyAnalyticsResponse,
} from "@/lib/api/client";

type PeriodTab = "daily" | "weekly" | "monthly";

function TrendBarChart({ points, caption }: { points: AnalyticsTrendPoint[]; caption: string }) {
  const maxVal = Math.max(
    1,
    ...points.map((p) => Math.max(p.tasksCompleted, p.tasksCreated, p.overdueTasks))
  );
  return (
    <div className="space-y-3">
      <div className="flex items-center justify-between text-xs text-[var(--text-muted)]">
        <span>{caption}</span>
        <div className="flex items-center gap-3">
          <span className="inline-flex items-center gap-1">
            <span className="h-2 w-2 rounded-full bg-[var(--accent)]" /> Completed
          </span>
          <span className="inline-flex items-center gap-1">
            <span className="h-2 w-2 rounded-full bg-[var(--border-strong)]" /> Created
          </span>
        </div>
      </div>
      <div className="grid gap-2 items-end h-36 pt-2" style={{ gridTemplateColumns: `repeat(${points.length}, minmax(0, 1fr))` }}>
        {points.map((pt) => {
          const compPct = Math.round((pt.tasksCompleted / maxVal) * 100);
          const creaPct = Math.round((pt.tasksCreated / maxVal) * 100);
          return (
            <div key={pt.date} className="flex flex-col items-center gap-1.5 h-full justify-end">
              <div className="flex items-end gap-1 h-24 w-full justify-center">
                <div
                  title={`Completed: ${pt.tasksCompleted}`}
                  className="w-3 rounded-t bg-[var(--accent)] transition-all"
                  style={{ height: `${Math.max(compPct, pt.tasksCompleted > 0 ? 10 : 4)}%` }}
                />
                <div
                  title={`Created: ${pt.tasksCreated}`}
                  className="w-3 rounded-t bg-[var(--border-strong)] transition-all"
                  style={{ height: `${Math.max(creaPct, pt.tasksCreated > 0 ? 10 : 4)}%` }}
                />
              </div>
              <span className="text-[11px] font-medium text-[var(--text-secondary)]">{pt.label}</span>
              <span className="text-[10px] text-[var(--text-muted)]">{pt.tasksCompleted}</span>
            </div>
          );
        })}
      </div>
    </div>
  );
}

export function AnalyticsView() {
  const { apiClient } = useBackendRuntime();
  const { settings } = useSettings();
  const timezone = settings.regional.timezone || "UTC";

  const [tab, setTab] = useState<PeriodTab>("weekly");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [overview, setOverview] = useState<AnalyticsOverviewResponse | null>(null);
  const [daily, setDaily] = useState<DailyAnalyticsResponse | null>(null);
  const [weekly, setWeekly] = useState<WeeklyAnalyticsResponse | null>(null);
  const [monthly, setMonthly] = useState<MonthlyAnalyticsResponse | null>(null);
  const [insights, setInsights] = useState<ProductivityInsightsResponse | null>(null);

  const loadAll = useCallback(async () => {
    if (!apiClient?.getAnalyticsOverview) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [ov, dy, wk, mo, ins] = await Promise.all([
        apiClient.getAnalyticsOverview(timezone),
        apiClient.getDailyAnalytics!({ timezone }),
        apiClient.getWeeklyAnalytics!({ timezone }),
        apiClient.getMonthlyAnalytics!({ timezone }),
        apiClient.getAnalyticsInsights!(timezone),
      ]);
      setOverview(ov);
      setDaily(dy);
      setWeekly(wk);
      setMonthly(mo);
      setInsights(ins);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load productivity analytics.");
    } finally {
      setLoading(false);
    }
  }, [apiClient, timezone]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  return (
    <div className="space-y-6">
      <PageHeader
        title="Productivity Analytics"
        description={`Deterministic local metrics calculated from your persisted SQLite history (${timezone}).`}
        actions={
          <Button variant="secondary" size="sm" onClick={() => void loadAll()} disabled={loading}>
            <RefreshCw size={14} className={loading ? "animate-spin" : ""} />
            Refresh
          </Button>
        }
      />

      {loading ? (
        <LoadingState label="Computing deterministic local analytics..." />
      ) : error ? (
        <ErrorState title="Analytics unavailable" message={error} onRetry={() => void loadAll()} />
      ) : !overview?.hasData ? (
        <EmptyState
          icon={<BarChart3 size={20} />}
          title="No productivity history yet"
          description="Create and complete tasks or commitments to see deterministic daily, weekly, and monthly trends. No metrics are invented without real data."
        />
      ) : (
        <>
          {/* Overview KPI Row */}
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
            <Card padding="md">
              <p className="text-[11px] font-medium uppercase tracking-wider text-[var(--text-muted)]">
                Completion Rate
              </p>
              <p className="mt-1.5 text-2xl font-semibold text-[var(--text-primary)]">
                {overview.completionPercentage}%
              </p>
              <p className="mt-0.5 text-xs text-[var(--text-muted)]">
                {overview.completedTasks} of {overview.totalTasks} tasks completed
              </p>
            </Card>
            <Card padding="md">
              <p className="text-[11px] font-medium uppercase tracking-wider text-[var(--text-muted)]">
                Pending Tasks
              </p>
              <p className="mt-1.5 text-2xl font-semibold text-[var(--text-primary)]">
                {overview.pendingTasks}
              </p>
              <p className="mt-0.5 text-xs text-[var(--text-muted)]">
                {overview.overdueTasks} overdue
              </p>
            </Card>
            <Card padding="md">
              <p className="text-[11px] font-medium uppercase tracking-wider text-[var(--text-muted)]">
                Active Commitments
              </p>
              <p className="mt-1.5 text-2xl font-semibold text-[var(--text-primary)]">
                {overview.activeCommitments}
              </p>
              <p className="mt-0.5 text-xs text-[var(--text-muted)]">Tracked deadlines</p>
            </Card>
            <Card padding="md">
              <p className="text-[11px] font-medium uppercase tracking-wider text-[var(--text-muted)]">
                Upcoming Obligations
              </p>
              <p className="mt-1.5 text-2xl font-semibold text-[var(--text-primary)]">
                {overview.upcomingObligations}
              </p>
              <p className="mt-0.5 text-xs text-[var(--text-muted)]">Next 30 days</p>
            </Card>
          </div>

          {/* Period Filter Tabs */}
          <div className="flex items-center gap-1.5" role="tablist" aria-label="Analytics period">
            {(["daily", "weekly", "monthly"] as PeriodTab[]).map((p) => (
              <button
                key={p}
                type="button"
                role="tab"
                aria-selected={tab === p}
                onClick={() => setTab(p)}
                className={`px-3 py-1.5 text-xs font-medium rounded-[var(--radius-md)] border transition-colors ${
                  tab === p
                    ? "bg-[var(--accent-soft)] text-[var(--accent)] border-[var(--accent-border)]"
                    : "bg-[var(--bg-secondary)] text-[var(--text-secondary)] border-[var(--border-subtle)] hover:text-[var(--text-primary)]"
                }`}
              >
                {p === "daily" ? "Daily" : p === "weekly" ? "Weekly" : "Monthly"}
              </button>
            ))}
          </div>

          {tab === "daily" && daily && (
            <Card padding="md" className="space-y-4">
              <SectionHeader title={`Daily Breakdown (${daily.date})`} meta={`Completion rate: ${daily.completionRate}%`} />
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 text-xs">
                <div className="p-3 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
                  <p className="text-[var(--text-muted)]">Completed Today</p>
                  <p className="mt-1 text-lg font-semibold text-[var(--text-primary)]">{daily.tasksCompletedToday}</p>
                </div>
                <div className="p-3 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
                  <p className="text-[var(--text-muted)]">Created Today</p>
                  <p className="mt-1 text-lg font-semibold text-[var(--text-primary)]">{daily.tasksCreatedToday}</p>
                </div>
                <div className="p-3 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
                  <p className="text-[var(--text-muted)]">Overdue Today</p>
                  <p className="mt-1 text-lg font-semibold text-[var(--text-primary)]">{daily.tasksOverdueToday}</p>
                </div>
                <div className="p-3 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)]">
                  <p className="text-[var(--text-muted)]">Commitments Due</p>
                  <p className="mt-1 text-lg font-semibold text-[var(--text-primary)]">{daily.commitmentsDueToday}</p>
                </div>
              </div>
            </Card>
          )}

          {tab === "weekly" && weekly && (
            <Card padding="md" className="space-y-4">
              <SectionHeader
                title={`Weekly Trend (${weekly.fromDate} – ${weekly.toDate})`}
                meta={`${weekly.totalCompleted} completed · ${weekly.totalCreated} created · ${weekly.totalCommitmentsCompleted} commitments done`}
              />
              <TrendBarChart points={weekly.days} caption="Tasks completed vs. created per day" />
            </Card>
          )}

          {tab === "monthly" && monthly && (
            <Card padding="md" className="space-y-4">
              <div className="flex items-start justify-between gap-3">
                <SectionHeader
                  title={`Monthly Overview (${monthly.month})`}
                  meta={`${monthly.tasksCompleted} completed · ${monthly.completionPercentage}% completion`}
                />
                <Badge tone={monthly.changeVsPreviousMonthPercent >= 0 ? "success" : "warning"}>
                  <TrendingUp size={11} className="mr-1" />
                  {monthly.changeVsPreviousMonthPercent >= 0 ? "+" : ""}
                  {monthly.changeVsPreviousMonthPercent}% vs last month ({monthly.previousMonthCompleted})
                </Badge>
              </div>
              <TrendBarChart points={monthly.weeklyTrend} caption="Weekly buckets across the month" />
            </Card>
          )}

          {/* Deterministic Productivity Insights */}
          {insights && (
            <Card padding="md" className="space-y-3">
              <SectionHeader title="Deterministic Productivity Insights" meta="100% SQLite-derived (no AI)" />
              {!insights.sufficientData ? (
                <p className="text-xs text-[var(--text-muted)]">{insights.emptyStateMessage}</p>
              ) : (
                <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs">
                  <div className="p-3 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] space-y-1">
                    <p className="text-[var(--text-muted)] inline-flex items-center gap-1">
                      <CheckCircle2 size={12} /> Most Productive Day
                    </p>
                    <p className="text-sm font-semibold text-[var(--text-primary)]">
                      {insights.mostProductiveDay ?? "Insufficient data"}
                    </p>
                    <p className="text-[11px] text-[var(--text-muted)]">{insights.trendSummary}</p>
                  </div>
                  <div className="p-3 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] space-y-1">
                    <p className="text-[var(--text-muted)] inline-flex items-center gap-1">
                      <Clock size={12} /> Avg. Completion Time
                    </p>
                    <p className="text-sm font-semibold text-[var(--text-primary)]">
                      {insights.averageCompletionHours != null
                        ? `${insights.averageCompletionHours} hrs`
                        : "Not enough completions"}
                    </p>
                    <p className="text-[11px] text-[var(--text-muted)]">From creation to completion</p>
                  </div>
                  <div className="p-3 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] space-y-1.5">
                    <p className="text-[var(--text-muted)]">Active Workload & Overdue Categories</p>
                    <div className="flex flex-wrap gap-1.5">
                      {insights.workloadDistribution.map((w) => (
                        <Badge key={w.priority} tone="neutral">
                          {w.priority}: {w.count}
                        </Badge>
                      ))}
                    </div>
                    {insights.frequentlyOverdueCategories.length > 0 && (
                      <p className="text-[11px] text-[var(--text-muted)]">
                        Top overdue: {insights.frequentlyOverdueCategories.map((c) => `${c.categoryName} (${c.count})`).join(", ")}
                      </p>
                    )}
                  </div>
                </div>
              )}
            </Card>
          )}
        </>
      )}
    </div>
  );
}
