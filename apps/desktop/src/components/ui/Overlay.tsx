import {
  useEffect,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { X } from "lucide-react";
import { cn } from "@/lib/utils";
import { Button, IconButton } from "@/components/ui/Button";

/* Tooltip */
export interface TooltipProps {
  content: string;
  children: ReactNode;
  side?: "top" | "right" | "bottom";
  disabled?: boolean;
  className?: string;
}

export function Tooltip({ content, children, side = "top", disabled, className }: TooltipProps) {
  const [open, setOpen] = useState(false);
  const [coords, setCoords] = useState<{ top: number; left: number } | null>(null);
  const triggerRef = useRef<HTMLSpanElement>(null);

  const show = () => {
    const el = triggerRef.current;
    if (el) {
      const rect = el.getBoundingClientRect();
      if (side === "right") {
        setCoords({ top: rect.top + rect.height / 2, left: rect.right + 8 });
      } else if (side === "bottom") {
        setCoords({ top: rect.bottom + 6, left: rect.left + rect.width / 2 });
      } else {
        setCoords({ top: rect.top - 6, left: rect.left + rect.width / 2 });
      }
    }
    setOpen(true);
  };

  if (disabled) {
    return <>{children}</>;
  }

  const transformClass =
    side === "right"
      ? "-translate-y-1/2"
      : side === "bottom"
        ? "-translate-x-1/2"
        : "-translate-x-1/2 -translate-y-full";

  return (
    <span
      ref={triggerRef}
      className={cn("relative inline-flex", className)}
      onMouseEnter={show}
      onMouseLeave={() => setOpen(false)}
      onFocus={show}
      onBlur={() => setOpen(false)}
    >
      {children}
      {open && coords && (
        <span
          role="tooltip"
          style={{ top: coords.top, left: coords.left }}
          className={cn(
            "pointer-events-none fixed z-[100] whitespace-nowrap px-2.5 py-1 text-[11px] font-medium",
            "bg-[var(--text-primary)] text-[var(--text-inverse)] rounded-[var(--radius-sm)] shadow-[var(--shadow-sm)]",
            "df-animate-fade",
            transformClass
          )}
        >
          {content}
        </span>
      )}
    </span>
  );
}

/* DropdownMenu */
export interface DropdownMenuItem {
  id: string;
  label: string;
  icon?: ReactNode;
  shortcut?: string;
  danger?: boolean;
  onSelect: () => void;
}

export interface DropdownMenuProps {
  trigger: ReactNode;
  items: DropdownMenuItem[];
  align?: "left" | "right";
  label?: string;
}

export function DropdownMenu({ trigger, items, align = "right", label }: DropdownMenuProps) {
  const [open, setOpen] = useState(false);
  const containerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const onPointerDown = (ev: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(ev.target as Node)) {
        setOpen(false);
      }
    };
    const onKeyDown = (ev: KeyboardEvent) => {
      if (ev.key === "Escape") setOpen(false);
    };
    document.addEventListener("mousedown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("mousedown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open]);

  return (
    <div ref={containerRef} className="relative inline-flex">
      <div onClick={() => setOpen((o) => !o)} aria-expanded={open} aria-haspopup="menu">
        {trigger}
      </div>
      {open && (
        <div
          role="menu"
          aria-label={label}
          className={cn(
            "absolute top-full mt-1.5 z-50 min-w-[188px] p-1",
            "bg-[var(--bg-elevated)] border border-[var(--border-default)] rounded-[var(--radius-lg)] shadow-[var(--shadow-md)]",
            "df-animate-dialog",
            align === "right" ? "right-0" : "left-0"
          )}
        >
          {items.map((item) => (
            <button
              key={item.id}
              type="button"
              role="menuitem"
              onClick={() => {
                setOpen(false);
                item.onSelect();
              }}
              className={cn(
                "w-full flex items-center justify-between gap-2 px-2.5 py-1.5 text-[13px] rounded-[var(--radius-sm)] text-left",
                "transition-colors duration-[var(--duration-fast)]",
                item.danger
                  ? "text-[var(--status-error)] hover:bg-[var(--status-error-soft)]"
                  : "text-[var(--text-primary)] hover:bg-[var(--bg-hover)]"
              )}
            >
              <span className="inline-flex items-center gap-2 min-w-0">
                {item.icon && <span className="text-[var(--text-muted)] shrink-0">{item.icon}</span>}
                <span className="truncate">{item.label}</span>
              </span>
              {item.shortcut && (
                <kbd className="text-[11px] font-mono text-[var(--text-muted)]">{item.shortcut}</kbd>
              )}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}

/* Dialog */
export interface DialogProps {
  open: boolean;
  onClose: () => void;
  title: string;
  description?: string;
  children: ReactNode;
  footer?: ReactNode;
  maxWidthClass?: string;
  hideHeader?: boolean;
}

export function Dialog({
  open,
  onClose,
  title,
  description,
  children,
  footer,
  maxWidthClass = "max-w-lg",
  hideHeader = false,
}: DialogProps) {
  useEffect(() => {
    if (!open) return;
    const onKeyDown = (ev: KeyboardEvent) => {
      if (ev.key === "Escape") {
        ev.preventDefault();
        onClose();
      }
    };
    document.addEventListener("keydown", onKeyDown);
    return () => document.removeEventListener("keydown", onKeyDown);
  }, [open, onClose]);

  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-[var(--bg-overlay)] df-animate-fade"
      onMouseDown={(ev) => {
        if (ev.target === ev.currentTarget) onClose();
      }}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-label={title}
        className={cn(
          "w-full max-h-[88vh] flex flex-col bg-[var(--bg-elevated)] border border-[var(--border-default)] rounded-[var(--radius-xl)] shadow-[var(--shadow-lg)] overflow-hidden df-animate-dialog",
          maxWidthClass
        )}
      >
        {!hideHeader && (
          <div className="shrink-0 flex items-start justify-between gap-4 px-5 pt-4 pb-3 border-b border-[var(--border-subtle)]">
            <div className="min-w-0">
              <h2 className="text-[15px] font-semibold tracking-[-0.01em] text-[var(--text-primary)]">
                {title}
              </h2>
              {description && (
                <p className="mt-0.5 text-xs text-[var(--text-muted)]">{description}</p>
              )}
            </div>
            <IconButton label="Close dialog" size="xs" onClick={onClose}>
              <X size={15} />
            </IconButton>
          </div>
        )}
        <div className="flex-1 min-h-0 overflow-y-auto overscroll-contain">{children}</div>
        {footer && (
          <div className="shrink-0 flex items-center justify-end gap-2 px-5 py-3 bg-[var(--bg-secondary)] border-t border-[var(--border-subtle)]">
            {footer}
          </div>
        )}
      </div>
    </div>
  );
}

/* ConfirmDialog */
export interface ConfirmDialogProps {
  open: boolean;
  onClose: () => void;
  onConfirm: () => void;
  title: string;
  description: string;
  confirmLabel?: string;
  cancelLabel?: string;
  danger?: boolean;
}

export function ConfirmDialog({
  open,
  onClose,
  onConfirm,
  title,
  description,
  confirmLabel = "Confirm",
  cancelLabel = "Cancel",
  danger = false,
}: ConfirmDialogProps) {
  return (
    <Dialog
      open={open}
      onClose={onClose}
      title={title}
      maxWidthClass="max-w-sm"
      footer={
        <>
          <Button variant="ghost" size="sm" onClick={onClose}>
            {cancelLabel}
          </Button>
          <Button
            variant={danger ? "danger" : "primary"}
            size="sm"
            onClick={() => {
              onConfirm();
              onClose();
            }}
          >
            {confirmLabel}
          </Button>
        </>
      }
    >
      <p className="px-5 py-4 text-[13px] text-[var(--text-secondary)] leading-relaxed">
        {description}
      </p>
    </Dialog>
  );
}
