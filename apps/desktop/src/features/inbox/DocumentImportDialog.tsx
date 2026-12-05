import { useRef, useState } from "react";
import { AlertCircle, CheckCircle2, FileUp, Upload } from "lucide-react";
import { Dialog } from "@/components/ui/Overlay";
import { Button } from "@/components/ui/Button";
import { Badge } from "@/components/ui/Surface";
import { useToast } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import type { InboxDiagnostics, InboxItem } from "@/lib/api/client";

interface DocumentImportDialogProps {
  open: boolean;
  diagnostics: InboxDiagnostics | null;
  onClose: () => void;
  onImported: (item: InboxItem) => void;
  onOpenExisting: (item: InboxItem) => void;
}

export function DocumentImportDialog({
  open,
  diagnostics,
  onClose,
  onImported,
  onOpenExisting,
}: DocumentImportDialogProps) {
  const { apiClient } = useBackendRuntime();
  const { notify } = useToast();
  const fileInputRef = useRef<HTMLInputElement>(null);

  const [uploading, setUploading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [duplicateItem, setDuplicateItem] = useState<InboxItem | null>(null);
  const [dragActive, setDragActive] = useState(false);

  const resetState = () => {
    setError(null);
    setDuplicateItem(null);
    setUploading(false);
    setDragActive(false);
  };

  const handleClose = () => {
    resetState();
    onClose();
  };

  const processFile = async (file: File) => {
    if (!apiClient?.captureFile) {
      setError("Local backend is not ready.");
      return;
    }
    setUploading(true);
    setError(null);
    setDuplicateItem(null);

    try {
      const result = await apiClient.captureFile(file);
      window.dispatchEvent(new CustomEvent("dayflow:inbox-updated"));
      if (result.duplicate) {
        setDuplicateItem(result.item);
        notify({
          title: "Duplicate document detected",
          description: `"${result.item.title}" already exists in your local Inbox.`,
          tone: "info",
        });
      } else {
        notify({
          title: "Document imported locally",
          description: `"${result.item.title}" queued for offline extraction.`,
          tone: "success",
        });
        onImported(result.item);
        handleClose();
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to import file.");
    } finally {
      setUploading(false);
    }
  };

  return (
    <Dialog
      open={open}
      onClose={handleClose}
      title="Import Document or Image"
      description="Stored strictly in your local vault. Never uploaded to any external service."
      maxWidthClass="max-w-lg"
      footer={
        <Button variant="ghost" size="sm" onClick={handleClose}>
          Close
        </Button>
      }
    >
      <div className="px-5 py-4 space-y-4">
        <div
          onDragOver={(e) => {
            e.preventDefault();
            setDragActive(true);
          }}
          onDragLeave={() => setDragActive(false)}
          onDrop={(e) => {
            e.preventDefault();
            setDragActive(false);
            const dropped = e.dataTransfer.files?.[0];
            if (dropped) void processFile(dropped);
          }}
          className={`flex flex-col items-center justify-center text-center p-7 rounded-[var(--radius-lg)] border-2 border-dashed transition-colors ${
            dragActive
              ? "border-[var(--accent)] bg-[var(--accent-soft)]"
              : "border-[var(--border-default)] bg-[var(--bg-secondary)]/50"
          }`}
        >
          <FileUp size={24} className="text-[var(--text-muted)] mb-2.5" />
          <p className="text-[13px] font-medium text-[var(--text-primary)]">
            Drop a PDF, PNG, or JPEG here
          </p>
          <p className="mt-1 text-xs text-[var(--text-muted)]">
            Max 20 MB · Up to 100 PDF pages · SHA-256 duplicate protection
          </p>
          <input
            ref={fileInputRef}
            type="file"
            accept="application/pdf,image/png,image/jpeg"
            aria-label="Select PDF or image file"
            className="hidden"
            onChange={(e) => {
              const selected = e.target.files?.[0];
              e.target.value = "";
              if (selected) void processFile(selected);
            }}
          />
          <div className="mt-4">
            <Button
              variant="primary"
              size="sm"
              leadingIcon={<Upload size={13} />}
              disabled={uploading}
              onClick={() => fileInputRef.current?.click()}
            >
              {uploading ? "Importing..." : "Choose File"}
            </Button>
          </div>
        </div>

        {/* Local OCR Availability Status */}
        <div className="flex items-center justify-between gap-2 px-3 py-2 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] text-xs">
          <span className="text-[var(--text-secondary)]">Local OCR (Tesseract)</span>
          {diagnostics?.ocrAvailable ? (
            <Badge tone="success">Available ({diagnostics.ocrLanguage})</Badge>
          ) : (
            <Badge tone="warning">Not Installed — PDF text still works</Badge>
          )}
        </div>

        {error && (
          <div
            role="alert"
            className="flex items-start gap-2 px-3 py-2.5 rounded-[var(--radius-md)] bg-[var(--status-error-soft)] border border-[var(--status-error)]/30 text-xs text-[var(--status-error)]"
          >
            <AlertCircle size={14} className="shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
        )}

        {duplicateItem && (
          <div
            role="status"
            className="flex items-center justify-between gap-3 px-3.5 py-2.5 rounded-[var(--radius-md)] bg-[var(--status-info-soft)] border border-[var(--border-default)]"
          >
            <div className="flex items-start gap-2 min-w-0">
              <CheckCircle2 size={15} className="text-[var(--status-info)] shrink-0 mt-0.5" />
              <div className="min-w-0">
                <p className="text-xs font-medium text-[var(--text-primary)]">
                  Already in Inbox (SHA-256 match)
                </p>
                <p className="text-[11px] text-[var(--text-secondary)] truncate">
                  {duplicateItem.title}
                </p>
              </div>
            </div>
            <Button
              variant="outline"
              size="xs"
              onClick={() => {
                onOpenExisting(duplicateItem);
                handleClose();
              }}
            >
              Open Existing
            </Button>
          </div>
        )}
      </div>
    </Dialog>
  );
}
