import {
  forwardRef,
  type InputHTMLAttributes,
  type TextareaHTMLAttributes,
} from "react";
import { Search, X } from "lucide-react";
import { cn } from "@/lib/utils";

const baseFieldClass =
  "w-full bg-[var(--bg-elevated)] text-[var(--text-primary)] placeholder:text-[var(--text-muted)] " +
  "border border-[var(--border-default)] rounded-[var(--radius-md)] " +
  "transition-colors duration-[var(--duration-fast)] ease-[var(--ease-standard)] " +
  "hover:border-[var(--border-strong)] focus:border-[var(--accent)] " +
  "disabled:opacity-50 disabled:bg-[var(--bg-secondary)]";

export interface InputProps extends InputHTMLAttributes<HTMLInputElement> {
  error?: string;
}

export const Input = forwardRef<HTMLInputElement, InputProps>(
  ({ className, error, ...props }, ref) => (
    <input
      ref={ref}
      aria-invalid={Boolean(error) || undefined}
      className={cn(
        baseFieldClass,
        "h-[var(--control-height-md)] px-3 text-[13px]",
        error && "border-[var(--status-error)]",
        className
      )}
      {...props}
    />
  )
);
Input.displayName = "Input";

export interface TextareaProps extends TextareaHTMLAttributes<HTMLTextAreaElement> {
  error?: string;
}

export const Textarea = forwardRef<HTMLTextAreaElement, TextareaProps>(
  ({ className, error, ...props }, ref) => (
    <textarea
      ref={ref}
      aria-invalid={Boolean(error) || undefined}
      className={cn(
        baseFieldClass,
        "min-h-[84px] p-3 text-[13px] resize-y leading-relaxed",
        error && "border-[var(--status-error)]",
        className
      )}
      {...props}
    />
  )
);
Textarea.displayName = "Textarea";

export interface SearchInputProps extends Omit<InputHTMLAttributes<HTMLInputElement>, "type"> {
  onClear?: () => void;
  shortcutHint?: string;
}

export const SearchInput = forwardRef<HTMLInputElement, SearchInputProps>(
  ({ className, value, onClear, shortcutHint, ...props }, ref) => {
    const hasValue = typeof value === "string" && value.length > 0;
    return (
      <div className="relative flex items-center w-full">
        <Search
          size={15}
          aria-hidden="true"
          className="pointer-events-none absolute left-3 text-[var(--text-muted)]"
        />
        <input
          ref={ref}
          type="search"
          value={value}
          className={cn(
            baseFieldClass,
            "h-[var(--control-height-md)] pl-9 pr-14 text-[13px] [&::-webkit-search-cancel-button]:appearance-none",
            className
          )}
          {...props}
        />
        <div className="absolute right-2 flex items-center gap-1">
          {hasValue && onClear && (
            <button
              type="button"
              onClick={onClear}
              aria-label="Clear search"
              className="p-1 rounded-[var(--radius-sm)] text-[var(--text-muted)] hover:text-[var(--text-primary)] hover:bg-[var(--bg-hover)]"
            >
              <X size={13} />
            </button>
          )}
          {!hasValue && shortcutHint && (
            <kbd className="px-1.5 py-0.5 text-[11px] font-mono text-[var(--text-muted)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] rounded-[var(--radius-sm)]">
              {shortcutHint}
            </kbd>
          )}
        </div>
      </div>
    );
  }
);
SearchInput.displayName = "SearchInput";
