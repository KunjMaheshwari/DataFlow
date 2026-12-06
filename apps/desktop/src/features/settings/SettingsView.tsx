import { useCallback, useEffect, useState } from "react";
import {
  Bell,
  Clock,
  Database,
  Globe,
  Info,
  Palette,
  RefreshCw,
  RotateCcw,
  ShieldCheck,
  Sliders,
  Sparkles,
  User,
} from "lucide-react";
import { cn } from "@/lib/utils";
import { Button } from "@/components/ui/Button";
import { Input } from "@/components/ui/Input";
import { RadioGroup, Select, Switch } from "@/components/ui/Controls";
import { ConfirmDialog } from "@/components/ui/Overlay";
import { Badge, Card, PageHeader, SectionHeader, Table } from "@/components/ui/Surface";
import { ErrorState, LoadingState, useToast } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import { useSettings } from "@/features/settings/SettingsProvider";
import { useReminders } from "@/features/reminders/ReminderProvider";
import { ProfileSection } from "@/features/settings/ProfileSection";
import { BackupRecoverySection } from "@/features/settings/BackupRecoverySection";
import { UpdateApplicationSection } from "@/features/settings/UpdateApplicationSection";
import type {
  AccentColor,
  AiConnectionTestResponse,
  AiSettings,
  ApplicationSettings,
  DensityMode,
  SettingsCategory,
} from "@/lib/api/client";
import { DEFAULT_APPLICATION_SETTINGS } from "@/lib/api/client";

type SettingsSectionId =
  | "profile"
  | "appearance"
  | "general"
  | "regional"
  | "notifications"
  | "productivity"
  | "ai"
  | "data"
  | "about";

const SECTIONS: Array<{ id: SettingsSectionId; label: string; icon: typeof User }> = [
  { id: "profile", label: "Profile", icon: User },
  { id: "appearance", label: "Appearance", icon: Palette },
  { id: "general", label: "General", icon: Sliders },
  { id: "regional", label: "Regional", icon: Globe },
  { id: "notifications", label: "Notifications", icon: Bell },
  { id: "productivity", label: "Productivity", icon: Clock },
  { id: "ai", label: "Local AI", icon: Sparkles },
  { id: "data", label: "Data & Storage", icon: Database },
  { id: "about", label: "About", icon: Info },
];

const ACCENT_OPTIONS: Array<{ value: AccentColor; label: string }> = [
  { value: "cobalt", label: "Cobalt" },
  { value: "emerald", label: "Emerald" },
  { value: "violet", label: "Violet" },
  { value: "amber", label: "Amber" },
  { value: "rose", label: "Rose" },
  { value: "slate", label: "Slate" },
];

const WEEKDAYS = [
  { id: "mon", label: "Mon" },
  { id: "tue", label: "Tue" },
  { id: "wed", label: "Wed" },
  { id: "thu", label: "Thu" },
  { id: "fri", label: "Fri" },
  { id: "sat", label: "Sat" },
  { id: "sun", label: "Sun" },
];

const TIMEZONES = [
  "UTC",
  "America/New_York",
  "America/Chicago",
  "America/Denver",
  "America/Los_Angeles",
  "Europe/London",
  "Europe/Berlin",
  "Asia/Kolkata",
  "Asia/Singapore",
  "Asia/Tokyo",
  "Australia/Sydney",
];

function formatBytes(bytes?: number): string {
  if (bytes == null) return "—";
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

export function SettingsView() {
  const runtime = useBackendRuntime();
  const { settings, hydrated, loading, saving, error, refresh, updateCategory, resetSettings } =
    useSettings();
  const { nativeStatus, sendTestNotification } = useReminders();
  const { notify } = useToast();

  const [section, setSection] = useState<SettingsSectionId>("profile");
  const [draft, setDraft] = useState<ApplicationSettings>(settings);
  const [profileDirty, setProfileDirty] = useState(false);
  const [pendingSection, setPendingSection] = useState<SettingsSectionId | null>(null);
  const [confirmRestartOpen, setConfirmRestartOpen] = useState(false);
  const [resetTarget, setResetTarget] = useState<"all" | SettingsCategory | null>(null);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [aiTesting, setAiTesting] = useState(false);
  const [aiTestResult, setAiTestResult] = useState<AiConnectionTestResponse | null>(null);

  useEffect(() => {
    const mainEl = document.getElementById("app-main-scroll");
    if (mainEl) {
      mainEl.scrollTop = 0;
    }
  }, [section]);

  const draftAi: AiSettings = draft.ai ?? DEFAULT_APPLICATION_SETTINGS.ai!;
  const savedAi: AiSettings = settings.ai ?? DEFAULT_APPLICATION_SETTINGS.ai!;

  useEffect(() => {
    setDraft(settings);
    setSaveError(null);
  }, [settings]);

  useEffect(() => {
    if (section === "data") {
      void runtime.refreshDiagnostics();
    }
  }, [section, runtime.refreshDiagnostics]);

  const activeCategory: SettingsCategory | null =
    section === "appearance" ||
    section === "general" ||
    section === "regional" ||
    section === "notifications" ||
    section === "productivity" ||
    section === "ai"
      ? section
      : null;

  const isCategoryDirty =
    activeCategory != null &&
    (activeCategory === "ai"
      ? JSON.stringify(draftAi) !== JSON.stringify(savedAi)
      : JSON.stringify(draft[activeCategory]) !== JSON.stringify(settings[activeCategory]));

  const hasUnsavedChanges = section === "profile" ? profileDirty : isCategoryDirty;

  const handleSelectSection = (next: SettingsSectionId) => {
    if (next === section) return;
    if (hasUnsavedChanges) {
      setPendingSection(next);
      return;
    }
    setSaveError(null);
    setSection(next);
  };

  const handleSaveCategory = async (category: SettingsCategory) => {
    setSaveError(null);
    try {
      const payload = category === "ai" ? draftAi : draft[category];
      await updateCategory(category, payload as never);
      notify({
        title: "Settings saved",
        description: `Your ${category} preferences are persisted locally in SQLite.`,
        tone: "success",
      });
    } catch (err) {
      const msg = err instanceof Error ? err.message : "Failed to save settings.";
      setSaveError(msg);
      notify({ title: "Validation error", description: msg, tone: "error" });
    }
  };

  const handleTestAiConnection = async () => {
    if (!runtime.apiClient?.testAiConnection) return;
    setAiTesting(true);
    try {
      const res = await runtime.apiClient.testAiConnection({
        ollamaEndpoint: draftAi.ollamaEndpoint,
        model: draftAi.model,
      });
      setAiTestResult(res);
      notify({
        title: res.reachable ? "Local Ollama reachable" : "Ollama unreachable",
        description: res.message,
        tone: res.reachable ? "success" : "warning",
      });
    } catch (err) {
      const msg = err instanceof Error ? err.message : "Connection test failed.";
      notify({ title: "Connection test failed", description: msg, tone: "error" });
    } finally {
      setAiTesting(false);
    }
  };

  const handleCancelCategory = () => {
    setDraft(settings);
    setSaveError(null);
  };

  const handleConfirmReset = async () => {
    if (!resetTarget) return;
    const cat = resetTarget === "all" ? undefined : resetTarget;
    try {
      await resetSettings(cat);
      notify({
        title: cat ? `Reset ${cat} settings` : "All settings reset",
        description: "Defaults restored. Your local profile was preserved.",
        tone: "info",
      });
    } catch (err) {
      notify({
        title: "Reset failed",
        description: err instanceof Error ? err.message : "Could not reset settings.",
        tone: "error",
      });
    }
  };

  const handleDirtyProfile = useCallback((d: boolean) => setProfileDirty(d), []);

  const diagnosticRows = [
    {
      id: "engine",
      component: "Local Backend Engine",
      status: runtime.health?.status === "UP" ? "Online" : "Unavailable",
      detail: `v${runtime.health?.version ?? "0.1.0"} · Loopback-only`,
    },
    {
      id: "sqlite",
      component: "SQLite Database",
      status: "Ready",
      detail: `Schema v${runtime.health?.dbSchemaVersion ?? "2"} · ${formatBytes(
        runtime.diagnostics?.dbSizeBytes
      )}`,
    },
    {
      id: "vault",
      component: "Local File Vault",
      status: "Local",
      detail: formatBytes(runtime.diagnostics?.vaultSizeBytes),
    },
    {
      id: "backups",
      component: "Local Backups",
      status: "Local",
      detail: formatBytes(runtime.diagnostics?.backupSizeBytes),
    },
    {
      id: "tesseract",
      component: "Tesseract OCR (Optional)",
      status: runtime.diagnostics?.tesseractAvailable ? "Installed" : "Not Installed",
      detail: runtime.diagnostics?.tesseractVersion ?? "Optional CLI (Phase 10)",
    },
    {
      id: "ollama",
      component: "Local AI / Ollama (Optional)",
      status: runtime.diagnostics?.ollamaEnabled ? "Enabled" : "Disabled",
      detail: "100% opt-in local runtime (Phase 13)",
    },
  ];

  const renderCategoryFooter = (category: SettingsCategory) => (
    <div className="pt-4 mt-4 border-t border-[var(--border-subtle)] flex flex-wrap items-center justify-between gap-2">
      <Button
        variant="ghost"
        size="sm"
        leadingIcon={<RotateCcw size={13} />}
        onClick={() => setResetTarget(category)}
      >
        Reset {category}
      </Button>
      <div className="flex items-center gap-2">
        <Button
          variant="ghost"
          size="sm"
          disabled={!isCategoryDirty || saving}
          onClick={handleCancelCategory}
        >
          Cancel
        </Button>
        <Button
          variant="primary"
          size="sm"
          disabled={!isCategoryDirty || saving}
          onClick={() => void handleSaveCategory(category)}
        >
          {saving ? "Saving..." : "Save Changes"}
        </Button>
      </div>
    </div>
  );

  return (
    <div className="space-y-6">
      <PageHeader
        title="Settings"
        description="Configure your local profile, appearance, regional formats, and workspace defaults."
        badge={<Badge tone="success">SQLite Persistent</Badge>}
        actions={
          <Button
            variant="outline"
            size="sm"
            leadingIcon={<RotateCcw size={13} />}
            onClick={() => setResetTarget("all")}
          >
            Reset All Settings
          </Button>
        }
      />

      {loading && !hydrated ? (
        <LoadingState label="Loading local settings..." />
      ) : error && !hydrated ? (
        <ErrorState title="Could not load settings" message={error} onRetry={() => void refresh()} />
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-12 gap-6 items-start pb-6">
          {/* Settings Internal Sidebar Navigation (sticky so it stays accessible while scrolling long sections) */}
          <nav
            aria-label="Settings sections"
            className="md:col-span-3 md:sticky md:top-0 md:self-start md:max-h-[calc(100vh-var(--header-height)-3rem)] md:overflow-y-auto flex md:flex-col gap-1 overflow-x-auto pb-1 md:pb-2"
          >
            {SECTIONS.map((item) => {
              const Icon = item.icon;
              const active = section === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => handleSelectSection(item.id)}
                  aria-current={active ? "page" : undefined}
                  className={cn(
                    "flex items-center gap-2.5 px-3 py-2 rounded-[var(--radius-md)] text-[13px] font-medium whitespace-nowrap text-left",
                    "transition-colors duration-[var(--duration-fast)]",
                    active
                      ? "bg-[var(--bg-active)] text-[var(--text-primary)]"
                      : "text-[var(--text-secondary)] hover:bg-[var(--bg-hover)] hover:text-[var(--text-primary)]"
                  )}
                >
                  <Icon
                    size={15}
                    className={active ? "text-[var(--accent)]" : "text-[var(--text-muted)]"}
                  />
                  <span>{item.label}</span>
                </button>
              );
            })}
          </nav>

          {/* Active Settings Content Pane */}
          <div className="md:col-span-9 min-w-0 space-y-4">
            {saveError && (
              <div
                role="alert"
                className="px-3.5 py-2.5 rounded-[var(--radius-md)] border border-[var(--status-error)]/30 bg-[var(--status-error-soft)] text-xs text-[var(--status-error)]"
              >
                {saveError}
              </div>
            )}

            {section === "profile" && <ProfileSection onDirtyChange={handleDirtyProfile} />}

            {section === "appearance" && (
              <Card padding="md" className="max-w-2xl space-y-5">
                <SectionHeader title="Appearance" meta="Persisted in SQLite across restarts" />

                <div className="space-y-1.5">
                  <span className="block text-xs font-medium text-[var(--text-secondary)]">
                    Theme
                  </span>
                  <RadioGroup
                    name="Theme preference"
                    value={draft.appearance.theme}
                    onChange={(val) =>
                      setDraft((d) => ({
                        ...d,
                        appearance: {
                          ...d.appearance,
                          theme: val as ApplicationSettings["appearance"]["theme"],
                        },
                      }))
                    }
                    options={[
                      { value: "system", label: "System Default", description: "Follows your OS theme." },
                      { value: "light", label: "Light", description: "Warm alabaster desktop surfaces." },
                      { value: "dark", label: "Dark", description: "Deep carbon-zinc low-light surfaces." },
                    ]}
                  />
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div className="space-y-1.5">
                    <label
                      htmlFor="appearance-accent"
                      className="block text-xs font-medium text-[var(--text-secondary)]"
                    >
                      Accent Color
                    </label>
                    <Select
                      id="appearance-accent"
                      value={draft.appearance.accentColor}
                      onChange={(e) =>
                        setDraft((d) => ({
                          ...d,
                          appearance: { ...d.appearance, accentColor: e.target.value as AccentColor },
                        }))
                      }
                      options={ACCENT_OPTIONS}
                    />
                  </div>

                  <div className="space-y-1.5">
                    <label
                      htmlFor="appearance-density"
                      className="block text-xs font-medium text-[var(--text-secondary)]"
                    >
                      Interface Density
                    </label>
                    <Select
                      id="appearance-density"
                      value={draft.appearance.density}
                      onChange={(e) =>
                        setDraft((d) => ({
                          ...d,
                          appearance: { ...d.appearance, density: e.target.value as DensityMode },
                        }))
                      }
                      options={[
                        { value: "comfortable", label: "Comfortable" },
                        { value: "compact", label: "Compact" },
                      ]}
                    />
                  </div>
                </div>

                <div className="flex items-center justify-between gap-4 pt-2 border-t border-[var(--border-subtle)]">
                  <div>
                    <p className="text-[13px] font-medium text-[var(--text-primary)]">
                      Start with Collapsed Sidebar
                    </p>
                    <p className="text-xs text-[var(--text-muted)]">
                      Keeps navigation compact on launch.
                    </p>
                  </div>
                  <Switch
                    id="appearance-sidebar"
                    checked={draft.appearance.sidebarCollapsed}
                    onChange={(checked) =>
                      setDraft((d) => ({
                        ...d,
                        appearance: { ...d.appearance, sidebarCollapsed: checked },
                      }))
                    }
                  />
                </div>

                {renderCategoryFooter("appearance")}
              </Card>
            )}

            {section === "general" && (
              <Card padding="md" className="max-w-2xl space-y-4">
                <SectionHeader title="General Preferences" />

                <div className="space-y-1.5">
                  <label
                    htmlFor="general-landing"
                    className="block text-xs font-medium text-[var(--text-secondary)]"
                  >
                    Default Landing Page
                  </label>
                  <Select
                    id="general-landing"
                    value={draft.general.defaultLandingPage}
                    onChange={(e) =>
                      setDraft((d) => ({
                        ...d,
                        general: {
                          ...d.general,
                          defaultLandingPage: e.target
                            .value as ApplicationSettings["general"]["defaultLandingPage"],
                        },
                      }))
                    }
                    options={[
                      { value: "home", label: "Home Dashboard" },
                      { value: "inbox", label: "Inbox" },
                      { value: "tasks", label: "Tasks" },
                      { value: "commitments", label: "Commitments" },
                      { value: "calendar", label: "Calendar" },
                      { value: "planner", label: "Planner" },
                    ]}
                  />
                </div>

                <div className="flex items-center justify-between gap-4 pt-3 border-t border-[var(--border-subtle)]">
                  <div>
                    <p className="text-[13px] font-medium text-[var(--text-primary)]">
                      Confirm Before Deleting Data
                    </p>
                    <p className="text-xs text-[var(--text-muted)]">
                      Require explicit confirmation before permanently deleting items.
                    </p>
                  </div>
                  <Switch
                    id="general-confirm-delete"
                    checked={draft.general.confirmBeforeDelete}
                    onChange={(checked) =>
                      setDraft((d) => ({
                        ...d,
                        general: { ...d.general, confirmBeforeDelete: checked },
                      }))
                    }
                  />
                </div>

                <div className="flex items-center justify-between gap-4 pt-3 border-t border-[var(--border-subtle)]">
                  <div>
                    <p className="text-[13px] font-medium text-[var(--text-primary)]">
                      Show Onboarding Hints
                    </p>
                    <p className="text-xs text-[var(--text-muted)]">
                      Display helpful local-first workflow tips for new sections.
                    </p>
                  </div>
                  <Switch
                    id="general-onboarding"
                    checked={draft.general.showOnboarding}
                    onChange={(checked) =>
                      setDraft((d) => ({
                        ...d,
                        general: { ...d.general, showOnboarding: checked },
                      }))
                    }
                  />
                </div>

                <p className="text-[11px] text-[var(--text-muted)] pt-2">
                  OS launch-at-startup and system tray minimize controls will be enabled once native tray integration lands in Phase 6.
                </p>

                {renderCategoryFooter("general")}
              </Card>
            )}

            {section === "regional" && (
              <Card padding="md" className="max-w-2xl space-y-4">
                <SectionHeader
                  title="Regional Preferences"
                  meta="Timestamps remain stored in UTC; converted locally for display"
                />

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div className="space-y-1.5">
                    <label
                      htmlFor="regional-timezone"
                      className="block text-xs font-medium text-[var(--text-secondary)]"
                    >
                      Timezone (IANA)
                    </label>
                    <Select
                      id="regional-timezone"
                      value={draft.regional.timezone}
                      onChange={(e) =>
                        setDraft((d) => ({
                          ...d,
                          regional: { ...d.regional, timezone: e.target.value },
                        }))
                      }
                      options={(TIMEZONES.includes(draft.regional.timezone)
                        ? TIMEZONES
                        : [draft.regional.timezone, ...TIMEZONES]
                      ).map((tz) => ({ value: tz, label: tz }))}
                    />
                  </div>

                  <div className="space-y-1.5">
                    <label
                      htmlFor="regional-date-format"
                      className="block text-xs font-medium text-[var(--text-secondary)]"
                    >
                      Date Format
                    </label>
                    <Select
                      id="regional-date-format"
                      value={draft.regional.dateFormat}
                      onChange={(e) =>
                        setDraft((d) => ({
                          ...d,
                          regional: {
                            ...d.regional,
                            dateFormat: e.target
                              .value as ApplicationSettings["regional"]["dateFormat"],
                          },
                        }))
                      }
                      options={[
                        { value: "MMM D, YYYY", label: "Dec 5, 2026 (MMM D, YYYY)" },
                        { value: "YYYY-MM-DD", label: "2026-12-05 (YYYY-MM-DD)" },
                        { value: "MM/DD/YYYY", label: "12/05/2026 (MM/DD/YYYY)" },
                        { value: "DD/MM/YYYY", label: "05/12/2026 (DD/MM/YYYY)" },
                      ]}
                    />
                  </div>

                  <div className="space-y-1.5">
                    <label
                      htmlFor="regional-time-format"
                      className="block text-xs font-medium text-[var(--text-secondary)]"
                    >
                      Time Format
                    </label>
                    <Select
                      id="regional-time-format"
                      value={draft.regional.timeFormat}
                      onChange={(e) =>
                        setDraft((d) => ({
                          ...d,
                          regional: {
                            ...d.regional,
                            timeFormat: e.target.value as "12h" | "24h",
                          },
                        }))
                      }
                      options={[
                        { value: "12h", label: "12-hour (2:30 PM)" },
                        { value: "24h", label: "24-hour (14:30)" },
                      ]}
                    />
                  </div>

                  <div className="space-y-1.5">
                    <label
                      htmlFor="regional-first-day"
                      className="block text-xs font-medium text-[var(--text-secondary)]"
                    >
                      First Day of Week
                    </label>
                    <Select
                      id="regional-first-day"
                      value={draft.regional.firstDayOfWeek}
                      onChange={(e) =>
                        setDraft((d) => ({
                          ...d,
                          regional: {
                            ...d.regional,
                            firstDayOfWeek: e.target
                              .value as ApplicationSettings["regional"]["firstDayOfWeek"],
                          },
                        }))
                      }
                      options={[
                        { value: "monday", label: "Monday" },
                        { value: "sunday", label: "Sunday" },
                        { value: "saturday", label: "Saturday" },
                      ]}
                    />
                  </div>
                </div>

                {renderCategoryFooter("regional")}
              </Card>
            )}

            {section === "notifications" && (
              <Card padding="md" className="max-w-2xl space-y-4">
                <SectionHeader
                  title="Notification Preferences"
                  meta={`Local OS notifications (${nativeStatus.platform}): ${nativeStatus.permission}`}
                />

                <div className="p-3 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] flex items-center justify-between gap-3">
                  <div>
                    <p className="text-xs font-medium text-[var(--text-primary)]">
                      Native Desktop Permission:{" "}
                      <span className="font-mono uppercase">{nativeStatus.permission}</span>
                    </p>
                    <p className="text-[11px] text-[var(--text-muted)]">
                      {nativeStatus.permission === "denied"
                        ? "OS permission is denied. Alerts still appear in the in-app Notification Center."
                        : "Local notifications run offline without any cloud push service."}
                    </p>
                  </div>
                  <Button
                    variant="secondary"
                    size="xs"
                    onClick={() => void sendTestNotification()}
                  >
                    Send Test
                  </Button>
                </div>

                {[
                  {
                    id: "notif-enabled",
                    key: "enabled" as const,
                    label: "Enable Desktop Notifications",
                    desc: "Master switch for local desktop alerts.",
                  },
                  {
                    id: "notif-sound",
                    key: "soundEnabled" as const,
                    label: "Notification Sound",
                    desc: "Play a subtle OS chime when reminders trigger.",
                  },
                  {
                    id: "notif-reminders",
                    key: "reminderNotifications" as const,
                    label: "Task Reminder Alerts",
                    desc: "Notify when task reminders become due.",
                  },
                  {
                    id: "notif-commitments",
                    key: "upcomingCommitmentNotifications" as const,
                    label: "Upcoming Commitment Alerts",
                    desc: "Notify ahead of scheduled commitments.",
                  },
                ].map((item) => (
                  <div
                    key={item.id}
                    className="flex items-center justify-between gap-4 py-1.5 border-b last:border-b-0 border-[var(--border-subtle)]"
                  >
                    <div>
                      <p className="text-[13px] font-medium text-[var(--text-primary)]">
                        {item.label}
                      </p>
                      <p className="text-xs text-[var(--text-muted)]">{item.desc}</p>
                    </div>
                    <Switch
                      id={item.id}
                      checked={draft.notifications[item.key]}
                      onChange={(checked) =>
                        setDraft((d) => ({
                          ...d,
                          notifications: { ...d.notifications, [item.key]: checked },
                        }))
                      }
                    />
                  </div>
                ))}

                <div className="space-y-1.5 max-w-xs">
                  <label
                    htmlFor="notif-lead-time"
                    className="block text-xs font-medium text-[var(--text-secondary)]"
                  >
                    Default Reminder Lead Time (minutes, 0–1440)
                  </label>
                  <Input
                    id="notif-lead-time"
                    type="number"
                    min={0}
                    max={1440}
                    value={draft.notifications.defaultReminderLeadMinutes}
                    onChange={(e) =>
                      setDraft((d) => ({
                        ...d,
                        notifications: {
                          ...d.notifications,
                          defaultReminderLeadMinutes: Number(e.target.value),
                        },
                      }))
                    }
                  />
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 pt-2 border-t border-[var(--border-subtle)]">
                  <div className="space-y-1.5">
                    <label
                      htmlFor="notif-missed-policy"
                      className="block text-xs font-medium text-[var(--text-secondary)]"
                    >
                      Missed Reminder Recovery Policy
                    </label>
                    <Select
                      id="notif-missed-policy"
                      value={draft.notifications.missedReminderPolicy ?? "deliver_within_grace"}
                      onChange={(e) =>
                        setDraft((d) => ({
                          ...d,
                          notifications: {
                            ...d.notifications,
                            missedReminderPolicy: e.target.value as
                              | "deliver_within_grace"
                              | "deliver_all"
                              | "mark_missed",
                          },
                        }))
                      }
                      options={[
                        { value: "deliver_within_grace", label: "Deliver within grace window" },
                        { value: "deliver_all", label: "Deliver all missed reminders" },
                        { value: "mark_missed", label: "Dismiss overdue missed reminders" },
                      ]}
                    />
                  </div>
                  <div className="space-y-1.5">
                    <label
                      htmlFor="notif-grace-minutes"
                      className="block text-xs font-medium text-[var(--text-secondary)]"
                    >
                      Grace Window (minutes, 5–1440)
                    </label>
                    <Input
                      id="notif-grace-minutes"
                      type="number"
                      min={5}
                      max={1440}
                      value={draft.notifications.missedReminderGraceMinutes ?? 60}
                      onChange={(e) =>
                        setDraft((d) => ({
                          ...d,
                          notifications: {
                            ...d.notifications,
                            missedReminderGraceMinutes: Number(e.target.value),
                          },
                        }))
                      }
                    />
                  </div>
                </div>

                {[
                  {
                    id: "notif-generic-text",
                    key: "genericNotificationText" as const,
                    label: "Privacy Mode (Generic Notification Text)",
                    desc: "Hide sensitive task/commitment titles in OS notification banners.",
                  },
                  {
                    id: "notif-auto-tasks",
                    key: "autoTaskReminders" as const,
                    label: "Automatic Task Deadline Reminders",
                    desc: "Automatically schedule a default reminder when creating tasks with due dates.",
                  },
                  {
                    id: "notif-auto-commitments",
                    key: "autoCommitmentReminders" as const,
                    label: "Automatic Commitment Reminders",
                    desc: "Automatically schedule a default reminder when creating new commitments.",
                  },
                ].map((item) => (
                  <div
                    key={item.id}
                    className="flex items-center justify-between gap-4 py-1.5 border-t border-[var(--border-subtle)]"
                  >
                    <div>
                      <p className="text-[13px] font-medium text-[var(--text-primary)]">
                        {item.label}
                      </p>
                      <p className="text-xs text-[var(--text-muted)]">{item.desc}</p>
                    </div>
                    <Switch
                      id={item.id}
                      checked={Boolean(draft.notifications[item.key])}
                      onChange={(checked) =>
                        setDraft((d) => ({
                          ...d,
                          notifications: { ...d.notifications, [item.key]: checked },
                        }))
                      }
                    />
                  </div>
                ))}

                {renderCategoryFooter("notifications")}
              </Card>
            )}

            {section === "productivity" && (
              <Card padding="md" className="max-w-2xl space-y-4">
                <SectionHeader
                  title="Productivity Defaults"
                  meta="Consumed by upcoming Tasks and Planner modules"
                />

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div className="space-y-1.5">
                    <label
                      htmlFor="prod-task-duration"
                      className="block text-xs font-medium text-[var(--text-secondary)]"
                    >
                      Default Task Duration (min, 5–480)
                    </label>
                    <Input
                      id="prod-task-duration"
                      type="number"
                      min={5}
                      max={480}
                      value={draft.productivity.defaultTaskDurationMinutes}
                      onChange={(e) =>
                        setDraft((d) => ({
                          ...d,
                          productivity: {
                            ...d.productivity,
                            defaultTaskDurationMinutes: Number(e.target.value),
                          },
                        }))
                      }
                    />
                  </div>

                  <div className="space-y-1.5">
                    <label
                      htmlFor="prod-planning-duration"
                      className="block text-xs font-medium text-[var(--text-secondary)]"
                    >
                      Daily Planning Duration (min, 5–120)
                    </label>
                    <Input
                      id="prod-planning-duration"
                      type="number"
                      min={5}
                      max={120}
                      value={draft.productivity.dailyPlanningDurationMinutes}
                      onChange={(e) =>
                        setDraft((d) => ({
                          ...d,
                          productivity: {
                            ...d.productivity,
                            dailyPlanningDurationMinutes: Number(e.target.value),
                          },
                        }))
                      }
                    />
                  </div>

                  <div className="space-y-1.5">
                    <label
                      htmlFor="prod-start-time"
                      className="block text-xs font-medium text-[var(--text-secondary)]"
                    >
                      Working Start Time
                    </label>
                    <Input
                      id="prod-start-time"
                      type="time"
                      value={draft.productivity.workingStartTime}
                      onChange={(e) =>
                        setDraft((d) => ({
                          ...d,
                          productivity: { ...d.productivity, workingStartTime: e.target.value },
                        }))
                      }
                    />
                  </div>

                  <div className="space-y-1.5">
                    <label
                      htmlFor="prod-end-time"
                      className="block text-xs font-medium text-[var(--text-secondary)]"
                    >
                      Working End Time
                    </label>
                    <Input
                      id="prod-end-time"
                      type="time"
                      value={draft.productivity.workingEndTime}
                      onChange={(e) =>
                        setDraft((d) => ({
                          ...d,
                          productivity: { ...d.productivity, workingEndTime: e.target.value },
                        }))
                      }
                    />
                  </div>
                </div>

                <div className="space-y-1.5">
                  <span className="block text-xs font-medium text-[var(--text-secondary)]">
                    Working Days
                  </span>
                  <div className="flex flex-wrap gap-1.5">
                    {WEEKDAYS.map((day) => {
                      const active = draft.productivity.workingDays.includes(day.id);
                      return (
                        <button
                          key={day.id}
                          type="button"
                          onClick={() =>
                            setDraft((d) => {
                              const current = d.productivity.workingDays;
                              const next = active
                                ? current.filter((x) => x !== day.id)
                                : [...current, day.id];
                              return {
                                ...d,
                                productivity: { ...d.productivity, workingDays: next },
                              };
                            })
                          }
                          className={cn(
                            "px-3 py-1 text-xs font-medium rounded-[var(--radius-md)] border transition-colors",
                            active
                              ? "bg-[var(--accent-soft)] border-[var(--accent-border)] text-[var(--accent)]"
                              : "bg-[var(--bg-elevated)] border-[var(--border-default)] text-[var(--text-secondary)] hover:bg-[var(--bg-hover)]"
                          )}
                        >
                          {day.label}
                        </button>
                      );
                    })}
                  </div>
                </div>

                <div className="space-y-1.5 max-w-xs">
                  <label
                    htmlFor="prod-priority"
                    className="block text-xs font-medium text-[var(--text-secondary)]"
                  >
                    Default Task Priority
                  </label>
                  <Select
                    id="prod-priority"
                    value={draft.productivity.defaultTaskPriority}
                    onChange={(e) =>
                      setDraft((d) => ({
                        ...d,
                        productivity: {
                          ...d.productivity,
                          defaultTaskPriority: e.target
                            .value as ApplicationSettings["productivity"]["defaultTaskPriority"],
                        },
                      }))
                    }
                    options={[
                      { value: "low", label: "Low" },
                      { value: "medium", label: "Medium" },
                      { value: "high", label: "High" },
                      { value: "urgent", label: "Urgent" },
                    ]}
                  />
                </div>

                {renderCategoryFooter("productivity")}
              </Card>
            )}

            {section === "data" && (
              <div className="space-y-4">
                <SectionHeader
                  title="Data & Storage Diagnostics"
                  meta="Live metrics from your local SQLite engine"
                  action={
                    <Button
                      variant="outline"
                      size="xs"
                      leadingIcon={<RefreshCw size={12} />}
                      onClick={() => setConfirmRestartOpen(true)}
                    >
                      Restart Engine
                    </Button>
                  }
                />
                <Table
                  rows={diagnosticRows}
                  rowKey={(r) => r.id}
                  columns={[
                    {
                      key: "component",
                      header: "Component",
                      render: (r) => <span className="font-medium">{r.component}</span>,
                    },
                    {
                      key: "status",
                      header: "Status",
                      render: (r) => (
                        <Badge
                          tone={
                            r.status === "Online" || r.status === "Ready" || r.status === "Installed"
                              ? "success"
                              : "neutral"
                          }
                        >
                          {r.status}
                        </Badge>
                      ),
                    },
                    {
                      key: "detail",
                      header: "Details",
                      render: (r) => (
                        <span className="text-xs font-mono text-[var(--text-secondary)]">
                          {r.detail}
                        </span>
                      ),
                    },
                  ]}
                />
                {runtime.diagnostics && (
                  <Card padding="md" className="space-y-2">
                    <div className="flex items-start gap-2.5">
                      <ShieldCheck
                        size={16}
                        className="text-[var(--status-success)] mt-0.5 shrink-0"
                      />
                      <div className="min-w-0 space-y-1">
                        <p className="text-[13px] font-medium text-[var(--text-primary)]">
                          Local Data Directory
                        </p>
                        <p className="text-xs font-mono text-[var(--text-secondary)] break-all">
                          {runtime.diagnostics.dataDir}
                        </p>
                        {runtime.diagnostics.dbPath && (
                          <p className="text-[11px] font-mono text-[var(--text-muted)] break-all">
                            Database: {runtime.diagnostics.dbPath}
                          </p>
                        )}
                      </div>
                    </div>
                  </Card>
                )}

                <BackupRecoverySection />
              </div>
            )}

            {section === "ai" && (
              <div className="max-w-2xl space-y-4">
                <Card padding="md" className="space-y-4">
                  <div className="flex items-start justify-between gap-3">
                    <SectionHeader
                      title="Optional Local AI (Ollama)"
                      meta="100% optional, local-only intelligence. Kunj’s Productivity App works completely offline with AI disabled."
                    />
                    <Badge tone={draftAi.enabled ? "success" : "neutral"}>
                      {draftAi.enabled ? "Enabled (Local)" : "Disabled"}
                    </Badge>
                  </div>

                  <div className="rounded-[var(--radius-md)] border border-[var(--border-subtle)] bg-[var(--bg-secondary)] p-3 flex items-start gap-2.5 text-xs text-[var(--text-secondary)]">
                    <ShieldCheck size={15} className="text-[var(--status-success)] mt-0.5 shrink-0" />
                    <p>
                      <strong>Privacy Guarantee:</strong> Only loopback Ollama endpoints
                      (<code className="font-mono">127.0.0.1</code> / <code className="font-mono">localhost</code>)
                      are permitted. No cloud AI APIs, no automatic model downloads, no autonomous writes, and
                      sensitive identifiers (policy/serial/document numbers, vault paths, tokens) are never sent.
                    </p>
                  </div>

                  <div className="flex items-center justify-between py-2 border-b border-[var(--border-subtle)]">
                    <div>
                      <p className="text-[13px] font-medium text-[var(--text-primary)]">
                        Enable Optional Local AI
                      </p>
                      <p className="text-xs text-[var(--text-muted)]">
                        Disabled by default. Turn on only if you run Ollama locally.
                      </p>
                    </div>
                    <Switch
                      id="ai-enabled-switch"
                      checked={draftAi.enabled}
                      onChange={(enabled) =>
                        setDraft((prev) => ({
                          ...prev,
                          ai: {
                            ...draftAi,
                            enabled,
                            provider: enabled && draftAi.provider === "none" ? "ollama" : draftAi.provider,
                          },
                        }))
                      }
                    />
                  </div>

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div>
                      <label className="block text-xs font-medium text-[var(--text-secondary)] mb-1">
                        Provider
                      </label>
                      <Select
                        value={draftAi.provider}
                        options={[
                          { value: "none", label: "None (Disabled)" },
                          { value: "ollama", label: "Ollama (Local Runtime)" },
                        ]}
                        onChange={(e) =>
                          setDraft((prev) => ({
                            ...prev,
                            ai: { ...draftAi, provider: e.target.value as "none" | "ollama" },
                          }))
                        }
                        aria-label="AI Provider"
                      />
                    </div>

                    <div>
                      <label className="block text-xs font-medium text-[var(--text-secondary)] mb-1">
                        Request Timeout (seconds)
                      </label>
                      <Input
                        type="number"
                        min={2}
                        max={120}
                        value={draftAi.timeoutSeconds}
                        onChange={(e) =>
                          setDraft((prev) => ({
                            ...prev,
                            ai: { ...draftAi, timeoutSeconds: Number(e.target.value) || 30 },
                          }))
                        }
                        aria-label="AI Request Timeout"
                      />
                    </div>
                  </div>

                  <div>
                    <label className="block text-xs font-medium text-[var(--text-secondary)] mb-1">
                      Local Ollama Endpoint
                    </label>
                    <Input
                      value={draftAi.ollamaEndpoint}
                      onChange={(e) =>
                        setDraft((prev) => ({
                          ...prev,
                          ai: { ...draftAi, ollamaEndpoint: e.target.value },
                        }))
                      }
                      placeholder="http://127.0.0.1:11434"
                      aria-label="Local Ollama Endpoint"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-medium text-[var(--text-secondary)] mb-1">
                      Model Name
                    </label>
                    <Input
                      value={draftAi.model}
                      onChange={(e) =>
                        setDraft((prev) => ({
                          ...prev,
                          ai: { ...draftAi, model: e.target.value },
                        }))
                      }
                      placeholder="e.g., llama3.2:latest (installed manually via ollama pull)"
                      aria-label="Local AI Model"
                    />
                    {aiTestResult && aiTestResult.availableModels.length > 0 && (
                      <div className="mt-2 flex flex-wrap gap-1.5">
                        {aiTestResult.availableModels.map((m) => (
                          <button
                            key={m}
                            type="button"
                            onClick={() =>
                              setDraft((prev) => ({ ...prev, ai: { ...draftAi, model: m } }))
                            }
                            className="px-2 py-0.5 text-[11px] rounded-[var(--radius-pill)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] text-[var(--text-secondary)] hover:text-[var(--text-primary)]"
                          >
                            {m}
                          </button>
                        ))}
                      </div>
                    )}
                  </div>

                  {aiTestResult && (
                    <div className="rounded-[var(--radius-md)] border border-[var(--border-subtle)] bg-[var(--bg-secondary)] p-3 text-xs space-y-1">
                      <div className="flex items-center justify-between">
                        <span className="font-medium text-[var(--text-primary)]">
                          Connection Diagnostics
                        </span>
                        <Badge tone={aiTestResult.reachable ? "success" : "warning"}>
                          {aiTestResult.reachable ? `Reachable (${aiTestResult.latencyMs}ms)` : "Unreachable"}
                        </Badge>
                      </div>
                      <p className="text-[var(--text-secondary)]">{aiTestResult.message}</p>
                    </div>
                  )}

                  {saveError && (
                    <p className="text-xs text-[var(--status-error)]">{saveError}</p>
                  )}

                  <div className="flex flex-wrap items-center justify-between gap-2 pt-2 border-t border-[var(--border-subtle)]">
                    <div className="flex items-center gap-2">
                      <Button
                        variant="secondary"
                        size="sm"
                        onClick={() => void handleTestAiConnection()}
                        disabled={aiTesting}
                      >
                        {aiTesting ? "Testing..." : "Test Connection"}
                      </Button>
                      <Button
                        variant="ghost"
                        size="sm"
                        onClick={() => setResetTarget("ai")}
                      >
                        <RotateCcw size={13} />
                        Clear Configuration
                      </Button>
                    </div>
                    <Button
                      size="sm"
                      disabled={saving || !isCategoryDirty}
                      onClick={() => void handleSaveCategory("ai")}
                    >
                      {saving ? "Saving..." : "Save AI Settings"}
                    </Button>
                  </div>
                </Card>
              </div>
            )}

            {section === "about" && (
              <div className="space-y-4">
                <Card padding="md" className="max-w-2xl space-y-3">
                  <SectionHeader title="About Kunj’s Productivity App" />
                  <p className="text-[13px] text-[var(--text-primary)] font-medium">
                    Your life, organized. Your data, yours. Forever free.
                  </p>
                  <p className="text-xs text-[var(--text-secondary)] leading-relaxed">
                    Kunj’s Productivity App is an open-source (Apache-2.0), local-first, offline-first personal
                    productivity desktop application built with Tauri 2, React, TypeScript, Java 21,
                    Spring Boot, and SQLite. Zero accounts, zero telemetry, and zero mandatory cloud
                    services.
                  </p>
                  <div className="pt-2 flex flex-wrap gap-2">
                    <Badge tone="neutral">App v{runtime.health?.version ?? "1.0.0"}</Badge>
                    <Badge tone="neutral">Schema v{runtime.health?.dbSchemaVersion ?? "9"}</Badge>
                    <Badge tone="success">Apache-2.0 Open Source</Badge>
                  </div>
                </Card>

                <UpdateApplicationSection />
              </div>
            )}
          </div>
        </div>
      )}

      {/* Unsaved Changes Guard */}
      <ConfirmDialog
        open={pendingSection !== null}
        onClose={() => setPendingSection(null)}
        onConfirm={() => {
          if (pendingSection) {
            setDraft(settings);
            setProfileDirty(false);
            setSaveError(null);
            setSection(pendingSection);
          }
        }}
        title="Discard unsaved changes?"
        description="You have unsaved changes in this section. Switching sections will discard them."
        confirmLabel="Discard Changes"
        danger
      />

      {/* Reset Settings Confirmation */}
      <ConfirmDialog
        open={resetTarget !== null}
        onClose={() => setResetTarget(null)}
        onConfirm={() => void handleConfirmReset()}
        title={
          resetTarget === "all"
            ? "Reset all application settings?"
            : `Reset ${resetTarget} settings?`
        }
        description="Selected preferences will return to their default values. Your local profile and data will NOT be deleted."
        confirmLabel="Reset Settings"
        danger
      />

      {/* Restart Local Engine Confirmation */}
      <ConfirmDialog
        open={confirmRestartOpen}
        onClose={() => setConfirmRestartOpen(false)}
        onConfirm={() => void runtime.restart()}
        title="Restart local backend engine?"
        description="Kunj’s Productivity App will gracefully checkpoint SQLite and start a fresh authenticated local backend session."
        confirmLabel="Restart Engine"
      />
    </div>
  );
}
