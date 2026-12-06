import { useCallback, useEffect, useRef, useState, type ReactNode } from "react";
import { Sidebar } from "@/components/layout/Sidebar";
import { Header } from "@/components/layout/Header";
import { useSettings } from "@/features/settings/SettingsProvider";
import type { NavRouteId } from "@/features/navigation/navConfig";

const SIDEBAR_STORAGE_KEY = "dayflow.sidebar.collapsed";

interface AppShellProps {
  activeRoute: NavRouteId;
  onSelectRoute: (id: NavRouteId) => void;
  onOpenSearch: () => void;
  onOpenQuickCapture: () => void;
  onOpenNotifications?: () => void;
  unreadNotificationCount?: number;
  children: ReactNode;
}

export function AppShell({
  activeRoute,
  onSelectRoute,
  onOpenSearch,
  onOpenQuickCapture,
  onOpenNotifications,
  unreadNotificationCount = 0,
  children,
}: AppShellProps) {
  const { settings, updateCategory } = useSettings();
  const mainScrollRef = useRef<HTMLElement>(null);
  const [collapsed, setCollapsed] = useState<boolean>(() => {
    try {
      return window.localStorage.getItem(SIDEBAR_STORAGE_KEY) === "true";
    } catch {
      return false;
    }
  });

  // Sync sidebar state when hydrated from SQLite backend
  useEffect(() => {
    setCollapsed(settings.appearance.sidebarCollapsed);
    try {
      window.localStorage.setItem(
        SIDEBAR_STORAGE_KEY,
        String(settings.appearance.sidebarCollapsed)
      );
    } catch {
      // Ignore
    }
  }, [settings.appearance.sidebarCollapsed]);

  const toggleCollapse = useCallback(() => {
    const next = !collapsed;
    setCollapsed(next);
    try {
      window.localStorage.setItem(SIDEBAR_STORAGE_KEY, String(next));
    } catch {
      // Ignore
    }
    void updateCategory("appearance", { sidebarCollapsed: next }).catch(() => {});
  }, [collapsed, updateCategory]);

  // Global keyboard shortcuts: Cmd/Ctrl+K (Search), Cmd/Ctrl+J (Quick Capture), Cmd/Ctrl+\ (Sidebar)
  useEffect(() => {
    const onKeyDown = (ev: KeyboardEvent) => {
      const mod = ev.metaKey || ev.ctrlKey;
      if (!mod) return;

      if (ev.key.toLowerCase() === "k") {
        ev.preventDefault();
        onOpenSearch();
      } else if (ev.key.toLowerCase() === "j") {
        ev.preventDefault();
        onOpenQuickCapture();
      } else if (ev.key === "\\") {
        ev.preventDefault();
        toggleCollapse();
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [onOpenQuickCapture, onOpenSearch, toggleCollapse]);

  // Reset main scroll position when switching top-level routes
  useEffect(() => {
    if (mainScrollRef.current) {
      mainScrollRef.current.scrollTop = 0;
    }
  }, [activeRoute]);

  return (
    <div className="h-screen w-screen overflow-hidden flex bg-[var(--bg-primary)] text-[var(--text-primary)]">
      <Sidebar
        activeRoute={activeRoute}
        collapsed={collapsed}
        onSelectRoute={onSelectRoute}
        onToggleCollapse={toggleCollapse}
      />
      <div className="flex-1 min-w-0 min-h-0 flex flex-col h-full overflow-hidden">
        <Header
          activeRoute={activeRoute}
          onOpenSearch={onOpenSearch}
          onOpenQuickCapture={onOpenQuickCapture}
          onOpenNotifications={onOpenNotifications}
          unreadNotificationCount={unreadNotificationCount}
          onSelectRoute={onSelectRoute}
        />
        <main
          ref={mainScrollRef}
          id="app-main-scroll"
          className="flex-1 min-h-0 overflow-y-auto overflow-x-hidden overscroll-contain scroll-smooth"
        >
          <div className="mx-auto w-full max-w-[var(--content-max-width)] px-6 pt-6 pb-12">
            {children}
          </div>
        </main>
      </div>
    </div>
  );
}
