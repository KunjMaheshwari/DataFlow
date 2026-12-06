import { useState } from "react";
import { Sparkles, CalendarCheck, HelpCircle, ShieldCheck } from "lucide-react";
import { Button } from "@/components/ui/Button";
import { Input } from "@/components/ui/Input";
import { Badge, Card, SectionHeader } from "@/components/ui/Surface";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import { useSettings } from "@/features/settings/SettingsProvider";
import type { NaturalLanguageAskResponse, PlanningAssistResponse } from "@/lib/api/client";

export function LocalAiPanel({ onOpenSettings }: { onOpenSettings?: () => void }) {
  const { apiClient } = useBackendRuntime();
  const { settings } = useSettings();
  const aiEnabled = settings.ai?.enabled === true && settings.ai?.provider === "ollama";

  const [question, setQuestion] = useState("");
  const [askLoading, setAskLoading] = useState(false);
  const [askResp, setAskResp] = useState<NaturalLanguageAskResponse | null>(null);

  const [planLoading, setPlanLoading] = useState(false);
  const [planResp, setPlanResp] = useState<PlanningAssistResponse | null>(null);

  const handleAsk = async () => {
    if (!question.trim() || !apiClient?.askWorkspaceAi) return;
    setAskLoading(true);
    try {
      const res = await apiClient.askWorkspaceAi({
        question: question.trim(),
        timezone: settings.regional.timezone,
      });
      setAskResp(res);
    } finally {
      setAskLoading(false);
    }
  };

  const handleSuggestPlan = async () => {
    if (!apiClient?.suggestDailyPlan) return;
    setPlanLoading(true);
    try {
      const res = await apiClient.suggestDailyPlan({ timezone: settings.regional.timezone });
      setPlanResp(res);
    } finally {
      setPlanLoading(false);
    }
  };

  return (
    <Card padding="md" className="space-y-4">
      <div className="flex items-start justify-between gap-3">
        <SectionHeader
          title="Optional Local AI Assistant"
          meta="Ask questions about your local data or request read-only daily planning suggestions."
        />
        <Badge tone={aiEnabled ? "success" : "neutral"}>
          {aiEnabled ? `Local: ${settings.ai?.model || "Ollama"}` : "AI Disabled"}
        </Badge>
      </div>

      {!aiEnabled ? (
        <div className="rounded-[var(--radius-md)] border border-[var(--border-subtle)] bg-[var(--bg-secondary)] p-3 flex items-center justify-between gap-3 text-xs text-[var(--text-secondary)]">
          <div className="flex items-center gap-2">
            <ShieldCheck size={15} className="text-[var(--status-success)] shrink-0" />
            <span>
              Local AI is disabled by default. All Kunj’s Productivity App features operate 100% offline without AI.
            </span>
          </div>
          {onOpenSettings && (
            <Button variant="secondary" size="xs" onClick={onOpenSettings}>
              Configure in Settings
            </Button>
          )}
        </div>
      ) : (
        <div className="space-y-4">
          <div className="flex items-center gap-2">
            <Input
              value={question}
              onChange={(e) => setQuestion(e.target.value)}
              placeholder="Ask: What tasks are overdue? What commitments are due this week?"
              aria-label="Ask Local AI"
              onKeyDown={(e) => {
                if (e.key === "Enter") void handleAsk();
              }}
            />
            <Button size="sm" onClick={() => void handleAsk()} disabled={askLoading || !question.trim()}>
              <HelpCircle size={14} />
              {askLoading ? "Asking..." : "Ask"}
            </Button>
            <Button variant="secondary" size="sm" onClick={() => void handleSuggestPlan()} disabled={planLoading}>
              <CalendarCheck size={14} />
              {planLoading ? "Planning..." : "Suggest Plan"}
            </Button>
          </div>

          {askResp && (
            <div className="rounded-[var(--radius-md)] border border-[var(--border-subtle)] bg-[var(--bg-secondary)] p-3 space-y-1.5 text-xs">
              <p className="text-[var(--text-primary)] whitespace-pre-wrap">
                {askResp.available ? askResp.answer : askResp.message}
              </p>
              <p className="text-[11px] text-[var(--text-muted)]">{askResp.disclaimer}</p>
            </div>
          )}

          {planResp && (
            <div className="rounded-[var(--radius-md)] border border-[var(--border-subtle)] bg-[var(--bg-secondary)] p-3 space-y-2 text-xs">
              <div className="flex items-center justify-between">
                <span className="font-medium text-[var(--text-primary)] inline-flex items-center gap-1.5">
                  <Sparkles size={13} className="text-[var(--accent)]" />
                  Daily Planning Suggestions (Read-Only)
                </span>
                <Badge tone="neutral">Requires Approval</Badge>
              </div>
              {!planResp.available ? (
                <p className="text-[var(--text-secondary)]">{planResp.message}</p>
              ) : (
                <ul className="list-disc pl-4 space-y-1 text-[var(--text-secondary)]">
                  {planResp.dailyPriorities.map((p, idx) => (
                    <li key={idx}>{p}</li>
                  ))}
                </ul>
              )}
              <p className="text-[11px] text-[var(--text-muted)]">{planResp.disclaimer}</p>
            </div>
          )}
        </div>
      )}
    </Card>
  );
}
