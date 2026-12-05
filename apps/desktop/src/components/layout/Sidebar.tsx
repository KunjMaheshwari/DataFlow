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
      aria-current={active ? "page" : undefined}
      className={cn(
        "group relative w-full flex items-center gap-2.5 h-[32px] px-2.5 rounded-[var(--radius-md)] text-[13px] font-medium",
        "transition-colors duration-[var(--duration-fast)] ease-[var(--ease-standard)]",
        collapsed && "justify-center px-0",
        active
          ? "bg-[var(--bg-active)] text-[var(--text-primary)]"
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
        size={16}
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
      <Tooltip content={item.label} side="right">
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
          "h-[var(--header-height)] flex items-center border-b border-[var(--border-subtle)] px-3",
          collapsed ? "justify-center" : "justify-between"
        )}
      >
        {!collapsed && (
          <div className="flex items-center gap-2 min-w-0">
            <span
              aria-hidden="true"
              className="h-6 w-6 rounded-[6px] bg-[var(--accent)] text-[var(--accent-foreground)] flex items-center justify-center text-xs font-bold tracking-tight shrink-0 shadow-[var(--shadow-xs)]"
            >
              D0
            </span>
            <div className="min-w-0">
              <p className="text-[13px] font-semibold tracking-[-0.015em] text-[var(--text-primary)] truncate leading-none">
                DayFlow Zero
              </p>
              <p className="text-[10px] text-[var(--text-muted)] truncate mt-0.5 leading-none">
                Local-first
              </p>
            </div>
          </div>
        )}

        <Tooltip content={collapsed ? "Expand sidebar (⌘\\)" : "Collapse sidebar (⌘\\)"} side="right">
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
      <nav className="flex-1 overflow-y-auto px-2 py-3 space-y-4">
        {GROUPS.map((group) => {
          const items = NAV_DESTINATIONS.filter((d) => d.group === group.id);
          return (
            <div key={group.id} className="space-y-0.5">
              {!collapsed && (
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
      <div className="px-2 py-2.5 border-t border-[var(--border-subtle)] space-y-1.5">
        <NavItem
          item={settingsItem}
          active={activeRoute === "settings"}
          collapsed={collapsed}
          onSelect={onSelectRoute}
        />

        <div
          className={cn(
            "flex items-center gap-2 px-2.5 py-1.5 rounded-[var(--radius-md)] bg-[var(--bg-elevated)] border border-[var(--border-subtle)]",
            collapsed && "justify-center px-0"
          )}
          title={
            runtime.phase === "ready"
              ? `Local engine online (v${runtime.health?.version ?? "0.1.0"})`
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
