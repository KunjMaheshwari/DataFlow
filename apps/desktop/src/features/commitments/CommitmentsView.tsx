import { useCallback, useEffect, useState } from "react";
import {
  Archive,
  Bell,
  CalendarClock,
  CheckCircle2,
  Plus,
  RotateCcw,
  Trash2,
  X,
} from "lucide-react";
import { cn } from "@/lib/utils";
import { Button, IconButton } from "@/components/ui/Button";
import { Input, SearchInput, Textarea } from "@/components/ui/Input";
import { Checkbox, Select } from "@/components/ui/Controls";
import { ConfirmDialog, Dialog } from "@/components/ui/Overlay";
import { Badge, Card, PageHeader, Tabs, type BadgeTone } from "@/components/ui/Surface";
import { EmptyState, ErrorState, LoadingState, useToast } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import { useSettings } from "@/features/settings/SettingsProvider";
import { dateInputToUtcIso, formatDateTime } from "@/lib/datetime/format";
import { ReminderQuickDialog } from "@/features/reminders/ReminderQuickDialog";
import { useReminders } from "@/features/reminders/ReminderProvider";
import type {
  CommitmentItem,
  CommitmentOverview,
  CommitmentType,
  EffectiveCommitmentStatus,
  TaskPriority,
} from "@/lib/api/client";

const COMMITMENT_TYPES: Array<{ value: CommitmentType; label: string }> = [
  { value: "BILL_PAYMENT", label: "Bill Payment" },
  { value: "SUBSCRIPTION", label: "Subscription" },
  { value: "INSURANCE", label: "Insurance" },
  { value: "RENEWAL", label: "Renewal" },
  { value: "APPOINTMENT", label: "Appointment" },
  { value: "INTERVIEW", label: "Interview" },
  { value: "FOLLOW_UP", label: "Follow-up" },
  { value: "DOCUMENT_EXPIRY", label: "Document Expiry" },
  { value: "WARRANTY", label: "Warranty" },
  { value: "ASSIGNMENT", label: "Assignment" },
  { value: "OTHER", label: "Other" },
];

const STATUS_TONE: Record<EffectiveCommitmentStatus, BadgeTone> = {
  UPCOMING: "info",
  DUE: "warning",
  OVERDUE: "error",
  COMPLETED: "success",
  CANCELLED: "neutral",
  ARCHIVED: "neutral",
};

export function CommitmentsView() {
  const { apiClient } = useBackendRuntime();
  const { settings } = useSettings();
  const { notify } = useToast();
  const regional = settings.regional;

  const [view, setView] = useState("all");
  const [query, setQuery] = useState("");
  const [typeFilter, setTypeFilter] = useState("");
  const [priorityFilter, setPriorityFilter] = useState("");

  const [items, setItems] = useState<CommitmentItem[]>([]);
  const [overview, setOverview] = useState<CommitmentOverview | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [selected, setSelected] = useState<CommitmentItem | null>(null);
  const [createOpen, setCreateOpen] = useState(false);
  const [reminderOpen, setReminderOpen] = useState(false);
  const { refresh: refreshReminders } = useReminders();
  const [confirmAction, setConfirmAction] = useState<"archive" | "delete" | null>(null);

  // Create form state
  const [title, setTitle] = useState("");
  const [type, setType] = useState<CommitmentType>("BILL_PAYMENT");
  const [priority, setPriority] = useState<TaskPriority>("MEDIUM");
  const [amount, setAmount] = useState("");
  const [currency, setCurrency] = useState("USD");
  const [dueDate, setDueDate] = useState("");
  const [notes, setNotes] = useState("");
  const [createTask, setCreateTask] = useState(false);

  const fetchAll = useCallback(async () => {
    if (!apiClient?.listCommitments || !apiClient?.getCommitmentOverview) return;
    setLoading(true);
    setError(null);
    try {
      const [pageRes, ovRes] = await Promise.all([
        apiClient.listCommitments({
          view,
          type: typeFilter || undefined,
          priority: priorityFilter || undefined,
          q: query.trim() || undefined,
          size: 50,
        }),
        apiClient.getCommitmentOverview(),
      ]);
      setItems(pageRes.items);
      setOverview(ovRes);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load commitments.");
    } finally {
      setLoading(false);
    }
  }, [apiClient, priorityFilter, query, typeFilter, view]);

  useEffect(() => {
    void fetchAll();
  }, [fetchAll]);

  const handleCreate = async (ev: React.FormEvent) => {
    ev.preventDefault();
    if (!apiClient?.createCommitment || !title.trim()) return;
    try {
      const created = await apiClient.createCommitment({
        title: title.trim(),
        commitmentType: type,
        priority,
        amount: amount.trim() ? Number(amount) : null,
        currency: amount.trim() ? currency.trim().toUpperCase() : null,
        dueAt: dateInputToUtcIso(dueDate),
        notes: notes.trim(),
        createAssociatedTask: createTask,
      });
      setCreateOpen(false);
      setTitle("");
      setAmount("");
      setDueDate("");
      setNotes("");
      setCreateTask(false);
      setSelected(created);
      notify({ title: "Commitment created", description: created.title, tone: "success" });
      void fetchAll();
    } catch (err) {
      notify({
        title: "Validation error",
        description: err instanceof Error ? err.message : "Could not create commitment",
        tone: "error",
      });
    }
  };

  const handleConfirmArchiveOrDelete = async () => {
    if (!selected) return;
    try {
      if (confirmAction === "archive" && apiClient?.archiveCommitment) {
        const u = await apiClient.archiveCommitment(selected.id);
        setSelected(u);
        notify({ title: "Commitment archived", tone: "info" });
      } else if (confirmAction === "delete" && apiClient?.deleteCommitment) {
        await apiClient.deleteCommitment(selected.id);
        setSelected(null);
        notify({ title: "Commitment deleted", tone: "info" });
      }
      void fetchAll();
    } catch (err) {
      notify({ title: "Action failed", description: err instanceof Error ? err.message : "Error", tone: "error" });
    }
  };

  return (
    <div className="space-y-5">
      <PageHeader
        title="Commitments"
        description="Track bills, renewals, appointments, interviews, and obligations independently of ordinary tasks."
        badge={<Badge tone="neutral">{overview?.total ?? 0} Active</Badge>}
        actions={
          <Button
            variant="primary"
            size="sm"
            leadingIcon={<Plus size={14} />}
            onClick={() => setCreateOpen(true)}
          >
            New Commitment
          </Button>
        }
      />

      <div className="overflow-x-auto pb-1">
        <Tabs
          activeId={view}
          onChange={setView}
          items={[
            { id: "all", label: "All", badge: String(overview?.total ?? 0) },
            { id: "upcoming", label: "Upcoming", badge: String(overview?.upcoming ?? 0) },
            { id: "due_soon", label: "Due Soon", badge: String(overview?.dueSoon ?? 0) },
            { id: "overdue", label: "Overdue", badge: String(overview?.overdue ?? 0) },
            { id: "completed", label: "Completed", badge: String(overview?.completed ?? 0) },
            { id: "archived", label: "Archived", badge: String(overview?.archived ?? 0) },
          ]}
        />
      </div>

      <div className="flex flex-wrap items-center gap-2.5">
        <div className="flex-1 min-w-[200px]">
          <SearchInput
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            onClear={() => setQuery("")}
            placeholder="Search commitments..."
            aria-label="Search commitments"
          />
        </div>
        <div className="w-[160px]">
          <Select
            aria-label="Filter by commitment type"
            value={typeFilter}
            onChange={(e) => setTypeFilter(e.target.value)}
            options={[{ value: "", label: "All types" }, ...COMMITMENT_TYPES]}
          />
        </div>
        <div className="w-[130px]">
          <Select
            aria-label="Filter by priority"
            value={priorityFilter}
            onChange={(e) => setPriorityFilter(e.target.value)}
            options={[
              { value: "", label: "All priorities" },
              { value: "URGENT", label: "Urgent" },
              { value: "HIGH", label: "High" },
              { value: "MEDIUM", label: "Medium" },
              { value: "LOW", label: "Low" },
            ]}
          />
        </div>
      </div>

      {loading ? (
        <LoadingState label="Loading commitments..." />
      ) : error ? (
        <ErrorState title="Could not load commitments" message={error} onRetry={() => void fetchAll()} />
      ) : items.length === 0 ? (
        <EmptyState
          icon={<CalendarClock size={20} />}
          title="No commitments in this view"
          description="Track bills, appointments, renewals, or convert a reviewed Smart Inbox document into a commitment."
          action={
            <Button variant="primary" size="sm" onClick={() => setCreateOpen(true)}>
              Create Commitment
            </Button>
          }
        />
      ) : (
        <div className={cn("grid gap-5 items-start", selected ? "grid-cols-1 lg:grid-cols-12" : "grid-cols-1")}>
          <div className={selected ? "lg:col-span-6 min-w-0" : "min-w-0"}>
            <Card padding="none" className="divide-y divide-[var(--border-subtle)] overflow-hidden">
              {items.map((item) => {
                const active = selected?.id === item.id;
                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => setSelected(item)}
                    className={cn(
                      "w-full flex items-center justify-between gap-3 px-4 py-3 text-left transition-colors",
                      active ? "bg-[var(--bg-active)]" : "hover:bg-[var(--bg-hover)]"
                    )}
                  >
                    <div className="min-w-0 flex-1">
                      <p className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                        {item.title}
                      </p>
                      <p className="text-[11px] text-[var(--text-muted)] truncate">
                        {item.commitmentType.replace("_", " ")}
                        {item.dueAt ? ` · Due ${formatDateTime(item.dueAt, regional)}` : ""}
                      </p>
                    </div>
                    <div className="flex items-center gap-2 shrink-0">
                      {item.amount != null && (
                        <span className="text-xs font-mono font-medium text-[var(--text-primary)]">
                          {item.currency ?? "USD"} {item.amount.toFixed(2)}
                        </span>
                      )}
                      <Badge tone={STATUS_TONE[item.effectiveStatus]}>{item.effectiveStatus}</Badge>
                    </div>
                  </button>
                );
              })}
            </Card>
          </div>

          {selected && (
            <div className="lg:col-span-6 min-w-0">
              <Card padding="none" className="overflow-hidden">
                <div className="flex items-center justify-between gap-2 px-4 py-3 border-b border-[var(--border-subtle)] bg-[var(--bg-secondary)]/50">
                  <div className="flex items-center gap-2">
                    <span className="text-xs font-semibold text-[var(--text-primary)]">
                      Commitment Details
                    </span>
                    <Badge tone={STATUS_TONE[selected.effectiveStatus]}>
                      {selected.effectiveStatus}
                    </Badge>
                  </div>
                  <div className="flex items-center gap-1">
                    <Button
                      variant="ghost"
                      size="xs"
                      leadingIcon={<Bell size={12} />}
                      onClick={() => setReminderOpen(true)}
                    >
                      Remind
                    </Button>
                    <IconButton label="Close commitment details" size="xs" onClick={() => setSelected(null)}>
                      <X size={15} />
                    </IconButton>
                  </div>
                </div>

                <div className="p-4 space-y-4">
                  <div>
                    <h2 className="text-[15px] font-semibold text-[var(--text-primary)]">
                      {selected.title}
                    </h2>
                    <div className="mt-2 flex flex-wrap gap-1.5">
                      <Badge tone="neutral">{selected.commitmentType.replace("_", " ")}</Badge>
                      <Badge tone="neutral">{selected.priority}</Badge>
                      {selected.amount != null && (
                        <Badge tone="accent">
                          {selected.currency ?? "USD"} {selected.amount.toFixed(2)}
                        </Badge>
                      )}
                      {selected.dueAt && (
                        <Badge tone="neutral">Due: {formatDateTime(selected.dueAt, regional)}</Badge>
                      )}
                      {selected.associatedTaskId && <Badge tone="info">Linked Task</Badge>}
                      {selected.sourceInboxItemId && <Badge tone="info">From Smart Inbox</Badge>}
                    </div>
                    {selected.notes && (
                      <p className="mt-3 text-xs text-[var(--text-secondary)] whitespace-pre-wrap">
                        {selected.notes}
                      </p>
                    )}
                  </div>

                  <div className="pt-3 border-t border-[var(--border-subtle)] flex flex-wrap items-center justify-between gap-2">
                    <Button
                      variant="primary"
                      size="sm"
                      leadingIcon={<CheckCircle2 size={13} />}
                      onClick={async () => {
                        if (!apiClient?.completeCommitment || !apiClient?.reopenCommitment) return;
                        const updated =
                          selected.status === "COMPLETED"
                            ? await apiClient.reopenCommitment(selected.id)
                            : await apiClient.completeCommitment(selected.id);
                        setSelected(updated);
                        void fetchAll();
                      }}
                    >
                      {selected.status === "COMPLETED" ? "Reopen" : "Mark Completed"}
                    </Button>
                    <div className="flex items-center gap-1.5">
                      {selected.status === "ARCHIVED" ? (
                        <Button
                          variant="outline"
                          size="sm"
                          leadingIcon={<RotateCcw size={13} />}
                          onClick={async () => {
                            if (!apiClient?.restoreCommitment) return;
                            const u = await apiClient.restoreCommitment(selected.id);
                            setSelected(u);
                            void fetchAll();
                          }}
                        >
                          Restore
                        </Button>
                      ) : (
                        <Button
                          variant="ghost"
                          size="sm"
                          leadingIcon={<Archive size={13} />}
                          onClick={() => setConfirmAction("archive")}
                        >
                          Archive
                        </Button>
                      )}
                      <Button
                        variant="ghost"
                        size="sm"
                        leadingIcon={<Trash2 size={13} />}
                        onClick={() => setConfirmAction("delete")}
                        className="text-[var(--status-error)]"
                      >
                        Delete
                      </Button>
                    </div>
                  </div>
                </div>
              </Card>
            </div>
          )}
        </div>
      )}

      <Dialog
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        title="New Commitment"
        maxWidthClass="max-w-lg"
        footer={
          <>
            <Button variant="ghost" size="sm" onClick={() => setCreateOpen(false)}>
              Cancel
            </Button>
            <Button
              variant="primary"
              size="sm"
              disabled={!title.trim()}
              onClick={() => void handleCreate({ preventDefault() {} } as React.FormEvent)}
            >
              Create Commitment
            </Button>
          </>
        }
      >
        <form onSubmit={(e) => void handleCreate(e)} className="px-5 py-4 space-y-3.5">
          <div className="space-y-1">
            <label htmlFor="comm-title" className="block text-xs font-medium text-[var(--text-secondary)]">
              Title
            </label>
            <Input
              id="comm-title"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="e.g., Electricity Bill Payment, Dentist Appointment"
            />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <label htmlFor="comm-type" className="block text-xs font-medium text-[var(--text-secondary)]">
                Type
              </label>
              <Select
                id="comm-type"
                value={type}
                onChange={(e) => setType(e.target.value as CommitmentType)}
                options={COMMITMENT_TYPES}
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="comm-priority" className="block text-xs font-medium text-[var(--text-secondary)]">
                Priority
              </label>
              <Select
                id="comm-priority"
                value={priority}
                onChange={(e) => setPriority(e.target.value as TaskPriority)}
                options={[
                  { value: "LOW", label: "Low" },
                  { value: "MEDIUM", label: "Medium" },
                  { value: "HIGH", label: "High" },
                  { value: "URGENT", label: "Urgent" },
                ]}
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="comm-amount" className="block text-xs font-medium text-[var(--text-secondary)]">
                Amount (Optional)
              </label>
              <Input
                id="comm-amount"
                type="number"
                step="0.01"
                min="0"
                value={amount}
                onChange={(e) => setAmount(e.target.value)}
                placeholder="e.g., 85.00"
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="comm-currency" className="block text-xs font-medium text-[var(--text-secondary)]">
                Currency (ISO-4217)
              </label>
              <Input
                id="comm-currency"
                maxLength={3}
                value={currency}
                onChange={(e) => setCurrency(e.target.value.toUpperCase())}
              />
            </div>
          </div>
          <div className="space-y-1">
            <label htmlFor="comm-due" className="block text-xs font-medium text-[var(--text-secondary)]">
              Due Date
            </label>
            <Input
              id="comm-due"
              type="date"
              value={dueDate}
              onChange={(e) => setDueDate(e.target.value)}
            />
          </div>
          <div className="space-y-1">
            <label htmlFor="comm-notes" className="block text-xs font-medium text-[var(--text-secondary)]">
              Notes
            </label>
            <Textarea
              id="comm-notes"
              rows={2}
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              placeholder="Account reference, confirmation code, or notes..."
            />
          </div>
          <Checkbox
            checked={createTask}
            onChange={setCreateTask}
            label="Also create an associated preparation task"
            id="comm-create-task"
          />
        </form>
      </Dialog>

      <ConfirmDialog
        open={confirmAction !== null}
        onClose={() => setConfirmAction(null)}
        onConfirm={() => void handleConfirmArchiveOrDelete()}
        title={confirmAction === "delete" ? "Delete commitment permanently?" : "Archive commitment?"}
        description={
          confirmAction === "delete"
            ? "This permanently removes the commitment. Linked tasks or Inbox items are preserved."
            : "Archived commitments can be restored later from the Archived tab."
        }
        confirmLabel={confirmAction === "delete" ? "Delete Permanently" : "Archive"}
        danger={confirmAction === "delete"}
      />

      {selected && reminderOpen && (
        <ReminderQuickDialog
          open={true}
          onClose={() => setReminderOpen(false)}
          onCreated={() => void refreshReminders()}
          defaultTitle={selected.title}
          sourceType="COMMITMENT"
          sourceEntityId={selected.id}
          anchorIso={selected.dueAt ?? selected.startsAt}
        />
      )}
    </div>
  );
}
