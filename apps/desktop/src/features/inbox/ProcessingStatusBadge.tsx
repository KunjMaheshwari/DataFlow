import { FileImage, FileText, StickyNote } from "lucide-react";
import { Badge, type BadgeTone } from "@/components/ui/Surface";
import type { CaptureType, ProcessingStatus } from "@/lib/api/client";

const STATUS_META: Record<ProcessingStatus, { label: string; tone: BadgeTone }> = {
  RECEIVED: { label: "Received", tone: "info" },
  QUEUED: { label: "Queued", tone: "info" },
  PROCESSING: { label: "Processing", tone: "accent" },
  READY_FOR_REVIEW: { label: "Ready for Review", tone: "success" },
  NEEDS_OCR: { label: "Needs Local OCR", tone: "warning" },
  FAILED: { label: "Failed", tone: "error" },
  ARCHIVED: { label: "Archived", tone: "neutral" },
};

export function ProcessingStatusBadge({
  status,
  reviewed,
}: {
  status: ProcessingStatus;
  reviewed?: boolean;
}) {
  if (status === "READY_FOR_REVIEW" && reviewed) {
    return <Badge tone="neutral">Reviewed</Badge>;
  }
  const meta = STATUS_META[status] ?? { label: status, tone: "neutral" as const };
  return <Badge tone={meta.tone}>{meta.label}</Badge>;
}

export function CaptureTypeIcon({ type, size = 15 }: { type: CaptureType; size?: number }) {
  if (type === "TEXT") return <StickyNote size={size} className="text-[var(--accent)] shrink-0" />;
  if (type === "PDF") return <FileText size={size} className="text-[var(--status-error)] shrink-0" />;
  return <FileImage size={size} className="text-[var(--status-info)] shrink-0" />;
}

export function formatFileSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}
