import { useCallback, useEffect, useState } from "react";
import { Check, Play, Plus, RefreshCw, Trash2, Workflow, X } from "lucide-react";
import { Button } from "@/components/ui/Button";
import { Input } from "@/components/ui/Input";
import { Select, Switch } from "@/components/ui/Controls";
import { Badge, Card, PageHeader, SectionHeader } from "@/components/ui/Surface";
import { EmptyState, ErrorState, LoadingState, useToast } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import type {
  AutomationExecutionItem,
  AutomationMetadataResponse,
  AutomationRuleItem,
} from "@/lib/api/client";

function statusTone(status: string): "success" | "warning" | "error" | "neutral" {
  switch (status) {
    case "SUCCEEDED":
      return "success";
    case "PENDING_APPROVAL":
      return "warning";
    case "FAILED":
      return "error";
    default:
      return "neutral";
  }
}

export function AutomationsView() {
  const { apiClient } = useBackendRuntime();
  const { notify } = useToast();

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [meta, setMeta] = useState<AutomationMetadataResponse | null>(null);
  const [rules, setRules] = useState<AutomationRuleItem[]>([]);
  const [executions, setExecutions] = useState<AutomationExecutionItem[]>([]);

  // Rule builder state
  const [showBuilder, setShowBuilder] = useState(false);
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [triggerType, setTriggerType] = useState("TASK_CREATED");
  const [condField, setCondField] = useState("TASK_PRIORITY");
  const [condOp, setCondOp] = useState("EQUALS");
  const [condValue, setCondValue] = useState("URGENT");
  const [includeCondition, setIncludeCondition] = useState(true);
  const [actionType, setActionType] = useState("CREATE_TASK");
  const [actionTitle, setActionTitle] = useState("Follow-up: {{title}}");
  const [requiresApproval, setRequiresApproval] = useState(false);
  const [saving, setSaving] = useState(false);

  const loadAll = useCallback(async () => {
    if (!apiClient?.listAutomationRules) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [m, r, e] = await Promise.all([
        apiClient.getAutomationMetadata!(),
        apiClient.listAutomationRules(),
        apiClient.listAutomationExecutions!({ size: 25 }),
      ]);
      setMeta(m);
      setRules(r);
      setExecutions(e.items);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load local automations.");
    } finally {
      setLoading(false);
    }
  }, [apiClient]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  const handleCreateRule = async () => {
    if (!name.trim() || !apiClient?.createAutomationRule) return;
    setSaving(true);
    try {
      await apiClient.createAutomationRule({
        name: name.trim(),
        description: description.trim(),
        enabled: true,
        triggerType,
        conditions: includeCondition && condValue.trim()
          ? [{ field: condField, operator: condOp, value: condValue.trim() }]
          : [],
        actions: [{ type: actionType, params: { title: actionTitle.trim() || "Automated item" } }],
        requiresApproval,
      });
      setName("");
      setDescription("");
      setShowBuilder(false);
      notify({ title: "Automation rule created", description: "Saved locally in SQLite.", tone: "success" });
      await loadAll();
    } catch (err) {
      notify({
        title: "Validation failed",
        description: err instanceof Error ? err.message : "Could not save rule.",
        tone: "error",
      });
    } finally {
      setSaving(false);
    }
  };

  const handleToggle = async (rule: AutomationRuleItem, enabled: boolean) => {
    if (!apiClient?.toggleAutomationRule) return;
    await apiClient.toggleAutomationRule(rule.id, enabled);
    await loadAll();
  };

  const handleTest = async (rule: AutomationRuleItem) => {
    if (!apiClient?.testAutomationRule) return;
    const sampleAttrs: Record<string, unknown> = { title: "Sample Item" };
    for (const c of rule.conditions) {
      sampleAttrs[c.field] = c.value;
    }
    const exec = await apiClient.testAutomationRule(rule.id, {
      entityType: "MANUAL",
      entityId: "test-1",
      sampleAttributes: sampleAttrs,
      dryRun: true,
    });
    notify({
      title: `Dry-run: ${exec.status}`,
      description: exec.actionsSummary.join("; ") || "Completed dry-run.",
      tone: exec.status === "SUCCEEDED" ? "success" : "warning",
    });
    await loadAll();
  };

  const handleDelete = async (ruleId: string) => {
    if (!apiClient?.deleteAutomationRule) return;
    await apiClient.deleteAutomationRule(ruleId);
    await loadAll();
  };

  const handleApprove = async (execId: string) => {
    if (!apiClient?.approveAutomationExecution) return;
    await apiClient.approveAutomationExecution(execId);
    notify({ title: "Execution approved", description: "Action executed locally.", tone: "success" });
    await loadAll();
  };

  const handleReject = async (execId: string) => {
    if (!apiClient?.rejectAutomationExecution) return;
    await apiClient.rejectAutomationExecution(execId);
    await loadAll();
  };

  const pendingCount = executions.filter((e) => e.status === "PENDING_APPROVAL").length;

  return (
    <div className="space-y-6">
      <PageHeader
        title="Local Workflow Automations"
        description="Deterministic, local-only rule engine with strict allowlists, recursion guards, and approval gates."
        actions={
          <div className="flex items-center gap-2">
            <Button variant="secondary" size="sm" onClick={() => void loadAll()} disabled={loading}>
              <RefreshCw size={14} className={loading ? "animate-spin" : ""} />
              Refresh
            </Button>
            <Button size="sm" onClick={() => setShowBuilder((v) => !v)}>
              <Plus size={14} />
              New Rule
            </Button>
          </div>
        }
      />

      {loading ? (
        <LoadingState label="Loading local automation rules..." />
      ) : error ? (
        <ErrorState title="Automations unavailable" message={error} onRetry={() => void loadAll()} />
      ) : (
        <>
          {/* Overview Stats */}
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            <Card padding="md">
              <p className="text-[11px] uppercase tracking-wider text-[var(--text-muted)]">Total Rules</p>
              <p className="mt-1 text-2xl font-semibold text-[var(--text-primary)]">{rules.length}</p>
            </Card>
            <Card padding="md">
              <p className="text-[11px] uppercase tracking-wider text-[var(--text-muted)]">Active Rules</p>
              <p className="mt-1 text-2xl font-semibold text-[var(--text-primary)]">
                {rules.filter((r) => r.enabled).length}
              </p>
            </Card>
            <Card padding="md">
              <p className="text-[11px] uppercase tracking-wider text-[var(--text-muted)]">Pending Approval</p>
              <p className="mt-1 text-2xl font-semibold text-[var(--text-primary)]">{pendingCount}</p>
            </Card>
            <Card padding="md">
              <p className="text-[11px] uppercase tracking-wider text-[var(--text-muted)]">Recent Runs</p>
              <p className="mt-1 text-2xl font-semibold text-[var(--text-primary)]">{executions.length}</p>
            </Card>
          </div>

          {/* Rule Builder */}
          {showBuilder && meta && (
            <Card padding="md" className="space-y-4">
              <SectionHeader title="Create Deterministic Rule" meta="Allowlisted triggers, conditions, and safe actions only" />
              <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs text-[var(--text-secondary)] mb-1">Rule Name</label>
                  <Input
                    value={name}
                    onChange={(e) => setName(e.target.value)}
                    placeholder="e.g., Escalate urgent tasks"
                    aria-label="Rule Name"
                  />
                </div>
                <div>
                  <label className="block text-xs text-[var(--text-secondary)] mb-1">Trigger</label>
                  <Select
                    value={triggerType}
                    options={meta.triggers.map((t) => ({ value: t, label: t.replace(/_/g, " ") }))}
                    onChange={(e) => setTriggerType(e.target.value)}
                    aria-label="Trigger Type"
                  />
                </div>
              </div>

              <div>
                <label className="block text-xs text-[var(--text-secondary)] mb-1">Description</label>
                <Input
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  placeholder="Optional note explaining what this local rule does"
                  aria-label="Rule Description"
                />
              </div>

              <div className="space-y-2">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-medium text-[var(--text-secondary)]">Condition (optional)</span>
                  <Switch checked={includeCondition} onChange={setIncludeCondition} label="Enable condition" />
                </div>
                {includeCondition && (
                  <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                    <Select
                      value={condField}
                      options={meta.conditionFields.map((f) => ({ value: f, label: f.replace(/_/g, " ") }))}
                      onChange={(e) => setCondField(e.target.value)}
                      aria-label="Condition Field"
                    />
                    <Select
                      value={condOp}
                      options={meta.conditionOperators.map((o) => ({ value: o, label: o }))}
                      onChange={(e) => setCondOp(e.target.value)}
                      aria-label="Condition Operator"
                    />
                    <Input
                      value={condValue}
                      onChange={(e) => setCondValue(e.target.value)}
                      placeholder="Value (e.g., URGENT)"
                      aria-label="Condition Value"
                    />
                  </div>
                )}
              </div>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs text-[var(--text-secondary)] mb-1">Safe Action</label>
                  <Select
                    value={actionType}
                    options={meta.actions.map((a) => ({ value: a, label: a.replace(/_/g, " ") }))}
                    onChange={(e) => setActionType(e.target.value)}
                    aria-label="Action Type"
                  />
                </div>
                <div>
                  <label className="block text-xs text-[var(--text-secondary)] mb-1">Action Title / Parameter</label>
                  <Input
                    value={actionTitle}
                    onChange={(e) => setActionTitle(e.target.value)}
                    placeholder="Title or value (supports {{title}})"
                    aria-label="Action Parameter"
                  />
                </div>
              </div>

              <div className="flex items-center justify-between pt-2 border-t border-[var(--border-subtle)]">
                <Switch
                  checked={requiresApproval}
                  onChange={setRequiresApproval}
                  label="Require explicit user approval before executing"
                />
                <div className="flex items-center gap-2">
                  <Button variant="ghost" size="sm" onClick={() => setShowBuilder(false)}>
                    Cancel
                  </Button>
                  <Button size="sm" disabled={saving || !name.trim()} onClick={() => void handleCreateRule()}>
                    {saving ? "Saving..." : "Save Rule"}
                  </Button>
                </div>
              </div>
            </Card>
          )}

          {/* Rules List */}
          <Card padding="md" className="space-y-3">
            <SectionHeader title="Configured Rules" meta={`${rules.length} local rule(s)`} />
            {rules.length === 0 ? (
              <EmptyState
                icon={<Workflow size={18} />}
                title="No automation rules yet"
                description="Create a local rule to automate repetitive task, reminder, or inbox workflows safely."
              />
            ) : (
              <div className="space-y-2">
                {rules.map((r) => (
                  <div
                    key={r.id}
                    className="p-3 rounded-[var(--radius-md)] border border-[var(--border-subtle)] bg-[var(--bg-secondary)] flex flex-wrap items-center justify-between gap-3"
                  >
                    <div className="min-w-0 space-y-1">
                      <div className="flex items-center gap-2 flex-wrap">
                        <span className="text-[13px] font-medium text-[var(--text-primary)]">{r.name}</span>
                        <Badge tone="neutral">{r.triggerType.replace(/_/g, " ")}</Badge>
                        {r.requiresApproval && <Badge tone="warning">Approval Required</Badge>}
                        {r.lastStatus && <Badge tone={statusTone(r.lastStatus)}>{r.lastStatus}</Badge>}
                      </div>
                      <p className="text-xs text-[var(--text-muted)]">
                        {r.description || `${r.conditions.length} condition(s) → ${r.actions.map((a) => a.type).join(", ")} · Runs: ${r.executionCount}`}
                      </p>
                    </div>
                    <div className="flex items-center gap-2">
                      <Switch checked={r.enabled} onChange={(val) => void handleToggle(r, val)} />
                      <Button variant="secondary" size="xs" onClick={() => void handleTest(r)}>
                        <Play size={12} />
                        Test
                      </Button>
                      <Button variant="ghost" size="xs" onClick={() => void handleDelete(r.id)} aria-label={`Delete ${r.name}`}>
                        <Trash2 size={12} />
                      </Button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </Card>

          {/* Execution History */}
          <Card padding="md" className="space-y-3">
            <SectionHeader title="Execution History" meta="Auditable log of automatic, manual test, and approval runs" />
            {executions.length === 0 ? (
              <p className="text-xs text-[var(--text-muted)]">No automation executions recorded yet.</p>
            ) : (
              <div className="space-y-2">
                {executions.map((ex) => (
                  <div
                    key={ex.id}
                    className="p-3 rounded-[var(--radius-md)] border border-[var(--border-subtle)] bg-[var(--bg-secondary)] flex flex-wrap items-center justify-between gap-3 text-xs"
                  >
                    <div className="space-y-1 min-w-0">
                      <div className="flex items-center gap-2 flex-wrap">
                        <span className="font-medium text-[var(--text-primary)]">{ex.ruleName}</span>
                        <Badge tone={statusTone(ex.status)}>{ex.status}</Badge>
                        <Badge tone="neutral">{ex.mode}</Badge>
                      </div>
                      <p className="text-[var(--text-secondary)]">
                        {ex.errorMessage ? `Error: ${ex.errorMessage}` : ex.actionsSummary.join(" · ")}
                      </p>
                    </div>
                    {ex.status === "PENDING_APPROVAL" && (
                      <div className="flex items-center gap-1.5">
                        <Button size="xs" onClick={() => void handleApprove(ex.id)}>
                          <Check size={12} />
                          Approve
                        </Button>
                        <Button variant="ghost" size="xs" onClick={() => void handleReject(ex.id)}>
                          <X size={12} />
                          Reject
                        </Button>
                      </div>
                    )}
                  </div>
                ))}
              </div>
            )}
          </Card>
        </>
      )}
    </div>
  );
}
