import { useCallback, useEffect, useState } from "react";
import { Archive, CheckCircle2, RotateCcw, ShieldCheck, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/Button";
import { ConfirmDialog } from "@/components/ui/Overlay";
import { Badge, Card, SectionHeader } from "@/components/ui/Surface";
import { useToast } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import type { BackupRecordItem, BackupValidationResult } from "@/lib/api/client";

function formatSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

export function BackupRecoverySection() {
  const { apiClient, refreshDiagnostics } = useBackendRuntime();
  const { notify } = useToast();

  const [backups, setBackups] = useState<BackupRecordItem[]>([]);
  const [busy, setBusy] = useState(false);
  const [validation, setValidation] = useState<BackupValidationResult | null>(null);
  const [restoreTarget, setRestoreTarget] = useState<BackupRecordItem | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<BackupRecordItem | null>(null);

  const loadBackups = useCallback(async () => {
    if (!apiClient?.listBackups) return;
    try {
      const list = await apiClient.listBackups();
      setBackups(list);
    } catch {
      // Handled gracefully
    }
  }, [apiClient]);

  useEffect(() => {
    void loadBackups();
  }, [loadBackups]);

  const handleCreate = async () => {
    if (!apiClient?.createBackup) return;
    setBusy(true);
    try {
      const created = await apiClient.createBackup({});
      notify({
        title: "Local backup created",
        description: `${created.fileName} (${formatSize(created.byteSize)}) verified with SHA-256.`,
        tone: "success",
      });
      await loadBackups();
      await refreshDiagnostics();
    } catch (err) {
      notify({
        title: "Backup failed",
        description: err instanceof Error ? err.message : "Could not create backup.",
        tone: "error",
      });
    } finally {
      setBusy(false);
    }
  };

  const handleValidate = async (b: BackupRecordItem) => {
    if (!apiClient?.validateBackup) return;
    setBusy(true);
    try {
      const res = await apiClient.validateBackup(b.id);
      setValidation(res);
      notify({
        title: res.valid ? "Backup verified" : "Backup integrity failed",
        description: res.valid
          ? `Verified ${res.verifiedFileCount} file(s), SQLite integrity & foreign keys OK.`
          : res.errors.join("; "),
        tone: res.valid ? "success" : "error",
      });
    } finally {
      setBusy(false);
    }
  };

  const handleConfirmRestore = async () => {
    if (!restoreTarget || !apiClient?.restoreBackup) return;
    setBusy(true);
    try {
      const res = await apiClient.restoreBackup(restoreTarget.id, true);
      notify({
        title: "Backup restored safely",
        description: `${res.message} (${res.reindexedSearchCount} search records reconciled).`,
        tone: "success",
      });
      setRestoreTarget(null);
      await loadBackups();
    } catch (err) {
      notify({
        title: "Restore failed and rolled back",
        description: err instanceof Error ? err.message : "Restore failed safely.",
        tone: "error",
      });
    } finally {
      setBusy(false);
    }
  };

  const handleConfirmDelete = async () => {
    if (!deleteTarget || !apiClient?.deleteBackup) return;
    setBusy(true);
    try {
      await apiClient.deleteBackup(deleteTarget.id);
      setDeleteTarget(null);
      await loadBackups();
      await refreshDiagnostics();
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card padding="md" className="space-y-4">
      <div className="flex items-start justify-between gap-3">
        <SectionHeader
          title="Local Backup & Disaster Recovery"
          meta="Consistent SQLite VACUUM INTO + Vault ZIP snapshots with SHA-256 verification and pre-restore rollback."
        />
        <Button size="sm" onClick={() => void handleCreate()} disabled={busy}>
          <Archive size={14} />
          {busy ? "Working..." : "Create Backup"}
        </Button>
      </div>

      {validation && (
        <div className="rounded-[var(--radius-md)] border border-[var(--border-subtle)] bg-[var(--bg-secondary)] p-3 text-xs flex items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <ShieldCheck size={15} className={validation.valid ? "text-[var(--status-success)]" : "text-[var(--status-error)]"} />
            <span>
              {validation.valid
                ? `Verified schema v${validation.schemaVersion} · ${validation.verifiedFileCount} file(s) · Integrity & FK OK`
                : `Validation failed: ${validation.errors.join("; ")}`}
            </span>
          </div>
          <Badge tone={validation.valid ? "success" : "error"}>{validation.valid ? "VALID" : "INVALID"}</Badge>
        </div>
      )}

      {backups.length === 0 ? (
        <p className="text-xs text-[var(--text-muted)]">
          No local backups created yet. Click &ldquo;Create Backup&rdquo; to save a verifiable local snapshot.
        </p>
      ) : (
        <div className="space-y-2">
          {backups.map((b) => (
            <div
              key={b.id}
              className="p-3 rounded-[var(--radius-md)] border border-[var(--border-subtle)] bg-[var(--bg-secondary)] flex flex-wrap items-center justify-between gap-2 text-xs"
            >
              <div className="min-w-0 space-y-0.5">
                <div className="flex items-center gap-2 flex-wrap">
                  <span className="font-mono font-medium text-[var(--text-primary)]">{b.fileName}</span>
                  <Badge tone={b.status === "SUCCESS" ? "success" : "error"}>{b.status}</Badge>
                  <Badge tone="neutral">{b.triggerType}</Badge>
                </div>
                <p className="text-[11px] text-[var(--text-muted)]">
                  {formatSize(b.byteSize)} · {b.createdAt.slice(0, 19).replace("T", " ")} UTC · SHA-256 {b.sha256.slice(0, 12)}…
                </p>
              </div>
              <div className="flex items-center gap-1.5">
                <Button variant="secondary" size="xs" disabled={busy || !b.fileExists} onClick={() => void handleValidate(b)}>
                  <CheckCircle2 size={12} />
                  Validate
                </Button>
                <Button variant="secondary" size="xs" disabled={busy || !b.fileExists} onClick={() => setRestoreTarget(b)}>
                  <RotateCcw size={12} />
                  Restore
                </Button>
                <Button variant="ghost" size="xs" disabled={busy} onClick={() => setDeleteTarget(b)} aria-label={`Delete ${b.fileName}`}>
                  <Trash2 size={12} />
                </Button>
              </div>
            </div>
          ))}
        </div>
      )}

      <ConfirmDialog
        open={restoreTarget !== null}
        onClose={() => setRestoreTarget(null)}
        onConfirm={() => void handleConfirmRestore()}
        title="Restore local backup?"
        description="Kunj’s Productivity App will validate checksums, save a pre-restore recovery snapshot of your current data, restore the selected backup, and verify SQLite integrity."
        confirmLabel="Restore Backup"
        danger
      />

      <ConfirmDialog
        open={deleteTarget !== null}
        onClose={() => setDeleteTarget(null)}
        onConfirm={() => void handleConfirmDelete()}
        title="Delete local backup?"
        description="This permanently deletes the selected local backup archive from disk."
        confirmLabel="Delete Backup"
        danger
      />
    </Card>
  );
}
