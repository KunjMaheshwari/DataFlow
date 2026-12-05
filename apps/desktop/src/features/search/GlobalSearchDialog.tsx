import { useEffect, useRef, useState } from "react";
import {
  CalendarClock,
  CheckSquare,
  Clock,
  FileText,
  Search,
} from "lucide-react";
import { Dialog } from "@/components/ui/Overlay";
import { SearchInput } from "@/components/ui/Input";
import { Badge } from "@/components/ui/Surface";
import { EmptyState, LoadingState } from "@/components/feedback/Feedback";
import { useToast } from "@/components/feedback/Feedback";

interface GlobalSearchDialogProps {
  open: boolean;
  onClose: () => void;
}

const RECENT_SEARCHES = [
  "quarterly budget",
  "dental insurance receipt",
  "design review agenda",
];

const MOCK_RESULTS = [
  {
    id: "r-1",
    group: "Tasks",
    title: "Review quarterly household budget & utility renewals",
    meta: "Personal Admin · Due 11:30 AM",
    icon: CheckSquare,
  },
  {
    id: "r-2",
    group: "Tasks",
    title: "Prepare agenda notes for Tuesday design review",
    meta: "Work · High Priority",
    icon: CheckSquare,
  },
  {
    id: "r-3",
    group: "Commitments",
    title: "Quarterly Tax Estimate Payment",
    meta: "Tomorrow · 9:00 AM",
    icon: CalendarClock,
  },
  {
    id: "r-4",
    group: "Documents",
    title: "Dental_Insurance_Receipt_2026.pdf",
    meta: "Local Vault · Preview Entry",
    icon: FileText,
  },
];

export function GlobalSearchDialog({ open, onClose }: GlobalSearchDialogProps) {
  const [query, setQuery] = useState("");
  const [simulatingLoad, setSimulatingLoad] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);
  const { notify } = useToast();

  useEffect(() => {
    if (open) {
      setQuery("");
      setSimulatingLoad(false);
      setTimeout(() => inputRef.current?.focus(), 20);
    }
  }, [open]);

  const handleQueryChange = (next: string) => {
    setQuery(next);
    if (next.trim().length > 0) {
      setSimulatingLoad(true);
      setTimeout(() => setSimulatingLoad(false), 120);
    } else {
      setSimulatingLoad(false);
    }
  };

  const trimmed = query.trim().toLowerCase();
  const filtered = trimmed
    ? MOCK_RESULTS.filter(
        (r) =>
          r.title.toLowerCase().includes(trimmed) ||
          r.meta.toLowerCase().includes(trimmed) ||
          r.group.toLowerCase().includes(trimmed)
      )
    : MOCK_RESULTS;

  const grouped = filtered.reduce<Record<string, typeof MOCK_RESULTS>>((acc, item) => {
    (acc[item.group] ??= []).push(item);
    return acc;
  }, {});

  return (
    <Dialog
      open={open}
      onClose={onClose}
      title="Global Search"
      hideHeader
      maxWidthClass="max-w-xl"
    >
      <div className="p-3 border-b border-[var(--border-subtle)] flex items-center gap-2">
        <SearchInput
          ref={inputRef}
          value={query}
          onChange={(e) => handleQueryChange(e.target.value)}
          onClear={() => setQuery("")}
          placeholder="Search tasks, commitments, notes, and documents..."
          shortcutHint="ESC"
          aria-label="Search workspace"
        />
      </div>

      <div className="max-h-[380px] overflow-y-auto p-3 space-y-4">
        {!trimmed && (
          <div className="space-y-1.5">
            <p className="px-2 text-[11px] font-semibold uppercase tracking-wider text-[var(--text-muted)]">
              Recent Searches
            </p>
            <div className="flex flex-wrap gap-1.5 px-2">
              {RECENT_SEARCHES.map((term) => (
                <button
                  key={term}
                  type="button"
                  onClick={() => handleQueryChange(term)}
                  className="inline-flex items-center gap-1.5 px-2.5 py-1 text-xs rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] text-[var(--text-secondary)] hover:text-[var(--text-primary)] hover:border-[var(--border-strong)] transition-colors"
                >
                  <Clock size={11} className="text-[var(--text-muted)]" />
                  {term}
                </button>
              ))}
            </div>
          </div>
        )}

        {simulatingLoad ? (
          <LoadingState label="Searching preview index..." />
        ) : filtered.length === 0 ? (
          <EmptyState
            icon={<Search size={18} />}
            title={`No results for "${query}"`}
            description="SQLite FTS5 full-text search across local tasks, notes, and OCR documents arrives in Phase 8."
          />
        ) : (
          <div className="space-y-3">
            {Object.entries(grouped).map(([groupName, items]) => (
              <div key={groupName} className="space-y-1">
                <div className="flex items-center justify-between px-2">
                  <p className="text-[11px] font-semibold uppercase tracking-wider text-[var(--text-muted)]">
                    {groupName}
                  </p>
                  <Badge tone="neutral">Preview</Badge>
                </div>
                {items.map((item) => {
                  const Icon = item.icon;
                  return (
                    <button
                      key={item.id}
                      type="button"
                      onClick={() => {
                        notify({
                          title: item.title,
                          description: "Search navigation links to live records in Phase 8.",
                          tone: "info",
                        });
                        onClose();
                      }}
                      className="w-full flex items-center gap-3 px-2.5 py-2 rounded-[var(--radius-md)] text-left hover:bg-[var(--bg-hover)] transition-colors"
                    >
                      <Icon size={15} className="text-[var(--text-muted)] shrink-0" />
                      <div className="min-w-0 flex-1">
                        <p className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                          {item.title}
                        </p>
                        <p className="text-[11px] text-[var(--text-muted)] truncate">
                          {item.meta}
                        </p>
                      </div>
                    </button>
                  );
                })}
              </div>
            ))}
          </div>
        )}
      </div>

      <div className="px-4 py-2.5 bg-[var(--bg-secondary)] border-t border-[var(--border-subtle)] flex items-center justify-between text-[11px] text-[var(--text-muted)]">
        <span>Preview UI — Local SQLite FTS5 search arrives in Phase 8</span>
        <span>
          <kbd className="font-mono">⌘K</kbd> to toggle · <kbd className="font-mono">ESC</kbd> to close
        </span>
      </div>
    </Dialog>
  );
}
