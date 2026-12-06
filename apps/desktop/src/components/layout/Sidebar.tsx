import { PanelLeftClose, PanelLeftOpen } from "lucide-react";
import { cn } from "@/lib/utils";
import { Tooltip } from "@/components/ui/Overlay";
import { IconButton } from "@/components/ui/Button";
import {
  NAV_DESTINATIONS,
  type NavDestination,
  type NavRouteId,
} from "@/features/navigation/navConfig";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";

export interface NavItemProps {
  item: NavDestination;
  active: boolean;
  collapsed: boolean;
  onSelect: (id: NavRouteId) => void;
}

export function NavItem({ item, active, collapsed, onSelect }: NavItemProps) {
  const Icon = item.icon;

  const button = (
    <button
      type="button"
      onClick={() => onSelect(item.id)}
      aria-label={collapsed ? item.label : undefined}
      aria-current={active ? "page" : undefined}
      className={cn(
        "group relative flex items-center rounded-[var(--radius-md)] text-[13px] font-medium",
        "transition-colors duration-[var(--duration-fast)] ease-[var(--ease-standard)]",
        "focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--accent)]",
        collapsed
          ? "w-10 h-10 justify-center p-0 gap-0 mx-auto"
          : "w-full h-[34px] px-2.5 gap-2.5",
        active
          ? collapsed
            ? "bg-[var(--accent-soft)] text-[var(--accent)] ring-1 ring-inset ring-[var(--accent-border)]"
            : "bg-[var(--bg-active)] text-[var(--text-primary)]"
          : "text-[var(--text-secondary)] hover:bg-[var(--bg-hover)] hover:text-[var(--text-primary)]"
      )}
    >
      {active && !collapsed && (
        <span
          aria-hidden="true"
          className="absolute left-0 top-1.5 bottom-1.5 w-[2.5px] rounded-r bg-[var(--accent)]"
        />
      )}
      <Icon
        size={collapsed ? 18 : 16}
        strokeWidth={active ? 2 : 1.75}
        className={cn(
          "shrink-0 transition-colors",
          active ? "text-[var(--accent)]" : "text-[var(--text-muted)] group-hover:text-[var(--text-primary)]"
        )}
      />
      {!collapsed && (
        <>
          <span className="truncate flex-1 text-left">{item.label}</span>
          {item.badge && (
            <span className="text-[11px] font-mono text-[var(--text-muted)] px-1.5 py-0.2 rounded-[var(--radius-sm)] bg-[var(--bg-elevated)] border border-[var(--border-subtle)]">
              {item.badge}
            </span>
          )}
        </>
      )}
    </button>
  );

  if (collapsed) {
    return (
      <Tooltip content={item.label} side="right" className="w-full flex justify-center">
        {button}
      </Tooltip>
    );
  }
  return button;
}

interface SidebarProps {
  activeRoute: NavRouteId;
  collapsed: boolean;
  onSelectRoute: (id: NavRouteId) => void;
  onToggleCollapse: () => void;
}

const GROUPS: Array<{ id: NavDestination["group"]; label: string }> = [
  { id: "workspace", label: "Workspace" },
  { id: "planning", label: "Planning" },
  { id: "library", label: "Library" },
];

export function Sidebar({
  activeRoute,
  collapsed,
  onSelectRoute,
  onToggleCollapse,
}: SidebarProps) {
  const runtime = useBackendRuntime();
  const settingsItem = NAV_DESTINATIONS.find((d) => d.id === "settings")!;

  return (
    <aside
      aria-label="Primary navigation"
      style={{
        width: collapsed ? "var(--sidebar-width-collapsed)" : "var(--sidebar-width-expanded)",
      }}
      className={cn(
        "shrink-0 h-full flex flex-col bg-[var(--bg-sidebar)] border-r border-[var(--border-subtle)] select-none",
        "transition-[width] duration-[var(--duration-normal)] ease-[var(--ease-standard)]"
      )}
    >
      {/* Brand Row */}
      <div
        className={cn(
          "shrink-0 border-b border-[var(--border-subtle)] flex items-center",
          collapsed
            ? "flex-col justify-center gap-2 py-3 px-2"
            : "h-[var(--header-height)] justify-between gap-2 px-3"
        )}
      >
        <div
          className={cn(
            "flex items-center min-w-0",
            collapsed ? "justify-center" : "gap-2.5"
          )}
        >
          <img
            src="/app-icon.png"
            alt="Kunj’s Productivity App"
            className={cn(
              "aspect-square rounded-[8px] object-contain shrink-0 shadow-[var(--shadow-xs)]",
              collapsed ? "h-8 w-8" : "h-8 w-8"
            )}
          />
          {!collapsed && (
            <div className="min-w-0">
              <p className="text-[13px] font-semibold tracking-[-0.015em] text-[var(--text-primary)] truncate leading-tight">
                Kunj’s Productivity App
              </p>
              <p className="text-[10px] text-[var(--text-muted)] truncate mt-0.5 leading-none">
                Local-first
              </p>
            </div>
          )}
        </div>

        <Tooltip
          content={collapsed ? "Expand sidebar (⌘\\)" : "Collapse sidebar (⌘\\)"}
          side="right"
          className={collapsed ? "w-full flex justify-center" : undefined}
        >
          <IconButton
            label={collapsed ? "Expand sidebar" : "Collapse sidebar"}
            size="xs"
            onClick={onToggleCollapse}
          >
            {collapsed ? <PanelLeftOpen size={15} /> : <PanelLeftClose size={15} />}
          </IconButton>
        </Tooltip>
      </div>

      {/* Grouped Navigation */}
      <nav
        className={cn(
          "flex-1 min-h-0 overflow-y-auto overscroll-contain py-3",
          collapsed ? "px-0 space-y-1.5" : "px-2 space-y-4"
        )}
      >
        {GROUPS.map((group, groupIdx) => {
          const items = NAV_DESTINATIONS.filter((d) => d.group === group.id);
          return (
            <div
              key={group.id}
              className={cn(collapsed ? "flex flex-col items-center gap-1" : "space-y-0.5")}
            >
              {collapsed ? (
                groupIdx > 0 && (
                  <div
                    aria-hidden="true"
                    className="w-6 h-px bg-[var(--border-subtle)] my-1.5"
                  />
                )
              ) : (
                <p className="px-2.5 pb-1 text-[10px] font-semibold uppercase tracking-[0.06em] text-[var(--text-muted)]">
                  {group.label}
                </p>
              )}
              {items.map((item) => (
                <NavItem
                  key={item.id}
                  item={item}
                  active={activeRoute === item.id}
                  collapsed={collapsed}
                  onSelect={onSelectRoute}
                />
              ))}
            </div>
          );
        })}
      </nav>

      {/* Bottom System Section + Live Local Engine Status */}
      <div
        className={cn(
          "shrink-0 py-2.5 border-t border-[var(--border-subtle)] flex flex-col",
          collapsed ? "items-center px-0 gap-2" : "px-2 gap-1.5"
        )}
      >
        <NavItem
          item={settingsItem}
          active={activeRoute === "settings"}
          collapsed={collapsed}
          onSelect={onSelectRoute}
        />

        <div
          className={cn(
            "flex items-center rounded-[var(--radius-md)] bg-[var(--bg-elevated)] border border-[var(--border-subtle)]",
            collapsed ? "w-10 h-8 justify-center p-0" : "gap-2 px-2.5 py-1.5"
          )}
          title={
            runtime.phase === "ready"
              ? `Local engine online (v${runtime.health?.version ?? "1.0.0"})`
              : `Local engine status: ${runtime.phase}`
          }
        >
          <span
            aria-hidden="true"
            className={cn(
              "h-2 w-2 rounded-full shrink-0",
              runtime.phase === "ready"
                ? "bg-[var(--status-success)]"
                : runtime.phase === "disconnected"
                  ? "bg-[var(--status-warning)]"
                  : "bg-[var(--status-error)]"
            )}
          />
          {!collapsed && (
            <div className="min-w-0 flex-1">
              <p className="text-[11px] font-medium text-[var(--text-primary)] truncate leading-tight">
                {runtime.phase === "ready" ? "Local Engine Ready" : "Engine Reconnecting"}
              </p>
              <p className="text-[10px] font-mono text-[var(--text-muted)] truncate leading-tight">
                SQLite v{runtime.health?.dbSchemaVersion ?? "1"} · Offline
              </p>
            </div>
          )}
        </div>
      </div>
    </aside>
  );
}
