import { useCallback, useEffect, useState } from "react";
import {
  Archive,
  Bell,
  CheckCircle2,
  CheckSquare,
  ChevronDown,
  ChevronRight,
  GitBranch,
  Plus,
  Repeat,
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
  RecurrenceFrequency,
  TaskCategory,
  TaskDetails,
  TaskItem,
  TaskOverview,
  TaskPriority,
  TaskStatus,
  TaskTag,
} from "@/lib/api/client";

const PRIORITY_TONE: Record<TaskPriority, BadgeTone> = {
  LOW: "neutral",
  MEDIUM: "info",
  HIGH: "warning",
  URGENT: "error",
};

const STATUS_TONE: Record<TaskStatus, BadgeTone> = {
  TODO: "neutral",
  IN_PROGRESS: "accent",
  BLOCKED: "warning",
  COMPLETED: "success",
  CANCELLED: "neutral",
};

export function TasksView() {
  const { apiClient } = useBackendRuntime();
  const { settings } = useSettings();
  const { notify } = useToast();
  const regional = settings.regional;

  const [view, setView] = useState("all");
  const [query, setQuery] = useState("");
  const [priorityFilter, setPriorityFilter] = useState("");
  const [categoryFilter, setCategoryFilter] = useState("");
  const [tagFilter, setTagFilter] = useState("");
  const [sortBy, setSortBy] = useState("createdAt");

  const [tasks, setTasks] = useState<TaskItem[]>([]);
  const [overview, setOverview] = useState<TaskOverview | null>(null);
  const [categories, setCategories] = useState<TaskCategory[]>([]);
  const [tags, setTags] = useState<TaskTag[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [selectedDetails, setSelectedDetails] = useState<TaskDetails | null>(null);
  const [createOpen, setCreateOpen] = useState(false);
  const [reminderOpen, setReminderOpen] = useState(false);
  const { refresh: refreshReminders } = useReminders();
  const [confirmAction, setConfirmAction] = useState<"archive" | "delete" | null>(null);

  // Create form state (progressive disclosure for advanced fields)
  const [newTitle, setNewTitle] = useState("");
  const [newDesc, setNewDesc] = useState("");
  const [newPriority, setNewPriority] = useState<TaskPriority>("MEDIUM");
  const [newDue, setNewDue] = useState("");
  const [showAdvanced, setShowAdvanced] = useState(false);
  const [newDuration, setNewDuration] = useState("");
  const [newCategoryId, setNewCategoryId] = useState("");
  const [newRecurrence, setNewRecurrence] = useState<"" | RecurrenceFrequency>("");
  const [newRecInterval, setNewRecInterval] = useState("1");

  // Subtask & dependency quick inputs
  const [subtaskTitle, setSubtaskTitle] = useState("");
  const [depTaskId, setDepTaskId] = useState("");
  const [newCatName, setNewCatName] = useState("");
  const [newTagName, setNewTagName] = useState("");

  const fetchAll = useCallback(async () => {
    if (!apiClient?.listTasks || !apiClient?.getTaskOverview) return;
    setLoading(true);
    setError(null);
    try {
      const [pageRes, ovRes, catsRes, tagsRes] = await Promise.all([
        apiClient.listTasks({
          view,
          priority: priorityFilter || undefined,
          categoryId: categoryFilter || undefined,
          tagId: tagFilter || undefined,
          q: query.trim() || undefined,
          timezone: regional.timezone,
          sortBy,
          direction: sortBy === "dueAt" ? "asc" : "desc",
          size: 50,
        }),
        apiClient.getTaskOverview(regional.timezone),
        apiClient.listTaskCategories ? apiClient.listTaskCategories() : Promise.resolve([]),
        apiClient.listTaskTags ? apiClient.listTaskTags() : Promise.resolve([]),
      ]);
      setTasks(pageRes.items);
      setOverview(ovRes);
      setCategories(catsRes);
      setTags(tagsRes);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load tasks.");
    } finally {
      setLoading(false);
    }
  }, [apiClient, categoryFilter, priorityFilter, query, regional.timezone, sortBy, tagFilter, view]);

  useEffect(() => {
    void fetchAll();
  }, [fetchAll]);

  const openDetails = async (id: string) => {
    if (!apiClient?.getTaskDetails) return;
    try {
      const det = await apiClient.getTaskDetails(id);
      setSelectedDetails(det);
    } catch (err) {
      notify({
        title: "Could not load task",
        description: err instanceof Error ? err.message : "Unexpected error",
        tone: "error",
      });
    }
  };

  const handleCreateTask = async (ev: React.FormEvent) => {
    ev.preventDefault();
    if (!apiClient?.createTask || !newTitle.trim()) return;
    try {
      const created = await apiClient.createTask({
        title: newTitle.trim(),
        description: newDesc.trim(),
        priority: newPriority,
        dueAt: dateInputToUtcIso(newDue),
        estimatedDurationMinutes: newDuration ? Number(newDuration) : null,
        categoryId: newCategoryId || null,
        recurrence: newRecurrence
          ? {
              frequency: newRecurrence,
              intervalValue: Math.max(1, Number(newRecInterval) || 1),
              timezone: regional.timezone,
            }
          : null,
      });
      setCreateOpen(false);
      setNewTitle("");
      setNewDesc("");
      setNewDue("");
      setNewDuration("");
      setNewCategoryId("");
      setNewRecurrence("");
      setShowAdvanced(false);
      setSelectedDetails(created);
      notify({ title: "Task created", description: created.task.title, tone: "success" });
      void fetchAll();
    } catch (err) {
      notify({
        title: "Could not create task",
        description: err instanceof Error ? err.message : "Validation failed",
        tone: "error",
      });
    }
  };

  const handleCompleteToggle = async (task: TaskItem) => {
    if (!apiClient?.completeTask || !apiClient?.reopenTask) return;
    try {
      if (task.status === "COMPLETED") {
        const reopened = await apiClient.reopenTask(task.id);
        if (selectedDetails?.task.id === task.id) setSelectedDetails(reopened);
        notify({ title: "Task reopened", tone: "info" });
      } else {
        const res = await apiClient.completeTask(task.id);
        if (selectedDetails?.task.id === task.id) {
          await openDetails(task.id);
        }
        notify({
          title: "Task completed",
          description: res.nextOccurrence
            ? "Next recurring occurrence scheduled automatically."
            : undefined,
          tone: "success",
        });
      }
      void fetchAll();
    } catch (err) {
      notify({
        title: "Status update failed",
        description: err instanceof Error ? err.message : "Blocked by prerequisites",
        tone: "error",
      });
    }
  };

  const handleAddSubtask = async (ev: React.FormEvent) => {
    ev.preventDefault();
    if (!selectedDetails || !apiClient?.createSubtask || !subtaskTitle.trim()) return;
    try {
      await apiClient.createSubtask(selectedDetails.task.id, { title: subtaskTitle.trim() });
      setSubtaskTitle("");
      await openDetails(selectedDetails.task.id);
    } catch (err) {
      notify({
        title: "Could not add subtask",
        description: err instanceof Error ? err.message : "Failed",
        tone: "error",
      });
    }
  };

  const handleAddDependency = async () => {
    if (!selectedDetails || !apiClient?.addTaskDependency || !depTaskId) return;
    try {
      const updated = await apiClient.addTaskDependency(selectedDetails.task.id, depTaskId);
      setSelectedDetails(updated);
      setDepTaskId("");
      void fetchAll();
      notify({ title: "Prerequisite added", tone: "info" });
    } catch (err) {
      notify({
        title: "Dependency rejected",
        description: err instanceof Error ? err.message : "Cycle or invalid dependency",
        tone: "error",
      });
    }
  };

  const handleConfirmArchiveOrDelete = async () => {
    if (!selectedDetails) return;
    const id = selectedDetails.task.id;
    try {
      if (confirmAction === "archive" && apiClient?.archiveTask) {
        const updated = await apiClient.archiveTask(id);
        setSelectedDetails(updated);
        notify({ title: "Task archived", tone: "info" });
      } else if (confirmAction === "delete" && apiClient?.deleteTask) {
        await apiClient.deleteTask(id);
        setSelectedDetails(null);
        notify({ title: "Task deleted", tone: "info" });
      }
      void fetchAll();
    } catch (err) {
      notify({
        title: "Action blocked",
        description: err instanceof Error ? err.message : "Could not complete action.",
        tone: "error",
      });
    }
  };

  const handleCreateCategory = async () => {
    if (!apiClient?.createTaskCategory || !newCatName.trim()) return;
    try {
      await apiClient.createTaskCategory(newCatName.trim());
      setNewCatName("");
      void fetchAll();
    } catch (err) {
      notify({ title: "Category error", description: err instanceof Error ? err.message : "Duplicate", tone: "error" });
    }
  };

  const handleCreateTag = async () => {
    if (!apiClient?.createTaskTag || !newTagName.trim()) return;
    try {
      await apiClient.createTaskTag(newTagName.trim());
      setNewTagName("");
      void fetchAll();
    } catch (err) {
      notify({ title: "Tag error", description: err instanceof Error ? err.message : "Duplicate", tone: "error" });
    }
  };

  return (
    <div className="space-y-5">
      <PageHeader
        title="Tasks"
        description="Actionable work with subtasks, dependencies, recurrence, categories, and tags."
        badge={<Badge tone="neutral">{overview?.allActive ?? 0} Active</Badge>}
        actions={
          <Button
            variant="primary"
            size="sm"
            leadingIcon={<Plus size={14} />}
            onClick={() => setCreateOpen(true)}
          >
            New Task
          </Button>
        }
      />

      {/* Real DB-Backed View Tabs */}
      <div className="overflow-x-auto pb-1">
        <Tabs
          activeId={view}
          onChange={setView}
          items={[
            { id: "all", label: "All", badge: String(overview?.allActive ?? 0) },
            { id: "today", label: "Today", badge: String(overview?.today ?? 0) },
            { id: "upcoming", label: "Upcoming", badge: String(overview?.upcoming ?? 0) },
            { id: "overdue", label: "Overdue", badge: String(overview?.overdue ?? 0) },
            { id: "in_progress", label: "In Progress", badge: String(overview?.inProgress ?? 0) },
            { id: "completed", label: "Completed", badge: String(overview?.completed ?? 0) },
            { id: "archived", label: "Archived", badge: String(overview?.archived ?? 0) },
          ]}
        />
      </div>

      {/* Filters & Search */}
      <div className="flex flex-wrap items-center gap-2.5">
        <div className="flex-1 min-w-[200px]">
          <SearchInput
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            onClear={() => setQuery("")}
            placeholder="Search tasks..."
            aria-label="Search tasks"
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
        <div className="w-[140px]">
          <Select
            aria-label="Filter by category"
            value={categoryFilter}
            onChange={(e) => setCategoryFilter(e.target.value)}
            options={[
              { value: "", label: "All categories" },
              ...categories.map((c) => ({ value: c.id, label: c.name })),
            ]}
          />
        </div>
        <div className="w-[130px]">
          <Select
            aria-label="Filter by tag"
            value={tagFilter}
            onChange={(e) => setTagFilter(e.target.value)}
            options={[
              { value: "", label: "All tags" },
              ...tags.map((t) => ({ value: t.id, label: `#${t.name}` })),
            ]}
          />
        </div>
        <div className="w-[135px]">
          <Select
            aria-label="Sort tasks"
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value)}
            options={[
              { value: "createdAt", label: "Newest" },
              { value: "dueAt", label: "Due date" },
              { value: "priority", label: "Priority" },
              { value: "title", label: "Title" },
            ]}
          />
        </div>
      </div>

      {/* Main List + Detail Split */}
      {loading ? (
        <LoadingState label="Loading tasks..." />
      ) : error ? (
        <ErrorState title="Could not load tasks" message={error} onRetry={() => void fetchAll()} />
      ) : tasks.length === 0 ? (
        <EmptyState
          icon={<CheckSquare size={20} />}
          title="No tasks in this view"
          description="Create a task or convert an item from your Smart Inbox to get started."
          action={
            <Button variant="primary" size="sm" onClick={() => setCreateOpen(true)}>
              Create Task
            </Button>
          }
        />
      ) : (
        <div className={cn("grid gap-5 items-start", selectedDetails ? "grid-cols-1 lg:grid-cols-12" : "grid-cols-1")}>
          <div className={selectedDetails ? "lg:col-span-6 min-w-0" : "min-w-0"}>
            <Card padding="none" className="divide-y divide-[var(--border-subtle)] overflow-hidden">
              {tasks.map((task) => {
                const active = selectedDetails?.task.id === task.id;
                return (
                  <div
                    key={task.id}
                    className={cn(
                      "flex items-center gap-3 px-4 py-3 transition-colors",
                      active ? "bg-[var(--bg-active)]" : "hover:bg-[var(--bg-hover)]"
                    )}
                  >
                    <Checkbox
                      checked={task.status === "COMPLETED"}
                      onChange={() => void handleCompleteToggle(task)}
                      id={`task-chk-${task.id}`}
                    />
                    <button
                      type="button"
                      onClick={() => void openDetails(task.id)}
                      className="flex-1 min-w-0 text-left"
                    >
                      <p
                        className={cn(
                          "text-[13px] font-medium truncate",
                          task.status === "COMPLETED"
                            ? "line-through text-[var(--text-muted)]"
                            : "text-[var(--text-primary)]"
                        )}
                      >
                        {task.title}
                      </p>
                      <p className="text-[11px] text-[var(--text-muted)] truncate">
                        {task.dueAt ? `Due ${formatDateTime(task.dueAt, regional)}` : "No due date"}
                      </p>
                    </button>
                    <div className="flex items-center gap-1.5 shrink-0">
                      <Badge tone={PRIORITY_TONE[task.priority]}>{task.priority}</Badge>
                      <Badge tone={STATUS_TONE[task.status]}>{task.status.replace("_", " ")}</Badge>
                    </div>
                  </div>
                );
              })}
            </Card>
          </div>

          {selectedDetails && (
            <div className="lg:col-span-6 min-w-0">
              <Card padding="none" className="overflow-hidden">
                <div className="flex items-center justify-between gap-2 px-4 py-3 border-b border-[var(--border-subtle)] bg-[var(--bg-secondary)]/50">
                  <div className="flex items-center gap-2 min-w-0">
                    <span className="text-xs font-semibold text-[var(--text-primary)]">Task Details</span>
                    <Badge tone={STATUS_TONE[selectedDetails.task.status]}>
                      {selectedDetails.task.status}
                    </Badge>
                    <Badge tone={PRIORITY_TONE[selectedDetails.task.priority]}>
                      {selectedDetails.task.priority}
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
                    <IconButton label="Close task details" size="xs" onClick={() => setSelectedDetails(null)}>
                      <X size={15} />
                    </IconButton>
                  </div>
                </div>

                <div className="p-4 space-y-4 max-h-[70vh] overflow-y-auto">
                  <div>
                    <h2 className="text-[15px] font-semibold text-[var(--text-primary)]">
                      {selectedDetails.task.title}
                    </h2>
                    {selectedDetails.task.description && (
                      <p className="mt-1 text-xs text-[var(--text-secondary)] whitespace-pre-wrap">
                        {selectedDetails.task.description}
                      </p>
                    )}
                    <div className="mt-2 flex flex-wrap gap-1.5">
                      {selectedDetails.task.dueAt && (
                        <Badge tone="neutral">
                          Due: {formatDateTime(selectedDetails.task.dueAt, regional)}
                        </Badge>
                      )}
                      {selectedDetails.recurrence && (
                        <Badge tone="accent">
                          <Repeat size={11} />
                          Every {selectedDetails.recurrence.intervalValue}{" "}
                          {selectedDetails.recurrence.frequency.toLowerCase()}
                        </Badge>
                      )}
                      {selectedDetails.task.sourceInboxItemId && (
                        <Badge tone="info">From Smart Inbox</Badge>
                      )}
                    </div>
                  </div>

                  {/* Subtasks */}
                  <div className="space-y-2 pt-3 border-t border-[var(--border-subtle)]">
                    <div className="flex items-center justify-between text-xs">
                      <span className="font-semibold text-[var(--text-primary)]">Subtasks</span>
                      <span className="font-mono text-[var(--text-muted)]">
                        {selectedDetails.subtaskProgress.completed}/{selectedDetails.subtaskProgress.total}
                      </span>
                    </div>
                    {selectedDetails.subtasks.map((st) => (
                      <div key={st.id} className="flex items-center justify-between gap-2 text-xs">
                        <Checkbox
                          checked={st.status === "COMPLETED"}
                          onChange={() => void handleCompleteToggle(st)}
                          label={st.title}
                        />
                        <IconButton
                          label="Delete subtask"
                          size="xs"
                          onClick={async () => {
                            if (!apiClient?.deleteSubtask) return;
                            await apiClient.deleteSubtask(selectedDetails.task.id, st.id);
                            await openDetails(selectedDetails.task.id);
                          }}
                        >
                          <Trash2 size={12} />
                        </IconButton>
                      </div>
                    ))}
                    <form onSubmit={(e) => void handleAddSubtask(e)} className="flex gap-2">
                      <Input
                        value={subtaskTitle}
                        onChange={(e) => setSubtaskTitle(e.target.value)}
                        placeholder="Add subtask..."
                        aria-label="New subtask title"
                      />
                      <Button type="submit" variant="outline" size="sm" disabled={!subtaskTitle.trim()}>
                        Add
                      </Button>
                    </form>
                  </div>

                  {/* Dependencies */}
                  <div className="space-y-2 pt-3 border-t border-[var(--border-subtle)]">
                    <div className="flex items-center gap-1.5 text-xs font-semibold text-[var(--text-primary)]">
                      <GitBranch size={13} />
                      <span>Prerequisites</span>
                    </div>
                    {selectedDetails.prerequisites.map((pr) => (
                      <div key={pr.id} className="flex items-center justify-between gap-2 text-xs">
                        <span className="truncate text-[var(--text-secondary)]">
                          {pr.title} ({pr.status})
                        </span>
                        <Button
                          variant="ghost"
                          size="xs"
                          onClick={async () => {
                            if (!apiClient?.removeTaskDependency) return;
                            const u = await apiClient.removeTaskDependency(selectedDetails.task.id, pr.id);
                            setSelectedDetails(u);
                            void fetchAll();
                          }}
                        >
                          Remove
                        </Button>
                      </div>
                    ))}
                    <div className="flex gap-2">
                      <Select
                        aria-label="Select prerequisite task"
                        value={depTaskId}
                        onChange={(e) => setDepTaskId(e.target.value)}
                        options={[
                          { value: "", label: "Add prerequisite..." },
                          ...tasks
                            .filter((t) => t.id !== selectedDetails.task.id)
                            .map((t) => ({ value: t.id, label: t.title })),
                        ]}
                      />
                      <Button variant="outline" size="sm" disabled={!depTaskId} onClick={() => void handleAddDependency()}>
                        Link
                      </Button>
                    </div>
                  </div>

                  {/* Actions */}
                  <div className="pt-3 border-t border-[var(--border-subtle)] flex flex-wrap items-center justify-between gap-2">
                    <Button
                      variant="primary"
                      size="sm"
                      leadingIcon={<CheckCircle2 size={13} />}
                      onClick={() => void handleCompleteToggle(selectedDetails.task)}
                    >
                      {selectedDetails.task.status === "COMPLETED" ? "Reopen" : "Complete"}
                    </Button>
                    <div className="flex items-center gap-1.5">
                      {selectedDetails.task.archivedAt ? (
                        <Button
                          variant="outline"
                          size="sm"
                          leadingIcon={<RotateCcw size={13} />}
                          onClick={async () => {
                            if (!apiClient?.restoreTask) return;
                            const u = await apiClient.restoreTask(selectedDetails.task.id);
                            setSelectedDetails(u);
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

      {/* Compact Category & Tag Quick-Create Row */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-3 pt-2">
        <Card padding="sm" className="flex items-center gap-2">
          <Input
            value={newCatName}
            onChange={(e) => setNewCatName(e.target.value)}
            placeholder="New category (e.g., Work, Finance)..."
            aria-label="New category name"
          />
          <Button variant="outline" size="sm" disabled={!newCatName.trim()} onClick={() => void handleCreateCategory()}>
            Add Category
          </Button>
        </Card>
        <Card padding="sm" className="flex items-center gap-2">
          <Input
            value={newTagName}
            onChange={(e) => setNewTagName(e.target.value)}
            placeholder="New tag (e.g., urgent, interview)..."
            aria-label="New tag name"
          />
          <Button variant="outline" size="sm" disabled={!newTagName.trim()} onClick={() => void handleCreateTag()}>
            Add Tag
          </Button>
        </Card>
      </div>

      {/* Create Task Dialog (Progressive Disclosure) */}
      <Dialog
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        title="New Task"
        maxWidthClass="max-w-lg"
        footer={
          <>
            <Button variant="ghost" size="sm" onClick={() => setCreateOpen(false)}>
              Cancel
            </Button>
            <Button
              variant="primary"
              size="sm"
              disabled={!newTitle.trim()}
              onClick={() => void handleCreateTask({ preventDefault() {} } as React.FormEvent)}
            >
              Create Task
            </Button>
          </>
        }
      >
        <form onSubmit={(e) => void handleCreateTask(e)} className="px-5 py-4 space-y-3.5">
          <div className="space-y-1">
            <label htmlFor="new-task-title" className="block text-xs font-medium text-[var(--text-secondary)]">
              Title
            </label>
            <Input
              id="new-task-title"
              value={newTitle}
              onChange={(e) => setNewTitle(e.target.value)}
              placeholder="e.g., Prepare for technical interview"
            />
          </div>
          <div className="space-y-1">
            <label htmlFor="new-task-desc" className="block text-xs font-medium text-[var(--text-secondary)]">
              Description
            </label>
            <Textarea
              id="new-task-desc"
              rows={3}
              value={newDesc}
              onChange={(e) => setNewDesc(e.target.value)}
              placeholder="Optional context or notes..."
            />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <label htmlFor="new-task-priority" className="block text-xs font-medium text-[var(--text-secondary)]">
                Priority
              </label>
              <Select
                id="new-task-priority"
                value={newPriority}
                onChange={(e) => setNewPriority(e.target.value as TaskPriority)}
                options={[
                  { value: "LOW", label: "Low" },
                  { value: "MEDIUM", label: "Medium" },
                  { value: "HIGH", label: "High" },
                  { value: "URGENT", label: "Urgent" },
                ]}
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="new-task-due" className="block text-xs font-medium text-[var(--text-secondary)]">
                Due Date
              </label>
              <Input
                id="new-task-due"
                type="date"
                value={newDue}
                onChange={(e) => setNewDue(e.target.value)}
              />
            </div>
          </div>

          <button
            type="button"
            onClick={() => setShowAdvanced((s) => !s)}
            className="inline-flex items-center gap-1 text-xs font-medium text-[var(--accent)]"
          >
            {showAdvanced ? <ChevronDown size={13} /> : <ChevronRight size={13} />}
            Advanced options (duration, category, recurrence)
          </button>

          {showAdvanced && (
            <div className="grid grid-cols-2 gap-3 pt-1">
              <div className="space-y-1">
                <label htmlFor="new-task-dur" className="block text-xs text-[var(--text-secondary)]">
                  Est. Duration (min)
                </label>
                <Input
                  id="new-task-dur"
                  type="number"
                  min={1}
                  value={newDuration}
                  onChange={(e) => setNewDuration(e.target.value)}
                />
              </div>
              <div className="space-y-1">
                <label htmlFor="new-task-cat" className="block text-xs text-[var(--text-secondary)]">
                  Category
                </label>
                <Select
                  id="new-task-cat"
                  value={newCategoryId}
                  onChange={(e) => setNewCategoryId(e.target.value)}
                  options={[
                    { value: "", label: "None" },
                    ...categories.map((c) => ({ value: c.id, label: c.name })),
                  ]}
                />
              </div>
              <div className="space-y-1">
                <label htmlFor="new-task-rec" className="block text-xs text-[var(--text-secondary)]">
                  Recurrence
                </label>
                <Select
                  id="new-task-rec"
                  value={newRecurrence}
                  onChange={(e) => setNewRecurrence(e.target.value as "" | RecurrenceFrequency)}
                  options={[
                    { value: "", label: "Does not repeat" },
                    { value: "DAILY", label: "Daily" },
                    { value: "WEEKLY", label: "Weekly" },
                    { value: "MONTHLY", label: "Monthly" },
                    { value: "YEARLY", label: "Yearly" },
                  ]}
                />
              </div>
              {newRecurrence && (
                <div className="space-y-1">
                  <label htmlFor="new-task-int" className="block text-xs text-[var(--text-secondary)]">
                    Every N intervals
                  </label>
                  <Input
                    id="new-task-int"
                    type="number"
                    min={1}
                    max={365}
                    value={newRecInterval}
                    onChange={(e) => setNewRecInterval(e.target.value)}
                  />
                </div>
              )}
            </div>
          )}
        </form>
      </Dialog>

      <ConfirmDialog
        open={confirmAction !== null}
        onClose={() => setConfirmAction(null)}
        onConfirm={() => void handleConfirmArchiveOrDelete()}
        title={confirmAction === "delete" ? "Delete task permanently?" : "Archive task?"}
        description={
          confirmAction === "delete"
            ? "This permanently deletes the task. Parent tasks with remaining subtasks cannot be deleted."
            : "Archived tasks can be restored later from the Archived tab."
        }
        confirmLabel={confirmAction === "delete" ? "Delete Permanently" : "Archive"}
        danger={confirmAction === "delete"}
      />

      {selectedDetails && reminderOpen && (
        <ReminderQuickDialog
          open={true}
          onClose={() => setReminderOpen(false)}
          onCreated={() => void refreshReminders()}
          defaultTitle={selectedDetails.task.title}
          sourceType={selectedDetails.task.dueAt ? "TASK_DEADLINE" : "TASK"}
          sourceEntityId={selectedDetails.task.id}
          anchorIso={selectedDetails.task.dueAt ?? selectedDetails.task.startAt}
        />
      )}
    </div>
  );
}
