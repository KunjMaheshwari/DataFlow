import { useEffect, useRef, useState } from "react";
import {
  AlertTriangle,
  Archive,
  CheckCircle2,
  RefreshCw,
  Trash2,
  X,
} from "lucide-react";
import { Button, IconButton } from "@/components/ui/Button";
import { Input, Textarea } from "@/components/ui/Input";
import { ConfirmDialog } from "@/components/ui/Overlay";
import { Badge, Card } from "@/components/ui/Surface";
import { useToast } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import {
  CaptureTypeIcon,
  formatFileSize,
  ProcessingStatusBadge,
} from "@/features/inbox/ProcessingStatusBadge";
import type { InboxItem } from "@/lib/api/client";

interface InboxDetailPanelProps {
  item: InboxItem;
  onClose: () => void;
  onUpdated: (item: InboxItem) => void;
  onDeleted: (id: string) => void;
}

export function InboxDetailPanel({
  item,
  onClose,
  onUpdated,
  onDeleted,
}: InboxDetailPanelProps) {
  const { apiClient } = useBackendRuntime();
  const { notify } = useToast();

  const [title, setTitle] = useState(item.title);
  const [extractedText, setExtractedText] = useState(item.extractedText);
  const [saving, setSaving] = useState(false);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [confirmAction, setConfirmAction] = useState<"archive" | "delete" | null>(null);
  const previewUrlRef = useRef<string | null>(null);

  useEffect(() => {
    setTitle(item.title);
    setExtractedText(item.extractedText);
  }, [item.id, item.title, item.extractedText]);

  useEffect(() => {
    let active = true;
    const revoke = () => {
      if (
        previewUrlRef.current &&
        previewUrlRef.current.startsWith("blob:") &&
        typeof URL.revokeObjectURL === "function"
      ) {
        URL.revokeObjectURL(previewUrlRef.current);
        previewUrlRef.current = null;
      }
    };

    revoke();
    setPreviewUrl(null);

    if (item.captureType !== "TEXT" && apiClient?.fetchInboxContentBlobUrl) {
      void apiClient
        .fetchInboxContentBlobUrl(item.id)
        .then((url) => {
          if (!active) {
            if (url.startsWith("blob:")) URL.revokeObjectURL(url);
            return;
          }
          previewUrlRef.current = url;
          setPreviewUrl(url);
        })
        .catch(() => {
          if (active) setPreviewUrl(null);
        });
    }

    return () => {
      active = false;
      revoke();
    };
  }, [apiClient, item.captureType, item.id]);

  const isDirty = title.trim() !== item.title || extractedText !== item.extractedText;

  const handleSaveEdits = async () => {
    if (!apiClient?.updateInboxItem || !title.trim()) return;
    setSaving(true);
    try {
      const updated = await apiClient.updateInboxItem(item.id, {
        title: title.trim(),
        extractedText,
      });
      onUpdated(updated);
      notify({ title: "Changes saved", description: "Updated locally in SQLite.", tone: "success" });
    } catch (err) {
      notify({
        title: "Save failed",
        description: err instanceof Error ? err.message : "Could not save edits.",
        tone: "error",
      });
    } finally {
      setSaving(false);
    }
  };

  const handleRetry = async () => {
    if (!apiClient?.retryInboxItem) return;
    setSaving(true);
    try {
      const updated = await apiClient.retryInboxItem(item.id);
      onUpdated(updated);
      notify({ title: "Re-queued for extraction", tone: "info" });
    } catch (err) {
      notify({
        title: "Retry failed",
        description: err instanceof Error ? err.message : "Unable to retry processing.",
        tone: "error",
      });
    } finally {
      setSaving(false);
    }
  };

  const handleMarkReviewed = async () => {
    if (!apiClient?.reviewInboxItem) return;
    setSaving(true);
    try {
      const updated = await apiClient.reviewInboxItem(item.id);
      onUpdated(updated);
      notify({ title: "Marked as reviewed", tone: "success" });
    } catch (err) {
      notify({
        title: "Action failed",
        description: err instanceof Error ? err.message : "Unable to mark reviewed.",
        tone: "error",
      });
    } finally {
      setSaving(false);
    }
  };

  const handleConfirmArchiveOrDelete = async () => {
    if (confirmAction === "archive" && apiClient?.archiveInboxItem) {
      setSaving(true);
      try {
        const updated = await apiClient.archiveInboxItem(item.id);
        onUpdated(updated);
        notify({ title: "Item archived", tone: "info" });
      } finally {
        setSaving(false);
      }
    } else if (confirmAction === "delete" && apiClient?.deleteInboxItem) {
      setSaving(true);
      try {
        await apiClient.deleteInboxItem(item.id);
        onDeleted(item.id);
        notify({ title: "Item deleted", description: "Removed from SQLite and local vault.", tone: "info" });
      } finally {
        setSaving(false);
      }
    }
  };

  return (
    <Card padding="none" className="flex flex-col overflow-hidden">
      {/* Header */}
      <div className="flex items-center justify-between gap-2 px-4 py-3 border-b border-[var(--border-subtle)] bg-[var(--bg-secondary)]/50">
        <div className="flex items-center gap-2 min-w-0">
          <CaptureTypeIcon type={item.captureType} size={16} />
          <span className="text-xs font-semibold text-[var(--text-primary)] truncate">
            Item Details
          </span>
          <ProcessingStatusBadge status={item.processingStatus} reviewed={Boolean(item.reviewedAt)} />
        </div>
        <IconButton label="Close detail panel" size="xs" onClick={onClose}>
          <X size={15} />
        </IconButton>
      </div>

      <div className="p-4 space-y-4 overflow-y-auto max-h-[72vh]">
        {/* Metadata Strip */}
        <div className="flex flex-wrap gap-1.5 text-[11px]">
          <Badge tone="neutral">{item.captureType}</Badge>
          {item.fileSizeBytes > 0 && <Badge tone="neutral">{formatFileSize(item.fileSizeBytes)}</Badge>}
          {item.pageCount != null && <Badge tone="neutral">{item.pageCount} page(s)</Badge>}
          {item.extractionMethod && <Badge tone="neutral">{item.extractionMethod}</Badge>}
          {item.sha256Checksum && (
            <Badge tone="neutral">SHA-256: {item.sha256Checksum.slice(0, 10)}</Badge>
          )}
        </div>

        {/* Error / Needs OCR Banner */}
        {(item.processingStatus === "FAILED" || item.processingStatus === "NEEDS_OCR") && (
          <div
            role="alert"
            className="flex items-start justify-between gap-3 p-3 rounded-[var(--radius-md)] bg-[var(--status-warning-soft)] border border-[var(--border-default)] text-xs"
          >
            <div className="flex items-start gap-2 min-w-0">
              <AlertTriangle size={14} className="text-[var(--status-warning)] shrink-0 mt-0.5" />
              <div className="space-y-0.5">
                <p className="font-medium text-[var(--text-primary)]">
                  {item.processingStatus === "NEEDS_OCR"
                    ? "Local OCR required"
                    : "Extraction failed"}
                </p>
                <p className="text-[var(--text-secondary)]">
                  {item.extractionErrorMessage ?? "Install Tesseract locally or retry extraction."}
                </p>
              </div>
            </div>
            <Button
              variant="outline"
              size="xs"
              leadingIcon={<RefreshCw size={11} />}
              disabled={saving}
              onClick={() => void handleRetry()}
            >
              Retry
            </Button>
          </div>
        )}

        {/* Document / Image Preview */}
        {item.captureType !== "TEXT" && previewUrl && (
          <div className="rounded-[var(--radius-md)] border border-[var(--border-default)] bg-[var(--bg-secondary)] overflow-hidden">
            {item.captureType === "PDF" ? (
              <iframe
                title={`Preview of ${item.title}`}
                src={previewUrl}
                className="w-full h-[220px] bg-white"
              />
            ) : (
              <img
                src={previewUrl}
                alt={item.title}
                className="w-full max-h-[240px] object-contain"
              />
            )}
          </div>
        )}

        {/* Editable Title */}
        <div className="space-y-1">
          <label
            htmlFor="inbox-detail-title"
            className="block text-xs font-medium text-[var(--text-secondary)]"
          >
            Title
          </label>
          <Input
            id="inbox-detail-title"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            maxLength={200}
          />
          {item.originalFilename && (
            <p className="text-[11px] font-mono text-[var(--text-muted)]">
              Original file: {item.originalFilename}
            </p>
          )}
        </div>

        {/* Editable Extracted Text */}
        <div className="space-y-1">
          <div className="flex items-center justify-between">
            <label
              htmlFor="inbox-detail-text"
              className="block text-xs font-medium text-[var(--text-secondary)]"
            >
              Extracted Content (Editable)
            </label>
            <span className="text-[11px] font-mono text-[var(--text-muted)]">
              {extractedText.length.toLocaleString()} chars
            </span>
          </div>
          <Textarea
            id="inbox-detail-text"
            value={extractedText}
            onChange={(e) => setExtractedText(e.target.value)}
            rows={8}
            placeholder="No extracted text available yet. You can also enter or correct text manually."
            className="font-mono text-xs leading-relaxed"
          />
        </div>

        {/* Save / Cancel Edits */}
        {isDirty && (
          <div className="flex items-center justify-end gap-2">
            <Button
              variant="ghost"
              size="xs"
              onClick={() => {
                setTitle(item.title);
                setExtractedText(item.extractedText);
              }}
            >
              Cancel
            </Button>
            <Button
              variant="primary"
              size="xs"
              disabled={saving || !title.trim()}
              onClick={() => void handleSaveEdits()}
            >
              {saving ? "Saving..." : "Save Edits"}
            </Button>
          </div>
        )}

        {/* Review & Lifecycle Actions */}
        <div className="pt-3 border-t border-[var(--border-subtle)] flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            {item.processingStatus !== "ARCHIVED" && !item.reviewedAt && (
              <Button
                variant="primary"
                size="sm"
                leadingIcon={<CheckCircle2 size={13} />}
                disabled={saving}
                onClick={() => void handleMarkReviewed()}
              >
                Mark Reviewed
              </Button>
            )}
            {item.captureType !== "TEXT" && item.processingStatus !== "ARCHIVED" && (
              <Button
                variant="outline"
                size="sm"
                leadingIcon={<RefreshCw size={13} />}
                disabled={saving}
                onClick={() => void handleRetry()}
              >
                Retry
              </Button>
            )}
          </div>

          <div className="flex items-center gap-1.5">
            {item.processingStatus !== "ARCHIVED" && (
              <Button
                variant="ghost"
                size="sm"
                leadingIcon={<Archive size={13} />}
                disabled={saving}
                onClick={() => setConfirmAction("archive")}
              >
                Archive
              </Button>
            )}
            <Button
              variant="ghost"
              size="sm"
              leadingIcon={<Trash2 size={13} />}
              disabled={saving}
              onClick={() => setConfirmAction("delete")}
              className="text-[var(--status-error)] hover:bg-[var(--status-error-soft)]"
            >
              Delete
            </Button>
          </div>
        </div>
      </div>

      <ConfirmDialog
        open={confirmAction !== null}
        onClose={() => setConfirmAction(null)}
        onConfirm={() => void handleConfirmArchiveOrDelete()}
        title={confirmAction === "delete" ? "Delete inbox item permanently?" : "Archive inbox item?"}
        description={
          confirmAction === "delete"
            ? "This permanently deletes the item and its local file from your vault. This cannot be undone."
            : "Archived items move out of your active Inbox queue and can still be viewed via the Archived filter."
        }
        confirmLabel={confirmAction === "delete" ? "Delete Permanently" : "Archive"}
        danger={confirmAction === "delete"}
      />
    </Card>
  );
}
