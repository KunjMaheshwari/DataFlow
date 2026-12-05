import { forwardRef, type SelectHTMLAttributes } from "react";
import { Check, ChevronDown } from "lucide-react";
import { cn } from "@/lib/utils";

/* Select */
export interface SelectOption {
  value: string;
  label: string;
}

export interface SelectProps extends SelectHTMLAttributes<HTMLSelectElement> {
  options: SelectOption[];
}

export const Select = forwardRef<HTMLSelectElement, SelectProps>(
  ({ className, options, ...props }, ref) => (
    <div className="relative inline-flex items-center w-full">
      <select
        ref={ref}
        className={cn(
          "w-full appearance-none h-[var(--control-height-md)] pl-3 pr-8 text-[13px]",
          "bg-[var(--bg-elevated)] text-[var(--text-primary)] border border-[var(--border-default)] rounded-[var(--radius-md)]",
          "transition-colors duration-[var(--duration-fast)] hover:border-[var(--border-strong)] focus:border-[var(--accent)]",
          "disabled:opacity-50",
          className
        )}
        {...props}
      >
        {options.map((opt) => (
          <option key={opt.value} value={opt.value}>
            {opt.label}
          </option>
        ))}
      </select>
      <ChevronDown
        size={14}
        aria-hidden="true"
        className="pointer-events-none absolute right-2.5 text-[var(--text-muted)]"
      />
    </div>
  )
);
Select.displayName = "Select";

/* Checkbox */
export interface CheckboxProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  label?: string;
  disabled?: boolean;
  id?: string;
  className?: string;
}

export function Checkbox({ checked, onChange, label, disabled, id, className }: CheckboxProps) {
  return (
    <label
      htmlFor={id}
      className={cn(
        "inline-flex items-center gap-2 select-none text-[13px] text-[var(--text-primary)]",
        disabled ? "opacity-50 cursor-not-allowed" : "cursor-pointer",
        className
      )}
    >
      <button
        id={id}
        type="button"
        role="checkbox"
        aria-checked={checked}
        disabled={disabled}
        onClick={() => onChange(!checked)}
        className={cn(
          "h-4 w-4 shrink-0 rounded-[4px] border flex items-center justify-center",
          "transition-colors duration-[var(--duration-fast)] ease-[var(--ease-standard)]",
          checked
            ? "bg-[var(--accent)] border-[var(--accent)] text-[var(--accent-foreground)]"
            : "bg-[var(--bg-elevated)] border-[var(--border-strong)] hover:border-[var(--accent)]"
        )}
      >
        {checked && <Check size={11} strokeWidth={3} />}
      </button>
      {label && <span>{label}</span>}
    </label>
  );
}

/* Switch */
export interface SwitchProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  label?: string;
  disabled?: boolean;
  id?: string;
}

export function Switch({ checked, onChange, label, disabled, id }: SwitchProps) {
  return (
    <label
      htmlFor={id}
      className={cn(
        "inline-flex items-center gap-2.5 select-none text-[13px] text-[var(--text-primary)]",
        disabled ? "opacity-50 cursor-not-allowed" : "cursor-pointer"
      )}
    >
      <button
        id={id}
        type="button"
        role="switch"
        aria-checked={checked}
        disabled={disabled}
        onClick={() => onChange(!checked)}
        className={cn(
          "relative inline-flex h-5 w-9 shrink-0 items-center rounded-full border border-transparent",
          "transition-colors duration-[var(--duration-fast)] ease-[var(--ease-standard)]",
          checked ? "bg-[var(--accent)]" : "bg-[var(--border-strong)]"
        )}
      >
        <span
          className={cn(
            "inline-block h-3.5 w-3.5 rounded-full bg-[var(--bg-elevated)] shadow-[var(--shadow-xs)]",
            "transition-transform duration-[var(--duration-fast)] ease-[var(--ease-standard)]",
            checked ? "translate-x-[18px]" : "translate-x-[2px]"
          )}
        />
      </button>
      {label && <span>{label}</span>}
    </label>
  );
}

/* RadioGroup */
export interface RadioOption {
  value: string;
  label: string;
  description?: string;
}

export interface RadioGroupProps {
  name: string;
  value: string;
  onChange: (value: string) => void;
  options: RadioOption[];
  orientation?: "horizontal" | "vertical";
  className?: string;
}

export function RadioGroup({
  name,
  value,
  onChange,
  options,
  orientation = "vertical",
  className,
}: RadioGroupProps) {
  return (
    <div
      role="radiogroup"
      aria-label={name}
      className={cn(
        "flex",
        orientation === "horizontal" ? "flex-row flex-wrap gap-2" : "flex-col gap-2",
        className
      )}
    >
      {options.map((opt) => {
        const selected = opt.value === value;
        return (
          <button
            key={opt.value}
            type="button"
            role="radio"
            aria-checked={selected}
            onClick={() => onChange(opt.value)}
            className={cn(
              "flex items-center gap-2.5 px-3 py-2 rounded-[var(--radius-md)] border text-left",
              "transition-colors duration-[var(--duration-fast)] ease-[var(--ease-standard)]",
              selected
                ? "bg-[var(--accent-soft)] border-[var(--accent-border)] text-[var(--text-primary)]"
                : "bg-[var(--bg-elevated)] border-[var(--border-default)] text-[var(--text-secondary)] hover:bg-[var(--bg-hover)]"
            )}
          >
            <span
              className={cn(
                "h-3.5 w-3.5 rounded-full border flex items-center justify-center shrink-0",
                selected ? "border-[var(--accent)]" : "border-[var(--border-strong)]"
              )}
            >
              {selected && <span className="h-2 w-2 rounded-full bg-[var(--accent)]" />}
            </span>
            <span className="min-w-0">
              <span className="block text-[13px] font-medium text-[var(--text-primary)]">
                {opt.label}
              </span>
              {opt.description && (
                <span className="block text-xs text-[var(--text-muted)]">{opt.description}</span>
              )}
            </span>
          </button>
        );
      })}
    </div>
  );
}
