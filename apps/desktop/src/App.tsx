import { useState, type ReactNode } from "react";
import {
  BackendProvider,
  useBackendRuntime,
  type BackendRuntimeState,
} from "@/features/runtime/BackendProvider";
import { ThemeProvider } from "@/features/theme/ThemeProvider";
import { SettingsProvider } from "@/features/settings/SettingsProvider";
import { ToastProvider, ErrorState, LoadingState, useToast } from "@/components/feedback/Feedback";
import { AppShell } from "@/components/layout/AppShell";
import { HomeDashboard } from "@/features/dashboard/HomeDashboard";
import { InboxView } from "@/features/inbox/InboxView";
import { TasksView } from "@/features/tasks/TasksView";
import { CommitmentsView } from "@/features/commitments/CommitmentsView";
import { CalendarView } from "@/features/calendar/CalendarView";
import { ReminderProvider, useReminders } from "@/features/reminders/ReminderProvider";
import { UpdaterProvider } from "@/features/updater/UpdaterProvider";
import { NotificationCenterDrawer } from "@/features/reminders/NotificationCenterDrawer";
import { DocumentsView } from "@/features/documents/DocumentsView";
import { PersonalAdminView } from "@/features/personal-admin/PersonalAdminView";
import { AnalyticsView } from "@/features/analytics/AnalyticsView";
import { AutomationsView } from "@/features/automation/AutomationsView";
import { SettingsView } from "@/features/settings/SettingsView";
import { ModulePlaceholderView } from "@/features/navigation/ModulePlaceholderView";
import { GlobalSearchDialog } from "@/features/search/GlobalSearchDialog";
import { QuickCaptureDialog } from "@/features/quick-capture/QuickCaptureDialog";
import type { NavRouteId } from "@/features/navigation/navConfig";
import type { BackendTransport } from "@/lib/tauri/backend";
import type { SystemApiClient } from "@/lib/api/client";
import { Card } from "@/components/ui/Surface";

function OperationalWorkspace() {
  const [activeRoute, setActiveRoute] = useState<NavRouteId>("home");
  const [searchOpen, setSearchOpen] = useState(false);
  const [captureOpen, setCaptureOpen] = useState(false);
  const [capturePrefill, setCapturePrefill] = useState("");
  const [notificationsOpen, setNotificationsOpen] = useState(false);
  const { unreadCount } = useReminders();

  const openQuickCapture = (prefill = "") => {
    setCapturePrefill(prefill);
    setCaptureOpen(true);
  };

  return (
    <>
      <AppShell
        activeRoute={activeRoute}
        onSelectRoute={setActiveRoute}
        onOpenSearch={() => setSearchOpen((prev) => !prev)}
        onOpenQuickCapture={() => openQuickCapture()}
        onOpenNotifications={() => setNotificationsOpen(true)}
        unreadNotificationCount={unreadCount}
      >
        {activeRoute === "home" ? (
          <HomeDashboard
            onOpenQuickCapture={openQuickCapture}
            onNavigateRoute={setActiveRoute}
            onOpenNotifications={() => setNotificationsOpen(true)}
          />
        ) : activeRoute === "inbox" ? (
          <InboxView onOpenQuickCapture={() => openQuickCapture()} />
        ) : activeRoute === "tasks" ? (
          <TasksView />
        ) : activeRoute === "commitments" ? (
          <CommitmentsView />
        ) : activeRoute === "calendar" ? (
          <CalendarView onNavigateRoute={setActiveRoute} />
        ) : activeRoute === "documents" ? (
          <DocumentsView />
        ) : activeRoute === "personal-admin" ? (
          <PersonalAdminView />
        ) : activeRoute === "analytics" ? (
          <AnalyticsView />
        ) : activeRoute === "automations" ? (
          <AutomationsView />
        ) : activeRoute === "settings" ? (
          <SettingsView />
        ) : (
          <ModulePlaceholderView
            routeId={activeRoute}
            onOpenQuickCapture={() => openQuickCapture()}
          />
        )}
      </AppShell>

      <NotificationCenterDrawer
        open={notificationsOpen}
        onClose={() => setNotificationsOpen(false)}
        onNavigateRoute={setActiveRoute}
      />
      <GlobalSearchDialog
        open={searchOpen}
        onClose={() => setSearchOpen(false)}
        onNavigateRoute={setActiveRoute}
      />
      <QuickCaptureDialog
        open={captureOpen}
        initialText={capturePrefill}
        onClose={() => setCaptureOpen(false)}
      />
    </>
  );
}

function RuntimeGate({ runtime }: { runtime: BackendRuntimeState }) {
  if (runtime.phase === "starting" || runtime.phase === "verifying") {
    return (
      <main className="min-h-screen bg-[var(--bg-primary)] text-[var(--text-primary)] flex items-center justify-center p-8">
        <Card padding="lg" className="max-w-md w-full text-center space-y-2">
          <p className="text-[11px] font-semibold uppercase tracking-widest text-[var(--accent)]">
            Kunj’s Productivity App
          </p>
          <LoadingState
            label={
              runtime.phase === "starting"
                ? "Starting local engine..."
                : "Verifying local security & database..."
            }
            detail="Initializing local SQLite storage and loopback session handshake."
          />
        </Card>
      </main>
    );
  }

  if (runtime.phase === "disconnected") {
    return (
      <main className="min-h-screen bg-[var(--bg-primary)] text-[var(--text-primary)] flex items-center justify-center p-8">
        <div className="max-w-md w-full">
          <ErrorState
            title="Local backend disconnected"
            message={runtime.errorMessage ?? "Attempting automatic recovery..."}
            onRetry={() => void runtime.restart()}
            retryLabel="Restart Now"
          />
        </div>
      </main>
    );
  }

  if (runtime.phase === "failed") {
    return (
      <main className="min-h-screen bg-[var(--bg-primary)] text-[var(--text-primary)] flex items-center justify-center p-8">
        <div className="max-w-md w-full">
          <ErrorState
            title="Local engine unavailable"
            message={runtime.errorMessage ?? "Could not connect to the local backend."}
            onRetry={() => void runtime.restart()}
            retryLabel="Retry Startup"
          />
        </div>
      </main>
    );
  }

  return <OperationalWorkspace />;
}

function ConnectedApp() {
  const runtime = useBackendRuntime();
  return <RuntimeGate runtime={runtime} />;
}

export interface AppProps {
  transport?: BackendTransport;
  clientFactory?: (baseUrl: string, token: string) => SystemApiClient;
}

function UpdaterToastBridge({ children }: { children: ReactNode }) {
  const { notify } = useToast();
  return (
    <UpdaterProvider
      onUpdateAvailable={(info) =>
        notify({
          tone: "info",
          title: `Update v${info.version} available`,
          description: "Open Settings → About to review release notes and install when ready.",
        })
      }
      onUpdateReadyToRestart={(info) =>
        notify({
          tone: "success",
          title: `Update v${info.version} ready to apply`,
          description: "Open Settings → About and restart whenever you are ready.",
        })
      }
    >
      {children}
    </UpdaterProvider>
  );
}

export default function App({ transport, clientFactory }: AppProps = {}) {
  return (
    <ThemeProvider>
      <ToastProvider>
        <UpdaterToastBridge>
          <BackendProvider transport={transport} clientFactory={clientFactory}>
            <SettingsProvider>
              <ReminderProvider>
                <ConnectedApp />
              </ReminderProvider>
            </SettingsProvider>
          </BackendProvider>
        </UpdaterToastBridge>
      </ToastProvider>
    </ThemeProvider>
  );
}
