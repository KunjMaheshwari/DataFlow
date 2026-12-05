import { useEffect, useState, type ReactNode } from "react";
import { Sidebar } from "@/components/layout/Sidebar";
import { Header } from "@/components/layout/Header";
import type { NavRouteId } from "@/features/navigation/navConfig";

const SIDEBAR_STORAGE_KEY = "dayflow.sidebar.collapsed";

interface AppShellProps {
  activeRoute: NavRouteId;
  onSelectRoute: (id: NavRouteId) => void;
  onOpenSearch: () => void;
  onOpenQuickCapture: () => void;
  children: ReactNode;
}

export function AppShell({
  activeRoute,
  onSelectRoute,
  onOpenSearch,
  onOpenQuickCapture,
  children,
}: AppShellProps) {
  const [collapsed, setCollapsed] = useState<boolean>(() => {
    try {
      return window.localStorage.getItem(SIDEBAR_STORAGE_KEY) === "true";
    } catch {
      return false;
    }
  });

  const toggleCollapse = () => {
    setCollapsed((prev) => {
      const next = !prev;
      try {
        window.localStorage.setItem(SIDEBAR_STORAGE_KEY, String(next));
      } catch {
        // Ignore
      }
      return next;
    });
  };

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
  }, [onOpenQuickCapture, onOpenSearch]);

  return (
    <div className="h-screen w-screen overflow-hidden flex bg-[var(--bg-primary)] text-[var(--text-primary)]">
      <Sidebar
        activeRoute={activeRoute}
        collapsed={collapsed}
        onSelectRoute={onSelectRoute}
        onToggleCollapse={toggleCollapse}
      />
      <div className="flex-1 min-w-0 flex flex-col h-full overflow-hidden">
        <Header
          activeRoute={activeRoute}
          onOpenSearch={onOpenSearch}
          onOpenQuickCapture={onOpenQuickCapture}
          onSelectRoute={onSelectRoute}
        />
        <main className="flex-1 overflow-y-auto overflow-x-hidden">
          <div className="mx-auto w-full max-w-[var(--content-max-width)] px-6 py-6">
            {children}
          </div>
        </main>
      </div>
    </div>
  );
}
