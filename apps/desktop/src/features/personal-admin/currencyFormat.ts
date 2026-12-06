/**
 * Exact integer minor-unit currency formatting and parsing helpers.
 * Never combines amounts across different currencies and avoids floating-point drift.
 */

const ZERO_DECIMAL_CURRENCIES = new Set(["JPY", "KRW", "VND", "CLP", "ISK", "UGX"]);
const THREE_DECIMAL_CURRENCIES = new Set(["KWD", "BHD", "OMR", "JOD", "TND"]);

export const COMMON_CURRENCIES = ["INR", "USD", "EUR", "GBP", "CAD", "AUD", "SGD", "JPY", "AED"];

export function minorUnitScaleFor(currency: string | null | undefined): number {
  const code = (currency ?? "USD").trim().toUpperCase();
  if (ZERO_DECIMAL_CURRENCIES.has(code)) return 0;
  if (THREE_DECIMAL_CURRENCIES.has(code)) return 3;
  return 2;
}

export function formatMinorAmount(
  amountMinor: number | null | undefined,
  currency: string | null | undefined,
  explicitScale?: number | null
): string {
  if (amountMinor === null || amountMinor === undefined) return "—";
  const code = (currency ?? "USD").trim().toUpperCase();
  const scale = explicitScale ?? minorUnitScaleFor(code);
  const sign = amountMinor < 0 ? "-" : "";
  const abs = Math.abs(Math.trunc(amountMinor));

  if (scale === 0) {
    return `${code} ${sign}${abs.toLocaleString("en-US")}`;
  }
  const factor = Math.pow(10, scale);
  const whole = Math.floor(abs / factor);
  const frac = String(abs % factor).padStart(scale, "0");
  return `${code} ${sign}${whole.toLocaleString("en-US")}.${frac}`;
}

export function minorToMajorInput(amountMinor: number | null | undefined, currency: string): string {
  if (amountMinor === null || amountMinor === undefined) return "";
  const scale = minorUnitScaleFor(currency);
  if (scale === 0) return String(Math.trunc(amountMinor));
  const abs = Math.abs(Math.trunc(amountMinor));
  const factor = Math.pow(10, scale);
  const whole = Math.floor(abs / factor);
  const frac = String(abs % factor).padStart(scale, "0");
  return `${whole}.${frac}`;
}

/**
 * Parses a decimal string into exact integer minor units without floating-point arithmetic.
 * Returns null if invalid or negative.
 */
export function parseMajorToMinor(raw: string, currency: string): number | null {
  const trimmed = raw.trim().replace(/,/g, "");
  if (!trimmed) return null;
  if (!/^\d+(\.\d+)?$/.test(trimmed)) return null;

  const scale = minorUnitScaleFor(currency);
  const [wholePart, fracPart = ""] = trimmed.split(".");
  if (scale === 0) {
    if (fracPart.length > 0 && Number(fracPart) !== 0) return null;
    const val = Number.parseInt(wholePart, 10);
    return Number.isSafeInteger(val) && val >= 0 ? val : null;
  }
  const padded = (fracPart + "0".repeat(scale)).slice(0, scale);
  const combined = `${wholePart}${padded}`;
  const minor = Number.parseInt(combined, 10);
  return Number.isSafeInteger(minor) && minor >= 0 ? minor : null;
}

export function formatRelativeDays(days: number | null | undefined): string {
  if (days === null || days === undefined) return "No date";
  if (days < -1) return `${Math.abs(days)} days overdue`;
  if (days === -1) return "1 day overdue";
  if (days === 0) return "Due today";
  if (days === 1) return "Due tomorrow";
  return `Due in ${days} days`;
}

export function formatDurationDays(days: number): string {
  if (days <= 0) return "0 days";
  if (days >= 365) {
    const years = Math.floor(days / 365);
    const remMonths = Math.floor((days % 365) / 30);
    return remMonths > 0 ? `${years}y ${remMonths}m` : `${years} ${years === 1 ? "year" : "years"}`;
  }
  if (days >= 30) {
    const months = Math.floor(days / 30);
    return `${months} ${months === 1 ? "month" : "months"}`;
  }
  return `${days} days`;
}
