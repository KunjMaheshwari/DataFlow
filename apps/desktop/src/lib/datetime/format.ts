import type { RegionalSettings } from "@/lib/api/client";

/**
 * Centralized UTC -> user-configured timezone date & time formatting utility.
 * Stored timestamps remain UTC; only presentation converts to regional preferences.
 */
export function formatDateTime(isoUtc: string | null | undefined, regional: RegionalSettings): string {
  if (!isoUtc) return "—";
  const date = new Date(isoUtc);
  if (Number.isNaN(date.getTime())) return isoUtc;

  const tz = regional.timezone || "UTC";
  const hour12 = regional.timeFormat === "12h";

  try {
    const parts = new Intl.DateTimeFormat("en-US", {
      timeZone: tz,
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
      hour12,
    }).formatToParts(date);

    const map = Object.fromEntries(parts.map((p) => [p.type, p.value]));
    const monthShort = new Intl.DateTimeFormat("en-US", { timeZone: tz, month: "short" }).format(date);

    const datePart =
      regional.dateFormat === "YYYY-MM-DD"
        ? `${map.year}-${map.month}-${map.day}`
        : regional.dateFormat === "MM/DD/YYYY"
          ? `${map.month}/${map.day}/${map.year}`
          : regional.dateFormat === "DD/MM/YYYY"
            ? `${map.day}/${map.month}/${map.year}`
            : `${monthShort} ${Number(map.day)}, ${map.year}`;

    const timePart = hour12
      ? `${Number(map.hour)}:${map.minute} ${map.dayPeriod ?? ""}`.trim()
      : `${map.hour}:${map.minute}`;

    return `${datePart} · ${timePart}`;
  } catch {
    return date.toISOString().slice(0, 16).replace("T", " ") + " UTC";
  }
}

export function dateInputToUtcIso(dateStr: string): string | null {
  if (!dateStr || !dateStr.trim()) return null;
  // Treat date-only deadlines as end-of-workday 17:00 UTC to avoid accidental previous-day shifts
  if (/^\d{4}-\d{2}-\d{2}$/.test(dateStr.trim())) {
    return `${dateStr.trim()}T17:00:00Z`;
  }
  const d = new Date(dateStr);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
}

export function utcIsoToDateInput(isoUtc: string | null | undefined): string {
  if (!isoUtc) return "";
  return isoUtc.slice(0, 10);
}
