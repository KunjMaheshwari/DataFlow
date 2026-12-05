import type { CalendarEntryItem } from "@/lib/api/client";

export type CalendarViewMode = "month" | "week" | "day";
export type FirstDaySetting = "monday" | "sunday" | "saturday";

export function firstDayOffset(setting: FirstDaySetting): number {
  if (setting === "sunday") return 0;
  if (setting === "saturday") return 6;
  return 1; // monday
}

export function startOfLocalDay(d: Date): Date {
  return new Date(d.getFullYear(), d.getMonth(), d.getDate(), 0, 0, 0, 0);
}

export function endOfLocalDay(d: Date): Date {
  return new Date(d.getFullYear(), d.getMonth(), d.getDate(), 23, 59, 59, 999);
}

export function addDays(d: Date, days: number): Date {
  const next = new Date(d);
  next.setDate(next.getDate() + days);
  return next;
}

export function isSameDay(a: Date, b: Date): boolean {
  return (
    a.getFullYear() === b.getFullYear() &&
    a.getMonth() === b.getMonth() &&
    a.getDate() === b.getDate()
  );
}

export function dateKey(d: Date): string {
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export function getWeekDays(anchor: Date, firstDay: FirstDaySetting): Date[] {
  const start = startOfLocalDay(anchor);
  const offset = firstDayOffset(firstDay);
  const diff = (start.getDay() - offset + 7) % 7;
  const weekStart = addDays(start, -diff);
  return Array.from({ length: 7 }, (_, i) => addDays(weekStart, i));
}

export function getMonthGrid(anchor: Date, firstDay: FirstDaySetting): Date[] {
  const firstOfMonth = new Date(anchor.getFullYear(), anchor.getMonth(), 1);
  const offset = firstDayOffset(firstDay);
  const leading = (firstOfMonth.getDay() - offset + 7) % 7;
  const gridStart = addDays(firstOfMonth, -leading);
  return Array.from({ length: 42 }, (_, i) => addDays(gridStart, i));
}

export function getWeekdayLabels(firstDay: FirstDaySetting): string[] {
  const all = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
  const start = firstDayOffset(firstDay);
  return Array.from({ length: 7 }, (_, i) => all[(start + i) % 7]);
}

export function getVisibleRange(
  mode: CalendarViewMode,
  anchor: Date,
  firstDay: FirstDaySetting
): { from: Date; to: Date } {
  if (mode === "day") {
    return { from: startOfLocalDay(anchor), to: endOfLocalDay(anchor) };
  }
  if (mode === "week") {
    const days = getWeekDays(anchor, firstDay);
    return { from: startOfLocalDay(days[0]), to: endOfLocalDay(days[6]) };
  }
  const grid = getMonthGrid(anchor, firstDay);
  return { from: startOfLocalDay(grid[0]), to: endOfLocalDay(grid[grid.length - 1]) };
}

export function entriesForDay(entries: CalendarEntryItem[], day: Date): CalendarEntryItem[] {
  const dayStart = startOfLocalDay(day).getTime();
  const dayEnd = endOfLocalDay(day).getTime();
  return entries.filter((e) => {
    const s = new Date(e.startsAt).getTime();
    const en = new Date(e.endsAt).getTime();
    return s <= dayEnd && en >= dayStart;
  });
}

export function formatHourLabel(hour: number, timeFormat: "12h" | "24h"): string {
  if (timeFormat === "24h") {
    return `${String(hour).padStart(2, "0")}:00`;
  }
  const suffix = hour >= 12 ? "PM" : "AM";
  const h12 = hour % 12 === 0 ? 12 : hour % 12;
  return `${h12} ${suffix}`;
}

export function formatEntryTime(iso: string, timeFormat: "12h" | "24h", timezone: string): string {
  try {
    return new Intl.DateTimeFormat("en-US", {
      timeZone: timezone,
      hour: "numeric",
      minute: "2-digit",
      hour12: timeFormat === "12h",
    }).format(new Date(iso));
  } catch {
    return new Date(iso).toLocaleTimeString([], {
      hour: "numeric",
      minute: "2-digit",
      hour12: timeFormat === "12h",
    });
  }
}

export interface PositionedEntry {
  entry: CalendarEntryItem;
  column: number;
  totalColumns: number;
}

/**
 * Simple greedy interval partitioning so overlapping timed events sit cleanly side-by-side.
 */
export function layoutOverlappingEntries(entries: CalendarEntryItem[]): PositionedEntry[] {
  const sorted = [...entries].sort(
    (a, b) => new Date(a.startsAt).getTime() - new Date(b.startsAt).getTime()
  );
  const columns: number[] = [];
  const assignments: Array<{ entry: CalendarEntryItem; col: number }> = [];

  for (const entry of sorted) {
    const startMs = new Date(entry.startsAt).getTime();
    const endMs = Math.max(new Date(entry.endsAt).getTime(), startMs + 30 * 60_000);
    let col = columns.findIndex((colEnd) => colEnd <= startMs);
    if (col === -1) {
      col = columns.length;
      columns.push(endMs);
    } else {
      columns[col] = endMs;
    }
    assignments.push({ entry, col });
  }
  const totalColumns = Math.max(columns.length, 1);
  return assignments.map((a) => ({ entry: a.entry, column: a.col, totalColumns }));
}
