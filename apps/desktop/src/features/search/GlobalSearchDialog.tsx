import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  Bell,
  Briefcase,
  Calendar,
  CalendarClock,
  CheckSquare,
  Clock,
  Compass,
  FileText,
  Inbox,
  Search,
  Trash2,
} from "lucide-react";
import { cn } from "@/lib/utils";
import { Dialog } from "@/components/ui/Overlay";
import { SearchInput } from "@/components/ui/Input";
import { Badge } from "@/components/ui/Surface";
import { EmptyState, ErrorState, LoadingState } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import { NAV_DESTINATIONS, type NavRouteId } from "@/features/navigation/navConfig";
import type {
  GlobalSearchEntityType,
  GlobalSearchResultItem,
  RecentSearchItem,
} from "@/lib/api/client";

interface GlobalSearchDialogProps {
  open: boolean;
  onClose: () => void;
  onNavigateRoute?: (route: NavRouteId) => void;
}

const FILTER_TABS = [
  { id: "", label: "All" },
  { id: "TASK", label: "Tasks" },
  { id: "COMMITMENT", label: "Commitments" },
  { id: "CALENDAR_EVENT", label: "Calendar" },
  { id: "INBOX_ITEM", label: "Inbox" },
  { id: "DOCUMENT", label: "Documents" },
  { id: "PERSONAL_ADMIN", label: "Personal Admin" },
  { id: "REMINDER", label: "Reminders" },
];

const LOCAL_RECENT_KEY = "dayflow.search.recent";

function iconForEntity(type: GlobalSearchEntityType) {
  switch (type) {
    case "TASK":
      return CheckSquare;
    case "COMMITMENT":
      return CalendarClock;
    case "CALENDAR_EVENT":
      return Calendar;
    case "REMINDER":
      return Bell;
    case "INBOX_ITEM":
      return Inbox;
    case "DOCUMENT":
      return FileText;
    default:
      return Briefcase;
  }
}

function labelForEntity(type: GlobalSearchEntityType): string {
  return type.replace(/_/g, " ");
}

function readLocalRecent(): RecentSearchItem[] {
  try {
    const raw = window.localStorage.getItem(LOCAL_RECENT_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw) as string[];
    return parsed.map((q, idx) => ({
      id: `local-${idx}`,
      queryText: q,
      lastUsedAt: new Date().toISOString(),
      useCount: 1,
    }));
  } catch {
    return [];
  }
}

export function GlobalSearchDialog({
  open,
  onClose,
  onNavigateRoute,
}: GlobalSearchDialogProps) {
  const { apiClient } = useBackendRuntime();
  const inputRef = useRef<HTMLInputElement>(null);
  const requestSeq = useRef(0);

  const [query, setQuery] = useState("");
  const [typeFilter, setTypeFilter] = useState("");
  const [includeArchived, setIncludeArchived] = useState(false);

  const [results, setResults] = useState<GlobalSearchResultItem[]>([]);
  const [recentSearches, setRecentSearches] = useState<RecentSearchItem[]>([]);
  const [suggestedCategories, setSuggestedCategories] = useState<string[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [activeIndex, setActiveIndex] = useState(0);

  const loadMeta = useCallback(async () => {
    if (apiClient?.listRecentSearches) {
      try {
        const [rec, sug] = await Promise.all([
          apiClient.listRecentSearches(),
          apiClient.getSearchSuggestions?.() ?? Promise.resolve({ recentItems: [], categories: [] }),
        ]);
        setRecentSearches(rec);
        setSuggestedCategories(sug.categories);
        return;
      } catch {
        // Fallback to localStorage below
      }
    }
    setRecentSearches(readLocalRecent());
  }, [apiClient]);

  useEffect(() => {
    if (open) {
      setQuery("");
      setTypeFilter("");
      setIncludeArchived(false);
      setError(null);
      setActiveIndex(0);
      void loadMeta();
      setTimeout(() => inputRef.current?.focus(), 20);
    }
  }, [open, loadMeta]);

  const executeSearch = useCallback(
    async (q: string, types: string, archived: boolean) => {
      const seq = ++requestSeq.current;
      if (!apiClient?.globalSearch) {
        setResults([]);
        setLoading(false);
        return;
      }
      setLoading(true);
      setError(null);
      try {
        const resp = await apiClient.globalSearch({
          q: q.trim() || undefined,
          types: types || undefined,
          includeArchived: archived,
          size: 20,
          sort: q.trim() ? "relevance" : "updatedAt",
          recordRecent: false,
        });
        if (seq !== requestSeq.current) return;
        setResults(resp.results.items);
        setActiveIndex(0);
      } catch (err) {
        if (seq !== requestSeq.current) return;
        setError(err instanceof Error ? err.message : "Search failed.");
        setResults([]);
      } finally {
        if (seq === requestSeq.current) {
          setLoading(false);
        }
      }
    },
    [apiClient, loadMeta]
  );

  // Debounced live search
  useEffect(() => {
    if (!open) return;
    const trimmed = query.trim();
    const delay = trimmed.length > 0 ? 140 : 0;
    const handle = setTimeout(() => {
      void executeSearch(query, typeFilter, includeArchived);
    }, delay);
    return () => clearTimeout(handle);
  }, [open, query, typeFilter, includeArchived, executeSearch]);

  // Quick navigation destinations matching query
  const quickNavItems = useMemo(() => {
    const trimmed = query.trim().toLowerCase();
    const candidates = NAV_DESTINATIONS.filter((d) =>
      ["home", "inbox", "tasks", "commitments", "calendar", "documents", "personal-admin", "settings"].includes(
        d.id
      )
    );
    if (!trimmed) return candidates.slice(0, 5);
    return candidates.filter(
      (d) =>
        d.label.toLowerCase().includes(trimmed) || d.description.toLowerCase().includes(trimmed)
    );
  }, [query]);

  const flatSelectable = useMemo(() => {
    const items: Array<
      | { kind: "result"; item: GlobalSearchResultItem }
      | { kind: "nav"; routeId: NavRouteId; label: string }
    > = [];
    for (const r of results) {
      items.push({ kind: "result", item: r });
    }
    if (!typeFilter) {
      for (const n of quickNavItems) {
        items.push({ kind: "nav", routeId: n.id, label: n.label });
      }
    }
    return items;
  }, [results, quickNavItems, typeFilter]);

  const safeActiveIndex =
    flatSelectable.length > 0 ? Math.min(activeIndex, flatSelectable.length - 1) : 0;

  const handleSelectEntry = useCallback(
    (entry: (typeof flatSelectable)[number]) => {
      const submittedQuery = query.trim();
      if (submittedQuery.length >= 2 && apiClient?.globalSearch) {
        void apiClient
          .globalSearch({ q: submittedQuery, size: 1, recordRecent: true })
          .catch(() => {});
      }
      if (entry.kind === "result") {
        onNavigateRoute?.(entry.item.routeId as NavRouteId);
      } else {
        onNavigateRoute?.(entry.routeId);
      }
      onClose();
    },
    [apiClient, query, onNavigateRoute, onClose]
  );

  const handleKeyDown = (ev: React.KeyboardEvent) => {
    if (flatSelectable.length === 0) return;
    if (ev.key === "ArrowDown") {
      ev.preventDefault();
      setActiveIndex((prev) => (prev + 1) % flatSelectable.length);
    } else if (ev.key === "ArrowUp") {
      ev.preventDefault();
      setActiveIndex((prev) => (prev - 1 + flatSelectable.length) % flatSelectable.length);
    } else if (ev.key === "Enter") {
      ev.preventDefault();
      const target = flatSelectable[safeActiveIndex];
      if (target) handleSelectEntry(target);
    }
  };

  const handleClearRecent = async () => {
    try {
      await apiClient?.clearRecentSearches?.();
    } catch {
      // Ignore
    }
    try {
      window.localStorage.removeItem(LOCAL_RECENT_KEY);
    } catch {
      // Ignore
    }
    setRecentSearches([]);
  };

  const trimmed = query.trim();

  return (
    <Dialog
      open={open}
      onClose={onClose}
      title="Global Search"
      hideHeader
      maxWidthClass="max-w-2xl"
    >
      <div onKeyDown={handleKeyDown}>
        <div className="p-3 border-b border-[var(--border-subtle)] space-y-2.5">
          <SearchInput
            ref={inputRef}
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            onClear={() => setQuery("")}
            placeholder="Search tasks, commitments, bills, documents, calendar, and inbox..."
            shortcutHint="ESC"
            aria-label="Search workspace"
          />

          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-1" role="group" aria-label="Filter by module">
              {FILTER_TABS.map((f) => {
                const active = typeFilter === f.id;
                return (
                  <button
                    key={f.id || "all"}
                    type="button"
                    onClick={() => setTypeFilter(f.id)}
                    className={cn(
                      "px-2 py-0.5 text-[11px] font-medium rounded-[var(--radius-pill)] border transition-colors",
                      active
                        ? "bg-[var(--accent-soft)] text-[var(--accent)] border-[var(--accent-border)]"
                        : "bg-[var(--bg-secondary)] text-[var(--text-secondary)] border-[var(--border-subtle)] hover:text-[var(--text-primary)]"
                    )}
                  >
                    {f.label}
                  </button>
                );
              })}
            </div>
            <label className="inline-flex items-center gap-1.5 text-[11px] text-[var(--text-muted)] cursor-pointer select-none">
              <input
                type="checkbox"
                checked={includeArchived}
                onChange={(e) => setIncludeArchived(e.target.checked)}
                className="rounded border-[var(--border-default)]"
              />
              Archived
            </label>
          </div>
        </div>

        <div className="max-h-[400px] overflow-y-auto p-3 space-y-4">
          {!trimmed && recentSearches.length > 0 && (
            <div className="space-y-1.5">
              <div className="flex items-center justify-between px-2">
                <p className="text-[11px] font-semibold uppercase tracking-wider text-[var(--text-muted)]">
                  Recent Searches
                </p>
                <button
                  type="button"
                  onClick={() => void handleClearRecent()}
                  className="inline-flex items-center gap-1 text-[11px] text-[var(--text-muted)] hover:text-[var(--text-primary)]"
                >
                  <Trash2 size={11} />
                  Clear
                </button>
              </div>
              <div className="flex flex-wrap gap-1.5 px-2">
                {recentSearches.map((rec) => (
                  <button
                    key={rec.id}
                    type="button"
                    onClick={() => setQuery(rec.queryText)}
                    className="inline-flex items-center gap-1.5 px-2.5 py-1 text-xs rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] text-[var(--text-secondary)] hover:text-[var(--text-primary)] hover:border-[var(--border-strong)] transition-colors"
                  >
                    <Clock size={11} className="text-[var(--text-muted)]" />
                    {rec.queryText}
                  </button>
                ))}
              </div>
            </div>
          )}

          {!trimmed && suggestedCategories.length > 0 && (
            <div className="space-y-1.5">
              <p className="px-2 text-[11px] font-semibold uppercase tracking-wider text-[var(--text-muted)]">
                Categories
              </p>
              <div className="flex flex-wrap gap-1.5 px-2">
                {suggestedCategories.slice(0, 6).map((cat) => (
                  <button
                    key={cat}
                    type="button"
                    onClick={() => setQuery(cat)}
                    className="px-2 py-0.5 text-[11px] rounded-[var(--radius-pill)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] text-[var(--text-secondary)] hover:text-[var(--text-primary)]"
                  >
                    {cat}
                  </button>
                ))}
              </div>
            </div>
          )}

          {loading ? (
            <LoadingState label="Searching local index..." />
          ) : error ? (
            <ErrorState
              title="Search unavailable"
              message={error}
              onRetry={() => void executeSearch(query, typeFilter, includeArchived)}
            />
          ) : results.length === 0 && (trimmed.length > 0 || quickNavItems.length === 0) ? (
            <EmptyState
              icon={<Search size={18} />}
              title={trimmed ? `No results for "${query}"` : "No indexed records yet"}
              description="Try a different keyword, clear filters, or include archived items."
            />
          ) : (
            <div className="space-y-3">
              {results.length > 0 && (
                <div className="space-y-1">
                  <p className="px-2 text-[11px] font-semibold uppercase tracking-wider text-[var(--text-muted)]">
                    {trimmed ? `Results (${results.length})` : "Recent Records"}
                  </p>
                  {results.map((item, idx) => {
                    const Icon = iconForEntity(item.entityType);
                    const selected = idx === safeActiveIndex;
                    return (
                      <button
                        key={`${item.entityType}-${item.entityId}`}
                        type="button"
                        onClick={() => handleSelectEntry({ kind: "result", item })}
                        onMouseEnter={() => setActiveIndex(idx)}
                        className={cn(
                          "w-full flex items-center gap-3 px-2.5 py-2 rounded-[var(--radius-md)] text-left transition-colors",
                          selected ? "bg-[var(--bg-active)]" : "hover:bg-[var(--bg-hover)]"
                        )}
                      >
                        <Icon size={15} className="text-[var(--accent)] shrink-0" />
                        <div className="min-w-0 flex-1">
                          <div className="flex items-center gap-2">
                            <p className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                              {item.title}
                            </p>
                            <Badge tone="neutral">{labelForEntity(item.entityType)}</Badge>
                            {item.archived && <Badge tone="warning">ARCHIVED</Badge>}
                          </div>
                          {(item.snippet || item.category || item.status || item.relevantDate) && (
                            <p className="text-[11px] text-[var(--text-muted)] truncate mt-0.5">
                              {[item.snippet, item.category, item.status, item.relevantDate]
                                .filter(Boolean)
                                .join(" · ")}
                            </p>
                          )}
                        </div>
                      </button>
                    );
                  })}
                </div>
              )}

              {!typeFilter && quickNavItems.length > 0 && (
                <div className="space-y-1">
                  <p className="px-2 text-[11px] font-semibold uppercase tracking-wider text-[var(--text-muted)]">
                    Quick Navigation
                  </p>
                  {quickNavItems.map((nav, navIdx) => {
                    const flatIdx = results.length + navIdx;
                    const selected = flatIdx === safeActiveIndex;
                    return (
                      <button
                        key={nav.id}
                        type="button"
                        onClick={() =>
                          handleSelectEntry({ kind: "nav", routeId: nav.id, label: nav.label })
                        }
                        onMouseEnter={() => setActiveIndex(flatIdx)}
                        className={cn(
                          "w-full flex items-center gap-3 px-2.5 py-1.5 rounded-[var(--radius-md)] text-left transition-colors",
                          selected ? "bg-[var(--bg-active)]" : "hover:bg-[var(--bg-hover)]"
                        )}
                      >
                        <Compass size={14} className="text-[var(--text-muted)] shrink-0" />
                        <span className="text-xs font-medium text-[var(--text-primary)]">
                          Go to {nav.label}
                        </span>
                      </button>
                    );
                  })}
                </div>
              )}
            </div>
          )}
        </div>

        <div className="px-4 py-2.5 bg-[var(--bg-secondary)] border-t border-[var(--border-subtle)] flex items-center justify-between text-[11px] text-[var(--text-muted)]">
          <span>Offline SQLite FTS5 Search</span>
          <span>
            <kbd className="font-mono">↑↓</kbd> navigate · <kbd className="font-mono">↵</kbd> open ·{" "}
            <kbd className="font-mono">ESC</kbd> close
          </span>
        </div>
      </div>
    </Dialog>
  );
}
