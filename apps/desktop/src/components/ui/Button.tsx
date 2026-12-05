import { forwardRef, type ButtonHTMLAttributes, type ReactNode } from "react";
import { cn } from "@/lib/utils";

export type ButtonVariant = "primary" | "secondary" | "outline" | "ghost" | "danger";
export type ButtonSize = "xs" | "sm" | "md" | "lg";

export interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant;
  size?: ButtonSize;
  leadingIcon?: ReactNode;
  trailingIcon?: ReactNode;
}

const variantStyles: Record<ButtonVariant, string> = {
  primary:
    "bg-[var(--accent)] text-[var(--accent-foreground)] border border-transparent hover:bg-[var(--accent-hover)] shadow-[var(--shadow-xs)] active:translate-y-[0.5px]",
  secondary:
    "bg-[var(--bg-secondary)] text-[var(--text-primary)] border border-[var(--border-default)] hover:bg-[var(--bg-hover)] active:translate-y-[0.5px]",
  outline:
    "bg-[var(--bg-elevated)] text-[var(--text-primary)] border border-[var(--border-default)] hover:border-[var(--border-strong)] hover:bg-[var(--bg-hover)] shadow-[var(--shadow-xs)] active:translate-y-[0.5px]",
  ghost:
    "bg-transparent text-[var(--text-secondary)] border border-transparent hover:text-[var(--text-primary)] hover:bg-[var(--bg-hover)]",
  danger:
    "bg-[var(--status-error)] text-[var(--text-inverse)] border border-transparent hover:opacity-90 active:translate-y-[0.5px]",
};

const sizeStyles: Record<ButtonSize, string> = {
  xs: "h-[var(--control-height-xs)] px-2 text-xs gap-1 rounded-[var(--radius-sm)]",
  sm: "h-[var(--control-height-sm)] px-2.5 text-[13px] gap-1.5 rounded-[var(--radius-md)]",
  md: "h-[var(--control-height-md)] px-3.5 text-[13px] gap-2 rounded-[var(--radius-md)]",
  lg: "h-[var(--control-height-lg)] px-4 text-sm gap-2 rounded-[var(--radius-lg)]",
};

export const Button = forwardRef<HTMLButtonElement, ButtonProps>(
  (
    {
      className,
      variant = "secondary",
      size = "md",
      leadingIcon,
      trailingIcon,
      disabled,
      children,
      type = "button",
      ...props
    },
    ref
  ) => (
    <button
      ref={ref}
      type={type}
      disabled={disabled}
      className={cn(
        "inline-flex items-center justify-center font-medium select-none whitespace-nowrap",
        "transition-all duration-[var(--duration-fast)] ease-[var(--ease-standard)]",
        "disabled:opacity-45 disabled:pointer-events-none",
        variantStyles[variant],
        sizeStyles[size],
        className
      )}
      {...props}
    >
      {leadingIcon && <span className="shrink-0 inline-flex items-center">{leadingIcon}</span>}
      {children}
      {trailingIcon && <span className="shrink-0 inline-flex items-center">{trailingIcon}</span>}
    </button>
  )
);
Button.displayName = "Button";

export interface IconButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  label: string;
  variant?: Exclude<ButtonVariant, "primary">;
  size?: ButtonSize;
  children: ReactNode;
}

const iconSizeMap: Record<ButtonSize, string> = {
  xs: "h-[var(--control-height-xs)] w-[var(--control-height-xs)] rounded-[var(--radius-sm)]",
  sm: "h-[var(--control-height-sm)] w-[var(--control-height-sm)] rounded-[var(--radius-md)]",
  md: "h-[var(--control-height-md)] w-[var(--control-height-md)] rounded-[var(--radius-md)]",
  lg: "h-[var(--control-height-lg)] w-[var(--control-height-lg)] rounded-[var(--radius-lg)]",
};

export const IconButton = forwardRef<HTMLButtonElement, IconButtonProps>(
  ({ className, label, variant = "ghost", size = "sm", type = "button", children, ...props }, ref) => (
    <button
      ref={ref}
      type={type}
      aria-label={label}
      title={label}
      className={cn(
        "inline-flex items-center justify-center shrink-0 select-none",
        "transition-colors duration-[var(--duration-fast)] ease-[var(--ease-standard)]",
        "disabled:opacity-45 disabled:pointer-events-none",
        variantStyles[variant],
        iconSizeMap[size],
        className
      )}
      {...props}
    >
      {children}
    </button>
  )
);
IconButton.displayName = "IconButton";
