import {
  Bell,
  ChevronRight,
  Monitor,
  Moon,
  Plus,
  Search,
  Settings,
  Sun,
} from "lucide-react";
import { Button, IconButton } from "@/components/ui/Button";
import { DropdownMenu, Tooltip } from "@/components/ui/Overlay";
import { getDestination, type NavRouteId } from "@/features/navigation/navConfig";
import { useTheme } from "@/features/theme/ThemeProvider";
import { useSettings } from "@/features/settings/SettingsProvider";
import { useToast } from "@/components/feedback/Feedback";

interface HeaderProps {
  activeRoute: NavRouteId;
  onOpenSearch: () => void;
  onOpenQuickCapture: () => void;
  onSelectRoute: (id: NavRouteId) => void;
}

export function Header({
  activeRoute,
  onOpenSearch,
  onOpenQuickCapture,
  onSelectRoute,
}: HeaderProps) {
  const destination = getDestination(activeRoute);
  const { preference, resolvedTheme, setPreference } = useTheme();
  const { updateCategory } = useSettings();
  const { notify } = useToast();

  const selectTheme = (next: "light" | "dark" | "system") => {
    setPreference(next);
    void updateCategory("appearance", { theme: next }).catch(() => {
      notify({
        title: "Could not save theme",
        description: "Reverted because the local backend could not persist the change.",
        tone: "error",
      });
    });
  };

  const themeIcon =
    preference === "system" ? (
      <Monitor size={15} />
    ) : resolvedTheme === "dark" ? (
      <Moon size={15} />
    ) : (
      <Sun size={15} />
    );

  return (
    <header className="h-[var(--header-height)] shrink-0 flex items-center justify-between gap-3 px-5 bg-[var(--bg-primary)] border-b border-[var(--border-subtle)]">
      {/* Breadcrumb & Page Title */}
      <div className="flex items-center gap-1.5 min-w-0">
        {activeRoute !== "home" && (
          <>
            <button
              type="button"
              onClick={() => onSelectRoute("home")}
              className="text-xs text-[var(--text-muted)] hover:text-[var(--text-primary)] transition-colors"
            >
              {destination.groupLabel}
            </button>
            <ChevronRight size={13} className="text-[var(--text-muted)] shrink-0" />
          </>
        )}
        <span className="text-[14px] font-semibold tracking-[-0.01em] text-[var(--text-primary)] truncate">
          {destination.label}
        </span>
      </div>

      {/* Right Controls */}
      <div className="flex items-center gap-2 shrink-0">
        {/* Global Search Trigger */}
        <button
          type="button"
          onClick={onOpenSearch}
          aria-label="Open global search"
          className="h-[var(--control-height-sm)] w-[180px] sm:w-[220px] px-2.5 flex items-center justify-between gap-2 text-xs text-[var(--text-muted)] bg-[var(--bg-secondary)] border border-[var(--border-default)] rounded-[var(--radius-md)] hover:border-[var(--border-strong)] hover:text-[var(--text-secondary)] transition-colors"
        >
          <span className="inline-flex items-center gap-2 truncate">
            <Search size={13} className="shrink-0" />
            <span className="truncate">Search workspace...</span>
          </span>
          <kbd className="px-1.5 py-0.2 text-[10px] font-mono bg-[var(--bg-elevated)] border border-[var(--border-subtle)] rounded-[4px] text-[var(--text-muted)]">
            ⌘K
          </kbd>
        </button>

        {/* Quick Capture */}
        <Button
          variant="primary"
          size="sm"
          leadingIcon={<Plus size={14} />}
          onClick={onOpenQuickCapture}
        >
          <span className="hidden sm:inline">Capture</span>
        </Button>

        {/* Reminders / Notifications Placeholder */}
        <Tooltip content="Local reminders (Phase 6)" side="bottom">
          <IconButton
            label="Notifications and reminders"
            size="sm"
            onClick={() =>
              notify({
                title: "No active local reminders",
                description: "Native desktop reminder scheduling arrives in Phase 6.",
                tone: "info",
              })
            }
          >
            <Bell size={15} />
          </IconButton>
        </Tooltip>

        {/* Theme Switcher */}
        <DropdownMenu
          label="Theme preference"
          trigger={
            <IconButton label={`Theme: ${preference}`} size="sm">
              {themeIcon}
            </IconButton>
          }
          items={[
            {
              id: "light",
              label: preference === "light" ? "Light (Active)" : "Light",
              icon: <Sun size={14} />,
              onSelect: () => selectTheme("light"),
            },
            {
              id: "dark",
              label: preference === "dark" ? "Dark (Active)" : "Dark",
              icon: <Moon size={14} />,
              onSelect: () => selectTheme("dark"),
            },
            {
              id: "system",
              label: preference === "system" ? "System (Active)" : "System",
              icon: <Monitor size={14} />,
              onSelect: () => selectTheme("system"),
            },
          ]}
        />

        {/* Quick Settings */}
        <Tooltip content="Settings" side="bottom">
          <IconButton
            label="Open settings"
            size="sm"
            onClick={() => onSelectRoute("settings")}
          >
            <Settings size={15} />
          </IconButton>
        </Tooltip>
      </div>
    </header>
  );
}
