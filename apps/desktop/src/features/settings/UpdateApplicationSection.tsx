import { useState } from "react";
import {
  AlertTriangle,
  CheckCircle2,
  Download,
  RefreshCw,
  RotateCw,
  ShieldCheck,
} from "lucide-react";
import { Button } from "@/components/ui/Button";
import { ConfirmDialog } from "@/components/ui/Overlay";
import { Badge, Card, SectionHeader } from "@/components/ui/Surface";
import { useUpdater } from "@/features/updater/UpdaterProvider";

function formatMb(bytes: number): string {
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function UpdateApplicationSection() {
  const {
    phase,
    currentVersion,
    configStatus,
    availableUpdate,
    progress,
    lastCheckedAt,
    errorKind,
    errorMessage,
    checkForUpdates,
    downloadAndInstall,
    restartToApplyUpdate,
  } = useUpdater();

  const [confirmRestartOpen, setConfirmRestartOpen] = useState(false);

  const statusBadge = (() => {
    switch (phase) {
      case "checking":
        return <Badge tone="info">Checking…</Badge>;
      case "available":
        return <Badge tone="info">Update Available</Badge>;
      case "downloading":
        return <Badge tone="info">Downloading…</Badge>;
      case "installing":
        return <Badge tone="info">Installing…</Badge>;
      case "ready_to_restart":
        return <Badge tone="success">Ready to Restart</Badge>;
      case "up_to_date":
        return <Badge tone="success">Up to Date</Badge>;
      case "unavailable":
        return <Badge tone="neutral">Updates Unavailable</Badge>;
      case "error":
        return <Badge tone="warning">Update Error</Badge>;
      default:
        return <Badge tone="neutral">Idle</Badge>;
    }
  })();

  const isBusy = phase === "checking" || phase === "downloading" || phase === "installing";

  return (
    <Card padding="md" className="max-w-2xl space-y-4">
      <SectionHeader
        title="Update Application"
        meta="Signed macOS Apple Silicon updates over HTTPS"
        action={statusBadge}
      />

      <div className="flex flex-wrap items-center justify-between gap-3 py-2 border-y border-[var(--border-subtle)]">
        <div className="space-y-0.5">
          <p className="text-[13px] font-medium text-[var(--text-primary)]">
            Installed Version: v{currentVersion}
          </p>
          <p className="text-xs text-[var(--text-muted)]">
            {lastCheckedAt
              ? `Last checked ${new Date(lastCheckedAt).toLocaleString()}`
              : "Checks automatically on startup and periodically when online."}
          </p>
        </div>

        <Button
          variant="outline"
          size="sm"
          leadingIcon={<RefreshCw size={13} className={phase === "checking" ? "animate-spin" : ""} />}
          disabled={isBusy || phase === "unavailable"}
          onClick={() => void checkForUpdates({ manual: true })}
        >
          {phase === "checking" ? "Checking..." : "Check for Updates"}
        </Button>
      </div>

      {phase === "unavailable" && (
        <div
          role="status"
          className="px-3.5 py-2.5 rounded-[var(--radius-md)] border border-[var(--border-default)] bg-[var(--bg-secondary)] text-xs text-[var(--text-secondary)] space-y-1"
        >
          <p className="font-medium text-[var(--text-primary)]">
            Automatic updates are not configured for this build
          </p>
          <p>
            {configStatus?.reason ??
              "No signed update channel is active yet. Your local data and offline features remain 100% available."}
          </p>
        </div>
      )}

      {phase === "up_to_date" && (
        <div
          role="status"
          className="flex items-center gap-2 px-3.5 py-2.5 rounded-[var(--radius-md)] border border-[var(--status-success)]/30 bg-[var(--status-success-soft)] text-xs text-[var(--status-success)]"
        >
          <CheckCircle2 size={14} className="shrink-0" />
          <span>You are running the latest version (v{currentVersion}).</span>
        </div>
      )}

      {phase === "available" && availableUpdate && (
        <div className="rounded-[var(--radius-md)] border border-[var(--accent-border)] bg-[var(--accent-soft)] p-3.5 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <p className="text-[13px] font-semibold text-[var(--text-primary)]">
                Version v{availableUpdate.version} is available
              </p>
              {availableUpdate.date && (
                <p className="text-[11px] text-[var(--text-muted)]">
                  Released {availableUpdate.date}
                </p>
              )}
            </div>
            <Button
              variant="primary"
              size="sm"
              leadingIcon={<Download size={13} />}
              onClick={() => void downloadAndInstall()}
            >
              Download & Install
            </Button>
          </div>
          {availableUpdate.notes && (
            <div className="rounded-[var(--radius-sm)] bg-[var(--bg-elevated)] border border-[var(--border-subtle)] p-2.5 max-h-36 overflow-y-auto text-xs text-[var(--text-secondary)] whitespace-pre-wrap">
              {availableUpdate.notes}
            </div>
          )}
        </div>
      )}

      {(phase === "downloading" || phase === "installing") && (
        <div role="status" className="space-y-2">
          <div className="flex items-center justify-between text-xs text-[var(--text-secondary)]">
            <span>
              {phase === "downloading"
                ? `Downloading v${availableUpdate?.version ?? ""} in background…`
                : "Verifying cryptographic signature & installing update…"}
            </span>
            <span className="font-mono">
              {progress.percent !== null
                ? `${progress.percent}%`
                : formatMb(progress.downloadedBytes)}
              {progress.totalBytes ? ` (${formatMb(progress.downloadedBytes)} / ${formatMb(progress.totalBytes)})` : ""}
            </span>
          </div>
          <div
            role="progressbar"
            aria-valuemin={0}
            aria-valuemax={100}
            aria-valuenow={progress.percent ?? undefined}
            className="h-2 w-full rounded-full bg-[var(--bg-secondary)] overflow-hidden border border-[var(--border-subtle)]"
          >
            <div
              className="h-full bg-[var(--accent)] transition-[width] duration-200"
              style={{ width: `${progress.percent ?? 35}%` }}
            />
          </div>
        </div>
      )}

      {phase === "ready_to_restart" && (
        <div
          role="status"
          className="rounded-[var(--radius-md)] border border-[var(--status-success)]/30 bg-[var(--status-success-soft)] p-3.5 flex flex-wrap items-center justify-between gap-3"
        >
          <div className="space-y-0.5">
            <p className="text-[13px] font-semibold text-[var(--text-primary)]">
              Update v{availableUpdate?.version} verified and ready to install
            </p>
            <p className="text-xs text-[var(--text-secondary)]">
              Restart whenever you are ready. Your SQLite database, vault files, and settings are preserved.
            </p>
          </div>
          <Button
            variant="primary"
            size="sm"
            leadingIcon={<RotateCw size={13} />}
            onClick={() => setConfirmRestartOpen(true)}
          >
            Restart to Apply Update
          </Button>
        </div>
      )}

      {phase === "error" && errorMessage && (
        <div
          role="alert"
          className="rounded-[var(--radius-md)] border border-[var(--status-warning)]/40 bg-[var(--status-warning-soft)] p-3.5 space-y-2"
        >
          <div className="flex items-start gap-2 text-xs text-[var(--text-primary)]">
            <AlertTriangle size={14} className="shrink-0 mt-0.5 text-[var(--status-warning)]" />
            <div className="space-y-1">
              <p className="font-medium">
                {errorKind === "invalid_signature"
                  ? "Signature Verification Failed"
                  : errorKind === "offline"
                    ? "Offline"
                    : errorKind === "interrupted_download"
                      ? "Download Interrupted"
                      : errorKind === "install_failed"
                        ? "Installation Failed"
                        : "Update Check Failed"}
              </p>
              <p className="text-[var(--text-secondary)]">{errorMessage}</p>
            </div>
          </div>
          <div className="flex justify-end">
            <Button
              variant="outline"
              size="xs"
              onClick={() =>
                availableUpdate && errorKind !== "invalid_signature"
                  ? void downloadAndInstall()
                  : void checkForUpdates({ manual: true })
              }
            >
              Retry
            </Button>
          </div>
        </div>
      )}

      <div className="flex items-center gap-2 text-[11px] text-[var(--text-muted)]">
        <ShieldCheck size={13} className="shrink-0 text-[var(--accent)]" />
        <span>
          Updates require valid Ed25519 cryptographic signatures and never overwrite your local user data directory.
        </span>
      </div>

      <ConfirmDialog
        open={confirmRestartOpen}
        onClose={() => setConfirmRestartOpen(false)}
        onConfirm={() => void restartToApplyUpdate()}
        title="Restart to finish updating?"
        description="Kunj’s Productivity App will safely checkpoint SQLite, stop the local backend, and relaunch into the new version."
        confirmLabel="Restart Now"
      />
    </Card>
  );
}
