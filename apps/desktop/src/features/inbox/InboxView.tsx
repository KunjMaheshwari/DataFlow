import { useCallback, useEffect, useState } from "react";
import {
  FileUp,
  Inbox,
  LayoutGrid,
  List,
  Plus,
} from "lucide-react";
import { cn } from "@/lib/utils";
import { Button, IconButton } from "@/components/ui/Button";
import { SearchInput } from "@/components/ui/Input";
import { Select } from "@/components/ui/Controls";
import { Badge, Card, PageHeader } from "@/components/ui/Surface";
import { EmptyState, ErrorState, LoadingState } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import { DocumentImportDialog } from "@/features/inbox/DocumentImportDialog";
import { InboxDetailPanel } from "@/features/inbox/InboxDetailPanel";
import {
  CaptureTypeIcon,
  formatFileSize,
  ProcessingStatusBadge,
} from "@/features/inbox/ProcessingStatusBadge";
import type {
  CaptureType,
  InboxDiagnostics,
  InboxItem,
  InboxOverview,
  ProcessingStatus,
} from "@/lib/api/client";

interface InboxViewProps {
  onOpenQuickCapture: () => void;
}

export function InboxView({ onOpenQuickCapture }: InboxViewProps) {
  const { apiClient } = useBackendRuntime();

  const [items, setItems] = useState<InboxItem[]>([]);
  const [overview, setOverview] = useState<InboxOverview | null>(null);
  const [diagnostics, setDiagnostics] = useState<InboxDiagnostics | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [query, setQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState<string>("ACTIVE");
  const [typeFilter, setTypeFilter] = useState<string>("ALL");
  const [sortDir, setSortDir] = useState<"desc" | "asc">("desc");
  const [viewMode, setViewMode] = useState<"list" | "grid">("list");

  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [importOpen, setImportOpen] = useState(false);

  const fetchInbox = useCallback(
    async (silent = false) => {
      if (!apiClient?.listInbox || !apiClient?.getInboxOverview) return;
      if (!silent) setLoading(true);
      setError(null);
      try {
        const [pageRes, overviewRes, diagRes] = await Promise.all([
          apiClient.listInbox({
            status:
              statusFilter !== "ACTIVE" && statusFilter !== "ALL"
                ? (statusFilter as ProcessingStatus)
                : undefined,
            captureType: typeFilter !== "ALL" ? (typeFilter as CaptureType) : undefined,
            q: query.trim() || undefined,
            includeArchived: statusFilter === "ALL" || statusFilter === "ARCHIVED",
            sortBy: "capturedAt",
            direction: sortDir,
            size: 50,
          }),
          apiClient.getInboxOverview(),
          apiClient.getInboxDiagnostics ? apiClient.getInboxDiagnostics() : Promise.resolve(null),
        ]);
        setItems(pageRes.items);
        setOverview(overviewRes);
        if (diagRes) setDiagnostics(diagRes);
      } catch (err) {
        setError(err instanceof Error ? err.message : "Failed to load Smart Inbox.");
      } finally {
        if (!silent) setLoading(false);
      }
    },
    [apiClient, query, sortDir, statusFilter, typeFilter]
  );

  useEffect(() => {
    void fetchInbox();
  }, [fetchInbox]);

  // Listen for captures triggered from global Quick Capture dialog
  useEffect(() => {
    const onUpdated = () => void fetchInbox(true);
    window.addEventListener("dayflow:inbox-updated", onUpdated);
    return () => window.removeEventListener("dayflow:inbox-updated", onUpdated);
  }, [fetchInbox]);

  // Auto-poll while any item is QUEUED or PROCESSING
  const hasInFlight = items.some(
    (i) => i.processingStatus === "QUEUED" || i.processingStatus === "PROCESSING"
  );
  useEffect(() => {
    if (!hasInFlight) return;
    const timer = setInterval(() => void fetchInbox(true), 1500);
    return () => clearInterval(timer);
  }, [fetchInbox, hasInFlight]);

  const selectedItem = items.find((i) => i.id === selectedId) ?? null;

  const overviewCards = [
    { label: "Total", value: overview?.total ?? 0 },
    { label: "Awaiting Review", value: overview?.awaitingReview ?? 0 },
    { label: "Processing", value: overview?.processing ?? 0 },
    { label: "Processed", value: overview?.processed ?? 0 },
    { label: "Failed / OCR", value: (overview?.failed ?? 0) + (overview?.needsOcr ?? 0) },
    { label: "Archived", value: overview?.archived ?? 0 },
  ];

  return (
    <div className="space-y-5">
      <PageHeader
        title="Smart Inbox"
        description="Capture notes, PDFs, and images locally. Extract and review content offline before taking action."
        badge={<Badge tone="success">100% Local</Badge>}
        actions={
          <>
            <Button
              variant="outline"
              size="sm"
              leadingIcon={<FileUp size={14} />}
              onClick={() => setImportOpen(true)}
            >
              Import PDF / Image
            </Button>
            <Button
              variant="primary"
              size="sm"
              leadingIcon={<Plus size={14} />}
              onClick={onOpenQuickCapture}
            >
              Capture Text
            </Button>
          </>
        }
      />

      {/* Real DB-Backed Overview Strip */}
      <section aria-label="Inbox overview" className="grid grid-cols-3 lg:grid-cols-6 gap-2.5">
        {overviewCards.map((stat) => (
          <Card key={stat.label} padding="sm" className="space-y-1">
            <p className="text-[11px] font-medium text-[var(--text-muted)] truncate">
              {stat.label}
            </p>
            <p className="text-[20px] font-semibold tabular-nums text-[var(--text-primary)] leading-none">
              {stat.value}
            </p>
          </Card>
        ))}
      </section>

      {/* Toolbar: Search, Filters, Sort, View Toggle */}
      <div className="flex flex-wrap items-center gap-2.5">
        <div className="flex-1 min-w-[200px]">
          <SearchInput
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            onClear={() => setQuery("")}
            placeholder="Search by title or original filename..."
            aria-label="Search inbox"
          />
        </div>
        <div className="w-[155px]">
          <Select
            aria-label="Filter by status"
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            options={[
              { value: "ACTIVE", label: "Active items" },
              { value: "READY_FOR_REVIEW", label: "Ready for Review" },
              { value: "PROCESSING", label: "Processing" },
              { value: "NEEDS_OCR", label: "Needs OCR" },
              { value: "FAILED", label: "Failed" },
              { value: "ARCHIVED", label: "Archived" },
              { value: "ALL", label: "All statuses" },
            ]}
          />
        </div>
        <div className="w-[130px]">
          <Select
            aria-label="Filter by capture type"
            value={typeFilter}
            onChange={(e) => setTypeFilter(e.target.value)}
            options={[
              { value: "ALL", label: "All types" },
              { value: "TEXT", label: "Text" },
              { value: "PDF", label: "PDF" },
              { value: "PNG", label: "PNG" },
              { value: "JPEG", label: "JPEG" },
            ]}
          />
        </div>
        <div className="w-[130px]">
          <Select
            aria-label="Sort order"
            value={sortDir}
            onChange={(e) => setSortDir(e.target.value as "desc" | "asc")}
            options={[
              { value: "desc", label: "Newest first" },
              { value: "asc", label: "Oldest first" },
            ]}
          />
        </div>
        <div className="inline-flex items-center gap-1 p-0.5 rounded-[var(--radius-md)] border border-[var(--border-default)] bg-[var(--bg-secondary)]">
          <IconButton
            label="List view"
            size="xs"
            variant={viewMode === "list" ? "secondary" : "ghost"}
            onClick={() => setViewMode("list")}
          >
            <List size={14} />
          </IconButton>
          <IconButton
            label="Grid view"
            size="xs"
            variant={viewMode === "grid" ? "secondary" : "ghost"}
            onClick={() => setViewMode("grid")}
          >
            <LayoutGrid size={14} />
          </IconButton>
        </div>
      </div>

      {/* Main Content: List/Grid + Optional Detail Panel */}
      {loading ? (
        <LoadingState label="Loading Smart Inbox..." />
      ) : error ? (
        <ErrorState title="Could not load Smart Inbox" message={error} onRetry={() => void fetchInbox()} />
      ) : items.length === 0 ? (
        <EmptyState
          icon={<Inbox size={20} />}
          title="Your Smart Inbox is empty"
          description="Capture a quick note or import a local PDF, PNG, or JPEG document to extract and review it completely offline."
          action={
            <div className="flex items-center gap-2">
              <Button variant="outline" size="sm" onClick={() => setImportOpen(true)}>
                Import PDF / Image
              </Button>
              <Button variant="primary" size="sm" onClick={onOpenQuickCapture}>
                Capture Text
              </Button>
            </div>
          }
        />
      ) : (
        <div className={cn("grid gap-5 items-start", selectedItem ? "grid-cols-1 lg:grid-cols-12" : "grid-cols-1")}>
          <div className={selectedItem ? "lg:col-span-6 min-w-0" : "min-w-0"}>
            {viewMode === "list" ? (
              <Card padding="none" className="divide-y divide-[var(--border-subtle)] overflow-hidden">
                {items.map((item) => {
                  const active = item.id === selectedId;
                  return (
                    <button
                      key={item.id}
                      type="button"
                      onClick={() => setSelectedId(item.id)}
                      className={cn(
                        "w-full flex items-center gap-3 px-4 py-3 text-left transition-colors",
                        active ? "bg-[var(--bg-active)]" : "hover:bg-[var(--bg-hover)]"
                      )}
                    >
                      <CaptureTypeIcon type={item.captureType} />
                      <div className="flex-1 min-w-0">
                        <p className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                          {item.title}
                        </p>
                        <p className="text-[11px] text-[var(--text-muted)] truncate">
                          {item.captureType}
                          {item.fileSizeBytes > 0 ? ` · ${formatFileSize(item.fileSizeBytes)}` : ""}
                          {item.extractedTextLength > 0
                            ? ` · ${item.extractedTextLength} chars extracted`
                            : ""}
                        </p>
                      </div>
                      <ProcessingStatusBadge
                        status={item.processingStatus}
                        reviewed={Boolean(item.reviewedAt)}
                      />
                    </button>
                  );
                })}
              </Card>
            ) : (
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                {items.map((item) => {
                  const active = item.id === selectedId;
                  return (
                    <Card
                      key={item.id}
                      interactive
                      padding="sm"
                      onClick={() => setSelectedId(item.id)}
                      className={cn(
                        "cursor-pointer space-y-2.5",
                        active && "border-[var(--accent)]"
                      )}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <CaptureTypeIcon type={item.captureType} />
                        <ProcessingStatusBadge
                          status={item.processingStatus}
                          reviewed={Boolean(item.reviewedAt)}
                        />
                      </div>
                      <div className="min-w-0">
                        <p className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                          {item.title}
                        </p>
                        <p className="text-[11px] text-[var(--text-muted)] mt-0.5 line-clamp-2">
                          {item.extractedText || item.extractionErrorMessage || "Processing..."}
                        </p>
                      </div>
                    </Card>
                  );
                })}
              </div>
            )}
          </div>

          {selectedItem && (
            <div className="lg:col-span-6 min-w-0">
              <InboxDetailPanel
                item={selectedItem}
                onClose={() => setSelectedId(null)}
                onUpdated={(updated) => {
                  setItems((prev) => prev.map((x) => (x.id === updated.id ? updated : x)));
                  void fetchInbox(true);
                }}
                onDeleted={(deletedId) => {
                  setItems((prev) => prev.filter((x) => x.id !== deletedId));
                  setSelectedId(null);
                  void fetchInbox(true);
                }}
              />
            </div>
          )}
        </div>
      )}

      <DocumentImportDialog
        open={importOpen}
        diagnostics={diagnostics}
        onClose={() => setImportOpen(false)}
        onImported={(created) => {
          setSelectedId(created.id);
          void fetchInbox(true);
        }}
        onOpenExisting={(existing) => {
          setSelectedId(existing.id);
        }}
      />
    </div>
  );
}
