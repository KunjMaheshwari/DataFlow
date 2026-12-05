import { useCallback, useEffect, useMemo, useState } from "react";
import {
  Bell,
  Calendar as CalendarIcon,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Clock,
  ExternalLink,
  MapPin,
  Pencil,
  Plus,
  Search,
  Trash2,
  X,
} from "lucide-react";
import { Button, IconButton } from "@/components/ui/Button";
import { Badge } from "@/components/ui/Surface";
import { Input, Textarea } from "@/components/ui/Input";
import { Checkbox, Select } from "@/components/ui/Controls";
import { ConfirmDialog, Dialog } from "@/components/ui/Overlay";
import { EmptyState, ErrorState, LoadingState, useToast } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import { useSettings } from "@/features/settings/SettingsProvider";
import { useReminders } from "@/features/reminders/ReminderProvider";
import { ReminderQuickDialog } from "@/features/reminders/ReminderQuickDialog";
import type { NavRouteId } from "@/features/navigation/navConfig";
import type {
  CalendarEntryItem,
  CalendarEventCategory,
  ReminderSourceType,
} from "@/lib/api/client";
import {
  addDays,
  dateKey,
  entriesForDay,
  formatEntryTime,
  formatHourLabel,
  getMonthGrid,
  getVisibleRange,
  getWeekDays,
  getWeekdayLabels,
  isSameDay,
  layoutOverlappingEntries,
  type CalendarViewMode,
  type FirstDaySetting,
} from "@/features/calendar/calendarUtils";

interface CalendarViewProps {
  onNavigateRoute: (route: NavRouteId) => void;
}

const CATEGORY_OPTIONS: Array<{ id: CalendarEventCategory; label: string; dotClass: string }> = [
  { id: "PERSONAL_EVENT", label: "Personal", dotClass: "bg-[var(--accent)]" },
  { id: "TASK", label: "Tasks", dotClass: "bg-emerald-500" },
  { id: "TASK_DEADLINE", label: "Deadlines", dotClass: "bg-amber-500" },
  { id: "COMMITMENT", label: "Commitments", dotClass: "bg-violet-500" },
  { id: "APPOINTMENT", label: "Appointments", dotClass: "bg-sky-500" },
  { id: "INTERVIEW", label: "Interviews", dotClass: "bg-rose-500" },
];

const HOURS = Array.from({ length: 17 }, (_, i) => i + 6); // 06:00 - 22:00

function categoryDot(cat: CalendarEventCategory): string {
  return CATEGORY_OPTIONS.find((c) => c.id === cat)?.dotClass ?? "bg-[var(--accent)]";
}

function toDateTimeLocalValue(d: Date): string {
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function CalendarView({ onNavigateRoute }: CalendarViewProps) {
  const { apiClient: client } = useBackendRuntime();
  const { settings } = useSettings();
  const { notify } = useToast();
  const { refresh: refreshReminders } = useReminders();

  const firstDay = (settings.regional.firstDayOfWeek || "monday") as FirstDaySetting;
  const timezone = settings.regional.timezone || "UTC";
  const timeFormat = settings.regional.timeFormat || "12h";

  const [viewMode, setViewMode] = useState<CalendarViewMode>("month");
  const [anchorDate, setAnchorDate] = useState<Date>(() => new Date());
  const [selectedDate, setSelectedDate] = useState<Date>(() => new Date());
  const [selectedCategories, setSelectedCategories] = useState<CalendarEventCategory[]>([]);
  const [priorityFilter, setPriorityFilter] = useState<string>("");
  const [hideCompleted, setHideCompleted] = useState<boolean>(false);
  const [searchQuery, setSearchQuery] = useState<string>("");

  const [entries, setEntries] = useState<CalendarEntryItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [selectedEntry, setSelectedEntry] = useState<CalendarEntryItem | null>(null);
  const [eventDialogOpen, setEventDialogOpen] = useState(false);
  const [editingEventId, setEditingEventId] = useState<string | null>(null);
  const [deleteConfirmId, setDeleteConfirmId] = useState<string | null>(null);
  const [reminderDialogEntry, setReminderDialogEntry] = useState<CalendarEntryItem | null>(null);

  // Event form state
  const [evTitle, setEvTitle] = useState("");
  const [evDesc, setEvDesc] = useState("");
  const [evStarts, setEvStarts] = useState("");
  const [evEnds, setEvEnds] = useState("");
  const [evAllDay, setEvAllDay] = useState(false);
  const [evLocation, setEvLocation] = useState("");
  const [evCategory, setEvCategory] = useState("");
  const [evSaving, setEvSaving] = useState(false);
  const [evError, setEvError] = useState<string | null>(null);

  const visibleRange = useMemo(
    () => getVisibleRange(viewMode, anchorDate, firstDay),
    [viewMode, anchorDate, firstDay]
  );

  const loadCalendar = useCallback(async () => {
    if (!client?.getCalendar) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const res = await client.getCalendar({
        from: visibleRange.from.toISOString(),
        to: visibleRange.to.toISOString(),
        timezone,
        category: selectedCategories.length > 0 ? selectedCategories : undefined,
        priority: priorityFilter || undefined,
        includeCompleted: !hideCompleted,
        q: searchQuery.trim() || undefined,
      });
      setEntries(res.entries);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load calendar.");
    } finally {
      setLoading(false);
    }
  }, [
    client,
    visibleRange,
    timezone,
    selectedCategories,
    priorityFilter,
    hideCompleted,
    searchQuery,
  ]);

  useEffect(() => {
    void loadCalendar();
  }, [loadCalendar]);

  const navigatePrev = () => {
    if (viewMode === "month") {
      setAnchorDate(new Date(anchorDate.getFullYear(), anchorDate.getMonth() - 1, 1));
    } else if (viewMode === "week") {
      setAnchorDate(addDays(anchorDate, -7));
    } else {
      const prev = addDays(anchorDate, -1);
      setAnchorDate(prev);
      setSelectedDate(prev);
    }
  };

  const navigateNext = () => {
    if (viewMode === "month") {
      setAnchorDate(new Date(anchorDate.getFullYear(), anchorDate.getMonth() + 1, 1));
    } else if (viewMode === "week") {
      setAnchorDate(addDays(anchorDate, 7));
    } else {
      const next = addDays(anchorDate, 1);
      setAnchorDate(next);
      setSelectedDate(next);
    }
  };

  const navigateToday = () => {
    const now = new Date();
    setAnchorDate(now);
    setSelectedDate(now);
  };

  const toggleCategory = (cat: CalendarEventCategory) => {
    setSelectedCategories((prev) =>
      prev.includes(cat) ? prev.filter((c) => c !== cat) : [...prev, cat]
    );
  };

  const openCreateEvent = (day: Date = selectedDate) => {
    const start = new Date(day.getFullYear(), day.getMonth(), day.getDate(), 10, 0, 0);
    const end = new Date(day.getFullYear(), day.getMonth(), day.getDate(), 11, 0, 0);
    setEditingEventId(null);
    setEvTitle("");
    setEvDesc("");
    setEvStarts(toDateTimeLocalValue(start));
    setEvEnds(toDateTimeLocalValue(end));
    setEvAllDay(false);
    setEvLocation("");
    setEvCategory("Personal");
    setEvError(null);
    setEventDialogOpen(true);
  };

  const openEditEvent = (entry: CalendarEntryItem) => {
    setEditingEventId(entry.sourceEntityId);
    setEvTitle(entry.title);
    setEvDesc(entry.description || "");
    setEvStarts(toDateTimeLocalValue(new Date(entry.startsAt)));
    setEvEnds(toDateTimeLocalValue(new Date(entry.endsAt)));
    setEvAllDay(entry.allDay);
    setEvLocation(entry.location || "");
    setEvCategory("Personal");
    setEvError(null);
    setEventDialogOpen(true);
  };

  const handleSaveEvent = async () => {
    if (!evTitle.trim()) {
      setEvError("Event title is required.");
      return;
    }
    const startDate = new Date(evStarts);
    const endDate = new Date(evEnds);
    if (Number.isNaN(startDate.getTime()) || Number.isNaN(endDate.getTime())) {
      setEvError("Valid start and end dates are required.");
      return;
    }
    if (endDate < startDate || (!evAllDay && endDate.getTime() === startDate.getTime())) {
      setEvError("End time must be after start time.");
      return;
    }

    setEvSaving(true);
    setEvError(null);
    try {
      const payload = {
        title: evTitle.trim(),
        description: evDesc.trim(),
        startsAt: startDate.toISOString(),
        endsAt: endDate.toISOString(),
        allDay: evAllDay,
        timezone,
        location: evLocation.trim(),
        category: evCategory.trim(),
      };
      if (editingEventId && client?.updateCalendarEvent) {
        await client.updateCalendarEvent(editingEventId, payload);
        notify({ title: "Event updated", description: payload.title, tone: "success" });
      } else if (client?.createCalendarEvent) {
        await client.createCalendarEvent(payload);
        notify({ title: "Event created", description: payload.title, tone: "success" });
      }
      setEventDialogOpen(false);
      setSelectedEntry(null);
      await loadCalendar();
    } catch (err) {
      setEvError(err instanceof Error ? err.message : "Could not save calendar event.");
    } finally {
      setEvSaving(false);
    }
  };

  const handleDeleteEvent = async () => {
    if (!deleteConfirmId || !client?.deleteCalendarEvent) return;
    try {
      await client.deleteCalendarEvent(deleteConfirmId);
      notify({ title: "Calendar event deleted", tone: "info" });
      setDeleteConfirmId(null);
      setSelectedEntry(null);
      await loadCalendar();
      await refreshReminders();
    } catch (err) {
      notify({
        title: "Could not delete event",
        description: err instanceof Error ? err.message : "Unknown error",
        tone: "error",
      });
    }
  };

  const headerTitle = useMemo(() => {
    if (viewMode === "month") {
      return anchorDate.toLocaleDateString("en-US", { month: "long", year: "numeric" });
    }
    if (viewMode === "week") {
      const days = getWeekDays(anchorDate, firstDay);
      const a = days[0].toLocaleDateString("en-US", { month: "short", day: "numeric" });
      const b = days[6].toLocaleDateString("en-US", { month: "short", day: "numeric", year: "numeric" });
      return `${a} – ${b}`;
    }
    return anchorDate.toLocaleDateString("en-US", {
      weekday: "long",
      month: "long",
      day: "numeric",
      year: "numeric",
    });
  }, [viewMode, anchorDate, firstDay]);

  const monthGrid = useMemo(() => getMonthGrid(anchorDate, firstDay), [anchorDate, firstDay]);
  const weekDays = useMemo(() => getWeekDays(anchorDate, firstDay), [anchorDate, firstDay]);
  const weekdayLabels = useMemo(() => getWeekdayLabels(firstDay), [firstDay]);
  const today = new Date();
  const selectedDayEntries = useMemo(
    () => entriesForDay(entries, selectedDate),
    [entries, selectedDate]
  );

  return (
    <div className="h-full flex flex-col gap-4">
      {/* Top Toolbar */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <div className="inline-flex items-center rounded-[var(--radius-md)] border border-[var(--border-default)] bg-[var(--bg-secondary)] p-0.5">
            {(["month", "week", "day"] as const).map((m) => (
              <button
                key={m}
                type="button"
                onClick={() => setViewMode(m)}
                className={`px-3 py-1 text-xs font-medium rounded-[var(--radius-sm)] capitalize transition-colors ${
                  viewMode === m
                    ? "bg-[var(--bg-elevated)] text-[var(--text-primary)] shadow-[var(--shadow-xs)]"
                    : "text-[var(--text-muted)] hover:text-[var(--text-primary)]"
                }`}
              >
                {m}
              </button>
            ))}
          </div>

          <div className="flex items-center gap-1 ml-1">
            <IconButton label="Previous period" size="sm" onClick={navigatePrev}>
              <ChevronLeft size={15} />
            </IconButton>
            <Button variant="secondary" size="sm" onClick={navigateToday}>
              Today
            </Button>
            <IconButton label="Next period" size="sm" onClick={navigateNext}>
              <ChevronRight size={15} />
            </IconButton>
          </div>

          <h1 className="text-[16px] font-semibold tracking-[-0.015em] text-[var(--text-primary)] ml-2">
            {headerTitle}
          </h1>
        </div>

        <div className="flex items-center gap-2">
          <div className="relative w-[190px]">
            <Search
              size={13}
              className="absolute left-2.5 top-1/2 -translate-y-1/2 text-[var(--text-muted)] pointer-events-none"
            />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Filter calendar..."
              aria-label="Filter calendar entries"
              className="w-full h-[var(--control-height-sm)] pl-8 pr-2.5 text-xs bg-[var(--bg-secondary)] border border-[var(--border-default)] rounded-[var(--radius-md)] text-[var(--text-primary)] placeholder:text-[var(--text-muted)] focus:outline-none focus:border-[var(--accent)]"
            />
          </div>
          <Button
            variant="primary"
            size="sm"
            leadingIcon={<Plus size={14} />}
            onClick={() => openCreateEvent(selectedDate)}
          >
            New Event
          </Button>
        </div>
      </div>

      {/* Filter Bar */}
      <div className="flex flex-wrap items-center justify-between gap-2 pb-2 border-b border-[var(--border-subtle)]">
        <div className="flex flex-wrap items-center gap-1.5">
          {CATEGORY_OPTIONS.map((opt) => {
            const active = selectedCategories.includes(opt.id);
            return (
              <button
                key={opt.id}
                type="button"
                onClick={() => toggleCategory(opt.id)}
                className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-[11px] font-medium border transition-colors ${
                  active
                    ? "bg-[var(--accent-subtle)] text-[var(--accent)] border-[var(--accent)]/40"
                    : "bg-[var(--bg-secondary)] text-[var(--text-secondary)] border-[var(--border-subtle)] hover:border-[var(--border-strong)]"
                }`}
              >
                <span className={`h-1.5 w-1.5 rounded-full ${opt.dotClass}`} />
                {opt.label}
              </button>
            );
          })}
          {selectedCategories.length > 0 && (
            <button
              type="button"
              onClick={() => setSelectedCategories([])}
              className="text-[11px] text-[var(--text-muted)] hover:text-[var(--text-primary)] px-1.5"
            >
              Clear
            </button>
          )}
        </div>

        <div className="flex items-center gap-3">
          <select
            aria-label="Filter by priority"
            value={priorityFilter}
            onChange={(e) => setPriorityFilter(e.target.value)}
            className="h-7 px-2 text-xs bg-[var(--bg-secondary)] border border-[var(--border-default)] rounded-[var(--radius-md)] text-[var(--text-secondary)]"
          >
            <option value="">All Priorities</option>
            <option value="URGENT">Urgent</option>
            <option value="HIGH">High</option>
            <option value="MEDIUM">Medium</option>
            <option value="LOW">Low</option>
          </select>

          <Checkbox
            label="Hide completed"
            checked={hideCompleted}
            onChange={setHideCompleted}
          />
        </div>
      </div>

      {/* Main Content */}
      {error ? (
        <ErrorState
          title="Could not load calendar"
          message={error}
          onRetry={() => void loadCalendar()}
        />
      ) : loading && entries.length === 0 ? (
        <LoadingState label="Loading local calendar..." />
      ) : (
        <div className="flex-1 min-h-0 flex gap-4">
          {/* Calendar Canvas */}
          <div className="flex-1 min-w-0 flex flex-col bg-[var(--bg-secondary)] border border-[var(--border-subtle)] rounded-[var(--radius-lg)] overflow-hidden">
            {/* MONTH VIEW */}
            {viewMode === "month" && (
              <div className="flex-1 flex flex-col min-h-[480px]">
                <div className="grid grid-cols-7 border-b border-[var(--border-subtle)] bg-[var(--bg-primary)]">
                  {weekdayLabels.map((lbl) => (
                    <div
                      key={lbl}
                      className="px-2.5 py-2 text-[11px] font-semibold uppercase tracking-[0.04em] text-[var(--text-muted)]"
                    >
                      {lbl}
                    </div>
                  ))}
                </div>
                <div className="flex-1 grid grid-cols-7 grid-rows-6">
                  {monthGrid.map((day) => {
                    const inMonth = day.getMonth() === anchorDate.getMonth();
                    const isToday = isSameDay(day, today);
                    const isSelected = isSameDay(day, selectedDate);
                    const dayItems = entriesForDay(entries, day);
                    const visible = dayItems.slice(0, 3);
                    const overflow = dayItems.length - visible.length;

                    return (
                      <div
                        key={dateKey(day)}
                        onClick={() => setSelectedDate(day)}
                        onDoubleClick={() => openCreateEvent(day)}
                        className={`p-1.5 border-r border-b border-[var(--border-subtle)] cursor-pointer transition-colors flex flex-col gap-1 min-h-[82px] ${
                          isSelected
                            ? "bg-[var(--accent-subtle)]/35"
                            : inMonth
                              ? "bg-[var(--bg-primary)] hover:bg-[var(--bg-hover)]/60"
                              : "bg-[var(--bg-secondary)]/60 text-[var(--text-muted)]"
                        }`}
                      >
                        <div className="flex items-center justify-between">
                          <span
                            className={`text-[11px] font-medium h-5 w-5 inline-flex items-center justify-center rounded-full ${
                              isToday
                                ? "bg-[var(--accent)] text-[var(--accent-foreground)] font-semibold"
                                : inMonth
                                  ? "text-[var(--text-primary)]"
                                  : "text-[var(--text-muted)]"
                            }`}
                          >
                            {day.getDate()}
                          </span>
                          {dayItems.length > 0 && (
                            <span className="text-[10px] text-[var(--text-muted)]">
                              {dayItems.length}
                            </span>
                          )}
                        </div>
                        <div className="space-y-0.5 overflow-hidden">
                          {visible.map((item) => (
                            <button
                              key={item.id}
                              type="button"
                              onClick={(e) => {
                                e.stopPropagation();
                                setSelectedDate(day);
                                setSelectedEntry(item);
                              }}
                              className={`w-full text-left px-1.5 py-0.5 rounded-[4px] text-[11px] truncate flex items-center gap-1.5 transition-colors bg-[var(--bg-elevated)] hover:bg-[var(--bg-hover)] border border-[var(--border-subtle)] ${
                                item.completed ? "opacity-55 line-through" : ""
                              }`}
                            >
                              <span
                                className={`h-1.5 w-1.5 rounded-full shrink-0 ${categoryDot(item.category)}`}
                              />
                              <span className="truncate text-[var(--text-primary)]">
                                {item.title}
                              </span>
                            </button>
                          ))}
                          {overflow > 0 && (
                            <p className="text-[10px] font-medium text-[var(--text-muted)] pl-1">
                              +{overflow} more
                            </p>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>
            )}

            {/* WEEK VIEW */}
            {viewMode === "week" && (
              <div className="flex-1 flex flex-col overflow-auto">
                <div className="grid grid-cols-[56px_repeat(7,minmax(0,1fr))] border-b border-[var(--border-subtle)] bg-[var(--bg-primary)] sticky top-0 z-10">
                  <div className="p-2 text-[10px] text-[var(--text-muted)]">All day</div>
                  {weekDays.map((day) => {
                    const isToday = isSameDay(day, today);
                    const dayAllDay = entriesForDay(entries, day).filter(
                      (e) => e.allDay || e.dateOnly
                    );
                    return (
                      <div
                        key={dateKey(day)}
                        onClick={() => setSelectedDate(day)}
                        className="p-2 border-l border-[var(--border-subtle)] cursor-pointer space-y-1"
                      >
                        <div className="flex items-center gap-1.5">
                          <span className="text-[11px] text-[var(--text-muted)]">
                            {day.toLocaleDateString("en-US", { weekday: "short" })}
                          </span>
                          <span
                            className={`text-xs font-semibold h-5 w-5 inline-flex items-center justify-center rounded-full ${
                              isToday
                                ? "bg-[var(--accent)] text-[var(--accent-foreground)]"
                                : "text-[var(--text-primary)]"
                            }`}
                          >
                            {day.getDate()}
                          </span>
                        </div>
                        {dayAllDay.slice(0, 2).map((item) => (
                          <button
                            key={item.id}
                            type="button"
                            onClick={(e) => {
                              e.stopPropagation();
                              setSelectedEntry(item);
                            }}
                            className="w-full text-left px-1.5 py-0.5 rounded text-[10px] truncate bg-[var(--accent-subtle)] text-[var(--text-primary)]"
                          >
                            {item.title}
                          </button>
                        ))}
                      </div>
                    );
                  })}
                </div>

                <div className="grid grid-cols-[56px_repeat(7,minmax(0,1fr))] flex-1">
                  <div className="bg-[var(--bg-primary)]">
                    {HOURS.map((h) => (
                      <div
                        key={h}
                        className="h-12 px-1.5 pt-1 text-[10px] text-[var(--text-muted)] text-right border-b border-[var(--border-subtle)]"
                      >
                        {formatHourLabel(h, timeFormat)}
                      </div>
                    ))}
                  </div>
                  {weekDays.map((day) => {
                    const timed = entriesForDay(entries, day).filter(
                      (e) => !e.allDay && !e.dateOnly
                    );
                    const positioned = layoutOverlappingEntries(timed);
                    return (
                      <div
                        key={dateKey(day)}
                        className="relative border-l border-[var(--border-subtle)] bg-[var(--bg-primary)]"
                      >
                        {HOURS.map((h) => (
                          <div
                            key={h}
                            className="h-12 border-b border-[var(--border-subtle)]/70"
                          />
                        ))}
                        {positioned.map(({ entry, column, totalColumns }) => {
                          const start = new Date(entry.startsAt);
                          const startHours = start.getHours() + start.getMinutes() / 60;
                          const topPx = Math.max(0, (startHours - 6) * 48);
                          const widthPct = 100 / totalColumns;
                          const leftPct = column * widthPct;
                          return (
                            <button
                              key={entry.id}
                              type="button"
                              onClick={() => setSelectedEntry(entry)}
                              style={{
                                top: `${topPx}px`,
                                left: `${leftPct}%`,
                                width: `${widthPct}%`,
                              }}
                              className="absolute px-1.5 py-1 text-left rounded-[4px] bg-[var(--bg-elevated)] border border-[var(--border-default)] hover:border-[var(--accent)] shadow-[var(--shadow-xs)] text-[10px] overflow-hidden min-h-[28px]"
                            >
                              <div className="flex items-center gap-1">
                                <span
                                  className={`h-1.5 w-1.5 rounded-full shrink-0 ${categoryDot(entry.category)}`}
                                />
                                <span className="font-medium text-[var(--text-primary)] truncate">
                                  {entry.title}
                                </span>
                              </div>
                              <p className="text-[9px] text-[var(--text-muted)]">
                                {formatEntryTime(entry.startsAt, timeFormat, timezone)}
                              </p>
                            </button>
                          );
                        })}
                      </div>
                    );
                  })}
                </div>
              </div>
            )}

            {/* DAY VIEW */}
            {viewMode === "day" && (
              <div className="flex-1 overflow-y-auto p-4 bg-[var(--bg-primary)] space-y-4">
                {selectedDayEntries.length === 0 ? (
                  <EmptyState
                    icon={<CalendarIcon size={22} />}
                    title="Nothing scheduled for this day"
                    description="Create a personal event or schedule tasks and commitments."
                    action={
                      <Button
                        variant="primary"
                        size="sm"
                        leadingIcon={<Plus size={14} />}
                        onClick={() => openCreateEvent(anchorDate)}
                      >
                        Create Event
                      </Button>
                    }
                  />
                ) : (
                  <div className="space-y-2">
                    {selectedDayEntries.map((item) => (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => setSelectedEntry(item)}
                        className="w-full text-left p-3 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] hover:border-[var(--accent)] transition-colors flex items-center justify-between gap-3"
                      >
                        <div className="flex items-start gap-2.5 min-w-0">
                          <span
                            className={`h-2 w-2 rounded-full mt-1.5 shrink-0 ${categoryDot(item.category)}`}
                          />
                          <div className="min-w-0">
                            <p
                              className={`text-[13px] font-medium text-[var(--text-primary)] truncate ${
                                item.completed ? "line-through opacity-60" : ""
                              }`}
                            >
                              {item.title}
                            </p>
                            <p className="text-xs text-[var(--text-muted)] mt-0.5">
                              {item.allDay
                                ? "All day"
                                : item.dateOnly
                                  ? "Deadline"
                                  : formatEntryTime(item.startsAt, timeFormat, timezone)}
                              {item.location ? ` • ${item.location}` : ""}
                            </p>
                          </div>
                        </div>
                        <div className="flex items-center gap-1.5 shrink-0">
                          {item.priority && <Badge tone="neutral">{item.priority}</Badge>}
                          <Badge tone={item.completed ? "success" : "accent"}>
                            {item.category.replace("_", " ")}
                          </Badge>
                        </div>
                      </button>
                    ))}
                  </div>
                )}
              </div>
            )}
          </div>

          {/* Right-hand Selected Day / Entry Detail Panel */}
          <div className="w-[310px] shrink-0 hidden lg:flex flex-col bg-[var(--bg-secondary)] border border-[var(--border-subtle)] rounded-[var(--radius-lg)] overflow-hidden">
            {selectedEntry ? (
              <div className="flex-1 flex flex-col p-4 space-y-3 overflow-y-auto">
                <div className="flex items-start justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span className={`h-2 w-2 rounded-full ${categoryDot(selectedEntry.category)}`} />
                    <Badge tone="accent">{selectedEntry.category.replace("_", " ")}</Badge>
                  </div>
                  <IconButton
                    label="Close event details"
                    size="xs"
                    onClick={() => setSelectedEntry(null)}
                  >
                    <X size={14} />
                  </IconButton>
                </div>

                <h3 className="text-[15px] font-semibold text-[var(--text-primary)]">
                  {selectedEntry.title}
                </h3>

                <div className="space-y-1.5 text-xs text-[var(--text-secondary)]">
                  <div className="flex items-center gap-2">
                    <Clock size={13} className="text-[var(--text-muted)]" />
                    <span>
                      {selectedEntry.allDay
                        ? "All day"
                        : `${formatEntryTime(selectedEntry.startsAt, timeFormat, timezone)}`}
                    </span>
                  </div>
                  {selectedEntry.location && (
                    <div className="flex items-center gap-2">
                      <MapPin size={13} className="text-[var(--text-muted)]" />
                      <span>{selectedEntry.location}</span>
                    </div>
                  )}
                  {selectedEntry.completed && (
                    <div className="flex items-center gap-2 text-[var(--success)]">
                      <CheckCircle2 size={13} />
                      <span>Completed</span>
                    </div>
                  )}
                </div>

                {selectedEntry.description && (
                  <p className="text-xs text-[var(--text-secondary)] leading-relaxed pt-1 border-t border-[var(--border-subtle)]">
                    {selectedEntry.description}
                  </p>
                )}

                <div className="pt-3 border-t border-[var(--border-subtle)] flex flex-col gap-2">
                  <Button
                    variant="secondary"
                    size="sm"
                    leadingIcon={<Bell size={13} />}
                    onClick={() => setReminderDialogEntry(selectedEntry)}
                  >
                    Add Reminder
                  </Button>

                  {selectedEntry.sourceType === "CALENDAR_EVENT" ? (
                    <div className="flex gap-2">
                      <Button
                        variant="ghost"
                        size="sm"
                        className="flex-1"
                        leadingIcon={<Pencil size={13} />}
                        onClick={() => openEditEvent(selectedEntry)}
                      >
                        Edit
                      </Button>
                      <Button
                        variant="danger"
                        size="sm"
                        className="flex-1"
                        leadingIcon={<Trash2 size={13} />}
                        onClick={() => setDeleteConfirmId(selectedEntry.sourceEntityId)}
                      >
                        Delete
                      </Button>
                    </div>
                  ) : (
                    <Button
                      variant="primary"
                      size="sm"
                      leadingIcon={<ExternalLink size={13} />}
                      onClick={() =>
                        onNavigateRoute(
                          selectedEntry.sourceType === "COMMITMENT" ? "commitments" : "tasks"
                        )
                      }
                    >
                      Open in {selectedEntry.sourceType === "COMMITMENT" ? "Commitments" : "Tasks"}
                    </Button>
                  )}
                </div>
              </div>
            ) : (
              <div className="flex-1 flex flex-col p-4 overflow-y-auto">
                <div className="flex items-center justify-between pb-3 border-b border-[var(--border-subtle)]">
                  <div>
                    <p className="text-xs font-semibold text-[var(--text-primary)]">
                      {selectedDate.toLocaleDateString("en-US", {
                        weekday: "short",
                        month: "short",
                        day: "numeric",
                      })}
                    </p>
                    <p className="text-[11px] text-[var(--text-muted)]">
                      {selectedDayEntries.length} item{selectedDayEntries.length === 1 ? "" : "s"}
                    </p>
                  </div>
                  <Button
                    variant="ghost"
                    size="xs"
                    leadingIcon={<Plus size={12} />}
                    onClick={() => openCreateEvent(selectedDate)}
                  >
                    Add
                  </Button>
                </div>

                <div className="mt-3 space-y-2">
                  {selectedDayEntries.length === 0 ? (
                    <p className="text-xs text-[var(--text-muted)] py-6 text-center">
                      No events on this date.
                    </p>
                  ) : (
                    selectedDayEntries.map((item) => (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => setSelectedEntry(item)}
                        className="w-full text-left p-2.5 rounded-[var(--radius-md)] bg-[var(--bg-primary)] border border-[var(--border-subtle)] hover:border-[var(--accent)] transition-colors"
                      >
                        <div className="flex items-center gap-1.5">
                          <span
                            className={`h-1.5 w-1.5 rounded-full shrink-0 ${categoryDot(item.category)}`}
                          />
                          <p className="text-xs font-medium text-[var(--text-primary)] truncate">
                            {item.title}
                          </p>
                        </div>
                        <p className="text-[11px] text-[var(--text-muted)] mt-1">
                          {item.allDay
                            ? "All day"
                            : formatEntryTime(item.startsAt, timeFormat, timezone)}{" "}
                          • {item.category.replace("_", " ")}
                        </p>
                      </button>
                    ))
                  )}
                </div>
              </div>
            )}
          </div>
        </div>
      )}

      {/* Independent Personal Event Dialog */}
      <Dialog
        open={eventDialogOpen}
        onClose={() => setEventDialogOpen(false)}
        title={editingEventId ? "Edit Personal Event" : "New Personal Event"}
        description="Stored locally on your device. No external calendar sync required."
        footer={
          <>
            <Button variant="ghost" size="sm" onClick={() => setEventDialogOpen(false)}>
              Cancel
            </Button>
            <Button
              variant="primary"
              size="sm"
              disabled={evSaving}
              onClick={() => void handleSaveEvent()}
            >
              {editingEventId ? "Save Changes" : "Create Event"}
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          {evError && (
            <p className="text-xs text-[var(--danger)] bg-[var(--danger-subtle)] px-3 py-2 rounded-[var(--radius-md)]">
              {evError}
            </p>
          )}
          <div className="space-y-1">
            <label htmlFor="ev-title" className="block text-xs font-medium text-[var(--text-secondary)]">
              Title
            </label>
            <Input
              id="ev-title"
              value={evTitle}
              onChange={(e) => setEvTitle(e.target.value)}
              placeholder="e.g., Dentist Appointment"
            />
          </div>
          <div className="space-y-1">
            <label htmlFor="ev-desc" className="block text-xs font-medium text-[var(--text-secondary)]">
              Description (Optional)
            </label>
            <Textarea
              id="ev-desc"
              rows={2}
              value={evDesc}
              onChange={(e) => setEvDesc(e.target.value)}
              placeholder="Notes or agenda..."
            />
          </div>
          <Checkbox
            label="All-day event"
            checked={evAllDay}
            onChange={setEvAllDay}
          />
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <label htmlFor="ev-starts" className="block text-xs font-medium text-[var(--text-secondary)]">
                Start
              </label>
              <Input
                id="ev-starts"
                type="datetime-local"
                value={evStarts}
                onChange={(e) => setEvStarts(e.target.value)}
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="ev-ends" className="block text-xs font-medium text-[var(--text-secondary)]">
                End
              </label>
              <Input
                id="ev-ends"
                type="datetime-local"
                value={evEnds}
                onChange={(e) => setEvEnds(e.target.value)}
              />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <label htmlFor="ev-loc" className="block text-xs font-medium text-[var(--text-secondary)]">
                Location (Optional)
              </label>
              <Input
                id="ev-loc"
                value={evLocation}
                onChange={(e) => setEvLocation(e.target.value)}
                placeholder="Clinic, Zoom, Home..."
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="ev-cat" className="block text-xs font-medium text-[var(--text-secondary)]">
                Category
              </label>
              <Select
                id="ev-cat"
                value={evCategory}
                onChange={(e) => setEvCategory(e.target.value)}
                options={[
                  { value: "Personal", label: "Personal" },
                  { value: "Family", label: "Family" },
                  { value: "Health", label: "Health" },
                  { value: "Travel", label: "Travel" },
                  { value: "Meeting", label: "Meeting" },
                ]}
              />
            </div>
          </div>
        </div>
      </Dialog>

      <ConfirmDialog
        open={deleteConfirmId !== null}
        onClose={() => setDeleteConfirmId(null)}
        onConfirm={() => void handleDeleteEvent()}
        title="Delete calendar event?"
        description="This permanently removes the event and cancels any pending reminders attached to it."
        confirmLabel="Delete Event"
        danger
      />

      {reminderDialogEntry && (
        <ReminderQuickDialog
          open={true}
          onClose={() => setReminderDialogEntry(null)}
          onCreated={() => void refreshReminders()}
          defaultTitle={reminderDialogEntry.title}
          sourceType={reminderDialogEntry.sourceType as ReminderSourceType}
          sourceEntityId={reminderDialogEntry.sourceEntityId}
          anchorIso={reminderDialogEntry.startsAt}
        />
      )}
    </div>
  );
}
