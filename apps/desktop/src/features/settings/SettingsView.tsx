import { useState } from "react";
import { RefreshCw, ShieldCheck } from "lucide-react";
import { Button } from "@/components/ui/Button";
import { RadioGroup, Select, Switch } from "@/components/ui/Controls";
import { ConfirmDialog } from "@/components/ui/Overlay";
import { Badge, Card, PageHeader, SectionHeader, Table, Tabs } from "@/components/ui/Surface";
import { Skeleton, useToast } from "@/components/feedback/Feedback";
import { useTheme, type ThemePreference } from "@/features/theme/ThemeProvider";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";

export function SettingsView() {
  const { preference, resolvedTheme, setPreference } = useTheme();
  const runtime = useBackendRuntime();
  const { notify } = useToast();

  const [activeTab, setActiveTab] = useState("general");
  const [confirmRestartOpen, setConfirmRestartOpen] = useState(false);
  const [compactDensity, setCompactDensity] = useState(false);
  const [startPage, setStartPage] = useState("home");

  const diagnosticRows = [
    {
      id: "engine",
      component: "Local Backend Engine",
      status: runtime.health?.status === "UP" ? "Online" : "Unavailable",
      detail: `v${runtime.health?.version ?? "0.1.0"} (Loopback-only)`,
    },
    {
      id: "sqlite",
      component: "SQLite Database",
      status: "Ready",
      detail: `Schema v${runtime.health?.dbSchemaVersion ?? "1"} · ${
        runtime.diagnostics ? `${Math.round(runtime.diagnostics.dbSizeBytes / 1024)} KB` : "—"
      }`,
    },
    {
      id: "tesseract",
      component: "Tesseract OCR (Optional)",
      status: runtime.diagnostics?.tesseractAvailable ? "Installed" : "Not Installed",
      detail: runtime.diagnostics?.tesseractVersion ?? "Degrades gracefully until Phase 10",
    },
    {
      id: "ollama",
      component: "Local AI / Ollama (Optional)",
      status: runtime.diagnostics?.ollamaEnabled ? "Enabled" : "Disabled",
      detail: "100% opt-in local runtime (Phase 13)",
    },
  ];

  return (
    <div className="space-y-6">
      <PageHeader
        title="Settings"
        description="Appearance, local engine diagnostics, and desktop preferences."
        badge={<Badge tone="success">Offline-First</Badge>}
      />

      <Tabs
        activeId={activeTab}
        onChange={setActiveTab}
        items={[
          { id: "general", label: "Appearance & General" },
          { id: "engine", label: "Local Engine & Storage" },
          { id: "components", label: "UI System Preview" },
        ]}
      />

      {activeTab === "general" && (
        <div className="space-y-5 max-w-2xl">
          <section>
            <SectionHeader title="Theme" meta={`Active: ${resolvedTheme}`} />
            <Card padding="md">
              <RadioGroup
                name="Theme preference"
                value={preference}
                onChange={(val) => {
                  setPreference(val as ThemePreference);
                  notify({
                    title: "Theme updated",
                    description: `Appearance preference saved locally (${val}).`,
                    tone: "success",
                  });
                }}
                options={[
                  {
                    value: "system",
                    label: "System Default",
                    description: "Automatically follows your macOS / OS appearance.",
                  },
                  {
                    value: "light",
                    label: "Light",
                    description: "Warm alabaster surfaces with crisp hairline borders.",
                  },
                  {
                    value: "dark",
                    label: "Dark",
                    description: "Deep carbon-zinc surfaces tuned for low-light focus.",
                  },
                ]}
              />
            </Card>
          </section>

          <section>
            <SectionHeader title="Workspace Preferences (Preview)" />
            <Card padding="md" className="space-y-4">
              <div className="flex items-center justify-between gap-4">
                <div>
                  <p className="text-[13px] font-medium text-[var(--text-primary)]">
                    Default Landing View
                  </p>
                  <p className="text-xs text-[var(--text-muted)]">
                    Choose which screen opens when launching DayFlow Zero.
                  </p>
                </div>
                <div className="w-[180px] shrink-0">
                  <Select
                    aria-label="Default landing view"
                    value={startPage}
                    onChange={(e) => setStartPage(e.target.value)}
                    options={[
                      { value: "home", label: "Home Dashboard" },
                      { value: "inbox", label: "Inbox" },
                      { value: "tasks", label: "Tasks" },
                    ]}
                  />
                </div>
              </div>

              <div className="pt-3 border-t border-[var(--border-subtle)] flex items-center justify-between gap-4">
                <div>
                  <p className="text-[13px] font-medium text-[var(--text-primary)]">
                    Compact List Density
                  </p>
                  <p className="text-xs text-[var(--text-muted)]">
                    Increases visible items per screen in task and schedule lists.
                  </p>
                </div>
                <Switch
                  checked={compactDensity}
                  onChange={setCompactDensity}
                  id="compact-density-switch"
                />
              </div>
            </Card>
          </section>
        </div>
      )}

      {activeTab === "engine" && (
        <div className="space-y-5">
          <section>
            <SectionHeader
              title="Local Runtime Diagnostics"
              meta="Live data from supervised Java 21 backend"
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
          </section>

          {runtime.diagnostics && (
            <Card padding="md" className="flex items-start gap-3">
              <ShieldCheck size={16} className="text-[var(--status-success)] mt-0.5 shrink-0" />
              <div className="space-y-1 min-w-0">
                <p className="text-[13px] font-medium text-[var(--text-primary)]">
                  Local Data Directory (100% Owned by You)
                </p>
                <p className="text-xs font-mono text-[var(--text-secondary)] break-all">
                  {runtime.diagnostics.dataDir}
                </p>
              </div>
            </Card>
          )}
        </div>
      )}

      {activeTab === "components" && (
        <div className="space-y-4 max-w-2xl">
          <SectionHeader title="Skeleton & Notification Primitives" />
          <Card padding="md" className="space-y-4">
            <div className="space-y-2">
              <Skeleton className="h-4 w-1/3" />
              <Skeleton className="h-3 w-2/3" />
            </div>
            <div className="flex flex-wrap gap-2">
              <Button
                variant="primary"
                size="sm"
                onClick={() =>
                  notify({
                    title: "Toast notification verified",
                    description: "Design tokens and transitions are active.",
                    tone: "success",
                  })
                }
              >
                Trigger Toast
              </Button>
              <Button
                variant="outline"
                size="sm"
                onClick={() => setConfirmRestartOpen(true)}
              >
                Preview Confirm Dialog
              </Button>
            </div>
          </Card>
        </div>
      )}

      <ConfirmDialog
        open={confirmRestartOpen}
        onClose={() => setConfirmRestartOpen(false)}
        onConfirm={() => void runtime.restart()}
        title="Restart local backend engine?"
        description="DayFlow Zero will gracefully checkpoint SQLite and start a fresh authenticated local backend session."
        confirmLabel="Restart Engine"
      />
    </div>
  );
}
