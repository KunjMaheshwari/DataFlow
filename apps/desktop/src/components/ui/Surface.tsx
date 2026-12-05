import type { HTMLAttributes, ReactNode } from "react";
import { cn } from "@/lib/utils";

/* Card */
export interface CardProps extends HTMLAttributes<HTMLDivElement> {
  interactive?: boolean;
  padding?: "none" | "sm" | "md" | "lg";
}

const cardPadding = {
  none: "",
  sm: "p-3.5",
  md: "p-4",
  lg: "p-5",
};

export function Card({
  className,
  interactive = false,
  padding = "md",
  children,
  ...props
}: CardProps) {
  return (
    <div
      className={cn(
        "bg-[var(--bg-elevated)] border border-[var(--border-default)] rounded-[var(--radius-lg)] shadow-[var(--shadow-xs)]",
        interactive &&
          "transition-all duration-[var(--duration-fast)] ease-[var(--ease-standard)] hover:border-[var(--border-strong)] hover:shadow-[var(--shadow-sm)]",
        cardPadding[padding],
        className
      )}
      {...props}
    >
      {children}
    </div>
  );
}

/* Badge */
export type BadgeTone = "neutral" | "accent" | "success" | "warning" | "error" | "info";

const badgeTones: Record<BadgeTone, string> = {
  neutral: "bg-[var(--bg-secondary)] text-[var(--text-secondary)] border-[var(--border-subtle)]",
  accent: "bg-[var(--accent-soft)] text-[var(--accent)] border-[var(--accent-border)]",
  success: "bg-[var(--status-success-soft)] text-[var(--status-success)] border-transparent",
  warning: "bg-[var(--status-warning-soft)] text-[var(--status-warning)] border-transparent",
  error: "bg-[var(--status-error-soft)] text-[var(--status-error)] border-transparent",
  info: "bg-[var(--status-info-soft)] text-[var(--status-info)] border-transparent",
};

export function Badge({
  tone = "neutral",
  className,
  children,
}: {
  tone?: BadgeTone;
  className?: string;
  children: ReactNode;
}) {
  return (
    <span
      className={cn(
        "inline-flex items-center gap-1 px-2 py-0.5 text-[11px] font-medium rounded-[var(--radius-pill)] border whitespace-nowrap",
        badgeTones[tone],
        className
      )}
    >
      {children}
    </span>
  );
}

/* Tabs */
export interface TabItem {
  id: string;
  label: string;
  badge?: string;
}

export function Tabs({
  items,
  activeId,
  onChange,
  className,
}: {
  items: TabItem[];
  activeId: string;
  onChange: (id: string) => void;
  className?: string;
}) {
  return (
    <div
      role="tablist"
      className={cn(
        "inline-flex items-center gap-1 p-1 bg-[var(--bg-secondary)] border border-[var(--border-subtle)] rounded-[var(--radius-md)]",
        className
      )}
    >
      {items.map((item) => {
        const active = item.id === activeId;
        return (
          <button
            key={item.id}
            type="button"
            role="tab"
            aria-selected={active}
            onClick={() => onChange(item.id)}
            className={cn(
              "inline-flex items-center gap-1.5 px-3 py-1 text-xs font-medium rounded-[var(--radius-sm)]",
              "transition-all duration-[var(--duration-fast)] ease-[var(--ease-standard)]",
              active
                ? "bg-[var(--bg-elevated)] text-[var(--text-primary)] shadow-[var(--shadow-xs)]"
                : "text-[var(--text-secondary)] hover:text-[var(--text-primary)]"
            )}
          >
            {item.label}
            {item.badge && (
              <span className="text-[10px] text-[var(--text-muted)] font-mono">{item.badge}</span>
            )}
          </button>
        );
      })}
    </div>
  );
}

/* Table */
export interface TableColumn<T> {
  key: string;
  header: string;
  align?: "left" | "right";
  render: (row: T) => ReactNode;
}

export function Table<T>({
  columns,
  rows,
  rowKey,
  className,
}: {
  columns: TableColumn<T>[];
  rows: T[];
  rowKey: (row: T) => string;
  className?: string;
}) {
  return (
    <div
      className={cn(
        "w-full overflow-x-auto border border-[var(--border-default)] rounded-[var(--radius-lg)] bg-[var(--bg-elevated)]",
        className
      )}
    >
      <table className="w-full border-collapse text-left text-[13px]">
        <thead>
          <tr className="border-b border-[var(--border-subtle)] bg-[var(--bg-secondary)]">
            {columns.map((col) => (
              <th
                key={col.key}
                className={cn(
                  "px-3.5 py-2 text-[11px] font-medium uppercase tracking-wider text-[var(--text-muted)]",
                  col.align === "right" && "text-right"
                )}
              >
                {col.header}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr
              key={rowKey(row)}
              className="border-b last:border-b-0 border-[var(--border-subtle)] hover:bg-[var(--bg-hover)] transition-colors duration-[var(--duration-fast)]"
            >
              {columns.map((col) => (
                <td
                  key={col.key}
                  className={cn(
                    "px-3.5 py-2.5 text-[var(--text-primary)]",
                    col.align === "right" && "text-right"
                  )}
                >
                  {col.render(row)}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

/* PageHeader & SectionHeader */
export function PageHeader({
  title,
  description,
  actions,
  badge,
}: {
  title: string;
  description?: string;
  actions?: ReactNode;
  badge?: ReactNode;
}) {
  return (
    <div className="flex flex-wrap items-start justify-between gap-4 pb-5 border-b border-[var(--border-subtle)]">
      <div className="min-w-0 space-y-1">
        <div className="flex items-center gap-2.5">
          <h1 className="text-[22px] font-semibold tracking-[-0.022em] text-[var(--text-primary)] leading-tight">
            {title}
          </h1>
          {badge}
        </div>
        {description && (
          <p className="text-[13px] text-[var(--text-secondary)]">{description}</p>
        )}
      </div>
      {actions && <div className="flex items-center gap-2 shrink-0">{actions}</div>}
    </div>
  );
}

export function SectionHeader({
  title,
  meta,
  action,
}: {
  title: string;
  meta?: string;
  action?: ReactNode;
}) {
  return (
    <div className="flex items-center justify-between gap-2 mb-2.5">
      <div className="flex items-baseline gap-2 min-w-0">
        <h2 className="text-[13px] font-semibold tracking-[-0.008em] text-[var(--text-primary)]">
          {title}
        </h2>
        {meta && <span className="text-xs text-[var(--text-muted)]">{meta}</span>}
      </div>
      {action && <div className="shrink-0">{action}</div>}
    </div>
  );
}
