import { useCallback, useEffect, useState } from "react";
import {
  AlertTriangle,
  Archive,
  Briefcase,
  Calendar,
  CheckCircle2,
  CreditCard,
  History,
  Plus,
  Receipt,
  Repeat,
  X,
} from "lucide-react";
import { Button, IconButton } from "@/components/ui/Button";
import { Badge, Card, PageHeader, SectionHeader, type BadgeTone } from "@/components/ui/Surface";
import { Input, Textarea } from "@/components/ui/Input";
import { Checkbox, Select } from "@/components/ui/Controls";
import { ConfirmDialog, Dialog } from "@/components/ui/Overlay";
import { EmptyState, ErrorState, LoadingState, useToast } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import type { NavRouteId } from "@/features/navigation/navConfig";
import type {
  BillingFrequency,
  FinancialObligationItem,
  FinancialOverview,
  ObligationCategory,
  ObligationDetails,
  ObligationEffectiveStatus,
  PaymentRecordItem,
  SubscriptionItem,
} from "@/lib/api/client";

interface PersonalAdminViewProps {
  onNavigateRoute?: (route: NavRouteId) => void;
}

const STATUS_TONE: Record<ObligationEffectiveStatus, BadgeTone> = {
  UNPAID: "neutral",
  PARTIALLY_PAID: "warning",
  PAID: "success",
  OVERDUE: "error",
  CANCELLED: "neutral",
};

const OBLIGATION_CATEGORIES: Array<{ value: ObligationCategory; label: string }> = [
  { value: "UTILITIES", label: "Utilities" },
  { value: "HOUSING", label: "Housing / Rent" },
  { value: "TELECOM", label: "Internet / Mobile" },
  { value: "CREDIT_CARD", label: "Credit Card" },
  { value: "LOAN_EMI", label: "Loan / EMI" },
  { value: "INSURANCE", label: "Insurance" },
  { value: "MAINTENANCE", label: "Maintenance" },
  { value: "EDUCATION", label: "Education" },
  { value: "TAX", label: "Tax" },
  { value: "HEALTHCARE", label: "Healthcare" },
  { value: "OTHER", label: "Other" },
];

const FREQUENCIES: Array<{ value: BillingFrequency; label: string }> = [
  { value: "ONE_TIME", label: "One-time" },
  { value: "WEEKLY", label: "Weekly" },
  { value: "MONTHLY", label: "Monthly" },
  { value: "QUARTERLY", label: "Quarterly" },
  { value: "HALF_YEARLY", label: "Half-yearly" },
  { value: "YEARLY", label: "Yearly" },
];

const SUB_CYCLES: Array<{ value: BillingFrequency; label: string }> = FREQUENCIES.filter(
  (f) => f.value !== "ONE_TIME"
);

function fmtMoney(amount: number, currency: string): string {
  return `${currency} ${amount.toFixed(2)}`;
}

function todayIsoDate(): string {
  const d = new Date();
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export function PersonalAdminView({ onNavigateRoute }: PersonalAdminViewProps) {
  const { apiClient } = useBackendRuntime();
  const { notify } = useToast();

  const [tab, setTab] = useState<"obligations" | "subscriptions" | "history" | "deadlines">("obligations");
  const [statusFilter, setStatusFilter] = useState<string>("");
  const [overview, setOverview] = useState<FinancialOverview | null>(null);
  const [obligations, setObligations] = useState<FinancialObligationItem[]>([]);
  const [subscriptions, setSubscriptions] = useState<SubscriptionItem[]>([]);
  const [payments, setPayments] = useState<PaymentRecordItem[]>([]);
  const [selectedDetails, setSelectedDetails] = useState<ObligationDetails | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  // Dialog states
  const [obDialogOpen, setObDialogOpen] = useState(false);
  const [subDialogOpen, setSubDialogOpen] = useState(false);
  const [payTarget, setPayTarget] = useState<FinancialObligationItem | null>(null);
  const [cancelSubTarget, setCancelSubTarget] = useState<SubscriptionItem | null>(null);
  const [archiveObTarget, setArchiveObTarget] = useState<FinancialObligationItem | null>(null);

  // Obligation form state
  const [obName, setObName] = useState("");
  const [obCat, setObCat] = useState<ObligationCategory>("UTILITIES");
  const [obAmount, setObAmount] = useState("");
  const [obCurrency, setObCurrency] = useState("USD");
  const [obDueDate, setObDueDate] = useState(todayIsoDate());
  const [obFreq, setObFreq] = useState<BillingFrequency>("MONTHLY");
  const [obProvider, setObProvider] = useState("");
  const [obVariable, setObVariable] = useState(false);
  const [obNotes, setObNotes] = useState("");
  const [savingOb, setSavingOb] = useState(false);

  // Payment form state
  const [payAmount, setPayAmount] = useState("");
  const [payDate, setPayDate] = useState(todayIsoDate());
  const [payMethod, setPayMethod] = useState("");
  const [payRef, setPayRef] = useState("");
  const [payNotes, setPayNotes] = useState("");
  const [savingPay, setSavingPay] = useState(false);

  // Subscription form state
  const [subName, setSubName] = useState("");
  const [subProvider, setSubProvider] = useState("");
  const [subCategory, setSubCategory] = useState("SOFTWARE");
  const [subAmount, setSubAmount] = useState("");
  const [subCurrency, setSubCurrency] = useState("USD");
  const [subCycle, setSubCycle] = useState<BillingFrequency>("MONTHLY");
  const [subNextDate, setSubNextDate] = useState(todayIsoDate());
  const [subAutoRenew, setSubAutoRenew] = useState(true);
  const [savingSub, setSavingSub] = useState(false);

  const loadAll = useCallback(async () => {
    if (!apiClient?.getFinancialOverview) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [ov, obs, subs, pays] = await Promise.all([
        apiClient.getFinancialOverview(),
        apiClient.listObligations ? apiClient.listObligations({}) : Promise.resolve([]),
        apiClient.listSubscriptions ? apiClient.listSubscriptions({}) : Promise.resolve([]),
        apiClient.listPaymentHistory ? apiClient.listPaymentHistory(undefined, 100) : Promise.resolve([]),
      ]);
      setOverview(ov);
      setObligations(obs);
      setSubscriptions(subs);
      setPayments(pays);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not load Personal Admin data.");
    } finally {
      setLoading(false);
    }
  }, [apiClient]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  const openDetails = async (id: string) => {
    if (!apiClient?.getObligationDetails) return;
    try {
      const det = await apiClient.getObligationDetails(id);
      setSelectedDetails(det);
    } catch (err) {
      notify({
        title: "Could not load obligation details",
        description: err instanceof Error ? err.message : "Unknown error",
        tone: "error",
      });
    }
  };

  const handleCreateObligation = async () => {
    if (!apiClient?.createObligation) return;
    const amt = Number(obAmount);
    if (!obName.trim() || Number.isNaN(amt) || (!obVariable && amt <= 0)) {
      notify({ title: "Enter a valid name and amount", tone: "error" });
      return;
    }
    setSavingOb(true);
    try {
      await apiClient.createObligation({
        name: obName.trim(),
        category: obCat,
        amount: amt,
        variableAmount: obVariable,
        currency: obCurrency.trim().toUpperCase(),
        dueDate: obDueDate,
        billingFrequency: obFreq,
        provider: obProvider.trim(),
        notes: obNotes.trim(),
        reminderDaysBefore: [7, 3, 1, 0],
        remindIfOverdue: true,
      });
      setObDialogOpen(false);
      setObName("");
      setObAmount("");
      setObProvider("");
      setObNotes("");
      notify({ title: "Financial obligation created", tone: "success" });
      await loadAll();
    } catch (err) {
      notify({
        title: "Could not create obligation",
        description: err instanceof Error ? err.message : "Unknown error",
        tone: "error",
      });
    } finally {
      setSavingOb(false);
    }
  };

  const openPaymentDialog = (ob: FinancialObligationItem) => {
    setPayTarget(ob);
    setPayAmount(ob.remainingBalance > 0 ? ob.remainingBalance.toFixed(2) : ob.amount.toFixed(2));
    setPayDate(todayIsoDate());
    setPayMethod(ob.paymentMethod || "");
    setPayRef("");
    setPayNotes("");
  };

  const handleRecordPayment = async () => {
    if (!payTarget || !apiClient?.recordPayment) return;
    const amt = Number(payAmount);
    if (Number.isNaN(amt) || amt <= 0) {
      notify({ title: "Enter a positive payment amount", tone: "error" });
      return;
    }
    setSavingPay(true);
    try {
      const res = await apiClient.recordPayment(payTarget.id, {
        amountPaid: amt,
        paymentDate: payDate,
        paymentMethod: payMethod.trim(),
        transactionReference: payRef.trim(),
        notes: payNotes.trim(),
      });
      setPayTarget(null);
      notify({
        title:
          res.updatedObligation.status === "PAID"
            ? "Obligation paid in full"
            : "Partial payment recorded",
        description: res.nextRecurrenceObligation
          ? `Next occurrence scheduled for ${res.nextRecurrenceObligation.dueDate}.`
          : `Remaining balance: ${fmtMoney(res.updatedObligation.remainingBalance, res.updatedObligation.currency)}`,
        tone: "success",
      });
      await loadAll();
      if (selectedDetails?.obligation.id === payTarget.id) {
        await openDetails(payTarget.id);
      }
    } catch (err) {
      notify({
        title: "Could not record payment",
        description: err instanceof Error ? err.message : "Unknown error",
        tone: "error",
      });
    } finally {
      setSavingPay(false);
    }
  };

  const handleCreateSubscription = async () => {
    if (!apiClient?.createSubscription) return;
    const amt = Number(subAmount);
    if (!subName.trim() || Number.isNaN(amt) || amt <= 0) {
      notify({ title: "Enter a valid subscription name and amount", tone: "error" });
      return;
    }
    setSavingSub(true);
    try {
      await apiClient.createSubscription({
        name: subName.trim(),
        provider: subProvider.trim(),
        category: subCategory,
        amount: amt,
        currency: subCurrency.trim().toUpperCase(),
        billingCycle: subCycle,
        nextBillingDate: subNextDate,
        renewalDate: subNextDate,
        autoRenewal: subAutoRenew,
      });
      setSubDialogOpen(false);
      setSubName("");
      setSubProvider("");
      setSubAmount("");
      notify({ title: "Subscription added", tone: "success" });
      await loadAll();
    } catch (err) {
      notify({
        title: "Could not add subscription",
        description: err instanceof Error ? err.message : "Unknown error",
        tone: "error",
      });
    } finally {
      setSavingSub(false);
    }
  };

  const handleConfirmCancelSub = async () => {
    if (!cancelSubTarget || !apiClient?.cancelSubscription) return;
    await apiClient.cancelSubscription(cancelSubTarget.id);
    setCancelSubTarget(null);
    notify({ title: "Subscription cancelled", tone: "info" });
    await loadAll();
  };

  const handleConfirmArchiveOb = async () => {
    if (!archiveObTarget || !apiClient?.archiveObligation) return;
    await apiClient.archiveObligation(archiveObTarget.id);
    setArchiveObTarget(null);
    if (selectedDetails?.obligation.id === archiveObTarget.id) setSelectedDetails(null);
    notify({ title: "Obligation archived", tone: "info" });
    await loadAll();
  };

  const filteredObligations = obligations.filter((o) => {
    if (!statusFilter) return true;
    return o.effectiveStatus === statusFilter;
  });

  const currencyEntries = overview ? Object.values(overview.totalsByCurrency) : [];

  return (
    <div className="space-y-6">
      <PageHeader
        title="Personal Admin"
        description="Track bills, recurring financial obligations, manual payment history, and subscriptions locally."
        actions={
          <div className="flex items-center gap-2">
            <Button
              variant="secondary"
              size="sm"
              leadingIcon={<Repeat size={13} />}
              onClick={() => setSubDialogOpen(true)}
            >
              Add Subscription
            </Button>
            <Button
              variant="primary"
              size="sm"
              leadingIcon={<Plus size={14} />}
              onClick={() => setObDialogOpen(true)}
            >
              Add Obligation
            </Button>
          </div>
        }
      />

      {error ? (
        <ErrorState title="Could not load Personal Admin" message={error} onRetry={() => void loadAll()} />
      ) : loading && !overview ? (
        <LoadingState label="Loading local financial obligations..." />
      ) : (
        <>
          {/* Financial Overview KPI Strip */}
          {overview && (
            <section aria-label="Financial overview" className="grid grid-cols-2 lg:grid-cols-4 gap-3">
              <Card padding="sm" className="space-y-1.5">
                <div className="flex items-center justify-between text-xs text-[var(--text-secondary)]">
                  <span>Outstanding</span>
                  <Receipt size={14} className="text-[var(--accent)]" />
                </div>
                {currencyEntries.length === 0 ? (
                  <p className="text-[20px] font-semibold text-[var(--text-primary)] tabular-nums">0.00</p>
                ) : (
                  currencyEntries.map((ct) => (
                    <p key={ct.currency} className="text-[18px] font-semibold text-[var(--text-primary)] tabular-nums">
                      {fmtMoney(ct.totalOutstanding, ct.currency)}
                    </p>
                  ))
                )}
                <p className="text-[11px] text-[var(--text-muted)]">
                  {overview.activeObligationsCount} open · {overview.dueThisWeekCount} due this week
                </p>
              </Card>

              <Card padding="sm" className="space-y-1.5">
                <div className="flex items-center justify-between text-xs text-[var(--text-secondary)]">
                  <span>Overdue</span>
                  <AlertTriangle size={14} className="text-[var(--status-error)]" />
                </div>
                <p className="text-[20px] font-semibold text-[var(--status-error)] tabular-nums">
                  {overview.overdueCount}
                </p>
                <p className="text-[11px] text-[var(--text-muted)]">
                  {overview.partiallyPaidCount} partially paid · {overview.dueTodayCount} due today
                </p>
              </Card>

              <Card padding="sm" className="space-y-1.5">
                <div className="flex items-center justify-between text-xs text-[var(--text-secondary)]">
                  <span>Paid This Month</span>
                  <CheckCircle2 size={14} className="text-[var(--status-success)]" />
                </div>
                {currencyEntries.length === 0 ? (
                  <p className="text-[20px] font-semibold text-[var(--text-primary)] tabular-nums">0.00</p>
                ) : (
                  currencyEntries.map((ct) => (
                    <p key={ct.currency} className="text-[18px] font-semibold text-[var(--text-primary)] tabular-nums">
                      {fmtMoney(ct.paidThisMonth, ct.currency)}
                    </p>
                  ))
                )}
                <p className="text-[11px] text-[var(--text-muted)]">
                  {overview.paidThisMonthCount} recorded · {overview.paymentCompletionRatePercent}% paid
                </p>
              </Card>

              <Card padding="sm" className="space-y-1.5">
                <div className="flex items-center justify-between text-xs text-[var(--text-secondary)]">
                  <span>Subscriptions (Est./mo)</span>
                  <CreditCard size={14} className="text-[var(--status-info)]" />
                </div>
                {currencyEntries.length === 0 ? (
                  <p className="text-[20px] font-semibold text-[var(--text-primary)] tabular-nums">0.00</p>
                ) : (
                  currencyEntries.map((ct) => (
                    <p key={ct.currency} className="text-[18px] font-semibold text-[var(--text-primary)] tabular-nums">
                      {fmtMoney(ct.estimatedMonthlySubscriptions, ct.currency)}
                    </p>
                  ))
                )}
                <p className="text-[11px] text-[var(--text-muted)]">
                  {overview.activeSubscriptionsCount} active · {overview.upcomingRenewalsCount} renewing soon
                </p>
              </Card>
            </section>
          )}

          {/* Section Tabs */}
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border-subtle)] pb-2">
            <div className="flex items-center gap-1">
              {(
                [
                  { id: "obligations", label: `Obligations (${obligations.length})` },
                  { id: "subscriptions", label: `Subscriptions (${subscriptions.length})` },
                  { id: "history", label: `Payment History (${payments.length})` },
                  { id: "deadlines", label: `Financial Deadlines` },
                ] as const
              ).map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setTab(t.id)}
                  className={`px-3 py-1.5 text-xs font-medium rounded-[var(--radius-md)] transition-colors ${
                    tab === t.id
                      ? "bg-[var(--bg-active)] text-[var(--text-primary)]"
                      : "text-[var(--text-muted)] hover:text-[var(--text-primary)]"
                  }`}
                >
                  {t.label}
                </button>
              ))}
            </div>

            {tab === "obligations" && (
              <div className="flex items-center gap-1.5">
                {["", "UNPAID", "PARTIALLY_PAID", "OVERDUE", "PAID"].map((st) => (
                  <button
                    key={st || "ALL"}
                    type="button"
                    onClick={() => setStatusFilter(st)}
                    className={`px-2 py-1 text-[11px] rounded-full border transition-colors ${
                      statusFilter === st
                        ? "bg-[var(--accent-subtle)] text-[var(--accent)] border-[var(--accent)]/40"
                        : "bg-[var(--bg-secondary)] text-[var(--text-secondary)] border-[var(--border-subtle)]"
                    }`}
                  >
                    {st ? st.replace("_", " ") : "All"}
                  </button>
                ))}
              </div>
            )}
          </div>

          {/* TAB 1: OBLIGATIONS */}
          {tab === "obligations" && (
            <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
              <div className={selectedDetails ? "lg:col-span-7" : "lg:col-span-12"}>
                {filteredObligations.length === 0 ? (
                  <EmptyState
                    icon={<Briefcase size={20} />}
                    title="No financial obligations"
                    description="Add recurring bills, rent, EMIs, or insurance premiums to track due dates and manual payments."
                    action={
                      <Button variant="primary" size="sm" onClick={() => setObDialogOpen(true)}>
                        Add Obligation
                      </Button>
                    }
                  />
                ) : (
                  <Card padding="none" className="divide-y divide-[var(--border-subtle)] overflow-hidden">
                    {filteredObligations.map((ob) => (
                      <div
                        key={ob.id}
                        className="px-4 py-3 flex flex-wrap items-center justify-between gap-3 hover:bg-[var(--bg-hover)]/40 transition-colors"
                      >
                        <button
                          type="button"
                          onClick={() => void openDetails(ob.id)}
                          className="min-w-0 flex-1 text-left"
                        >
                          <div className="flex items-center gap-2">
                            <p className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                              {ob.name}
                            </p>
                            <Badge tone={STATUS_TONE[ob.effectiveStatus]}>
                              {ob.effectiveStatus.replace("_", " ")}
                            </Badge>
                          </div>
                          <p className="text-[11px] text-[var(--text-muted)] mt-0.5">
                            {ob.category.replace("_", " ")} · {ob.billingFrequency.replace("_", " ")} · Due {ob.dueDate}
                            {ob.provider ? ` · ${ob.provider}` : ""}
                          </p>
                        </button>

                        <div className="flex items-center gap-3 shrink-0">
                          <div className="text-right">
                            <p className="text-[13px] font-semibold text-[var(--text-primary)] tabular-nums">
                              {fmtMoney(ob.amount, ob.currency)}
                            </p>
                            {ob.totalPaid > 0 && ob.remainingBalance > 0 && (
                              <p className="text-[10px] text-[var(--status-warning)] tabular-nums">
                                Bal: {fmtMoney(ob.remainingBalance, ob.currency)}
                              </p>
                            )}
                          </div>
                          {ob.status !== "PAID" && ob.status !== "CANCELLED" && (
                            <Button
                              variant="secondary"
                              size="xs"
                              onClick={() => openPaymentDialog(ob)}
                            >
                              Record Payment
                            </Button>
                          )}
                          <IconButton
                            label={`Archive ${ob.name}`}
                            size="xs"
                            onClick={() => setArchiveObTarget(ob)}
                          >
                            <Archive size={13} />
                          </IconButton>
                        </div>
                      </div>
                    ))}
                  </Card>
                )}
              </div>

              {selectedDetails && (
                <div className="lg:col-span-5">
                  <Card padding="md" className="space-y-4">
                    <div className="flex items-start justify-between gap-2">
                      <div>
                        <h3 className="text-[15px] font-semibold text-[var(--text-primary)]">
                          {selectedDetails.obligation.name}
                        </h3>
                        <p className="text-xs text-[var(--text-muted)]">
                          Due {selectedDetails.obligation.dueDate} ·{" "}
                          {selectedDetails.obligation.billingFrequency.replace("_", " ")}
                        </p>
                      </div>
                      <IconButton
                        label="Close details"
                        size="xs"
                        onClick={() => setSelectedDetails(null)}
                      >
                        <X size={14} />
                      </IconButton>
                    </div>

                    <div className="grid grid-cols-3 gap-2 text-xs p-2.5 rounded-[var(--radius-md)] bg-[var(--bg-secondary)]">
                      <div>
                        <p className="text-[var(--text-muted)]">Due</p>
                        <p className="font-semibold text-[var(--text-primary)] tabular-nums">
                          {fmtMoney(selectedDetails.obligation.amount, selectedDetails.obligation.currency)}
                        </p>
                      </div>
                      <div>
                        <p className="text-[var(--text-muted)]">Paid</p>
                        <p className="font-semibold text-[var(--status-success)] tabular-nums">
                          {fmtMoney(selectedDetails.obligation.totalPaid, selectedDetails.obligation.currency)}
                        </p>
                      </div>
                      <div>
                        <p className="text-[var(--text-muted)]">Remaining</p>
                        <p className="font-semibold text-[var(--text-primary)] tabular-nums">
                          {fmtMoney(selectedDetails.obligation.remainingBalance, selectedDetails.obligation.currency)}
                        </p>
                      </div>
                    </div>

                    <div className="space-y-2">
                      <SectionHeader
                        title="Payment History"
                        meta={`${selectedDetails.payments.length} record${selectedDetails.payments.length === 1 ? "" : "s"}`}
                      />
                      {selectedDetails.payments.length === 0 ? (
                        <p className="text-xs text-[var(--text-muted)]">No payments recorded yet.</p>
                      ) : (
                        <div className="divide-y divide-[var(--border-subtle)] border border-[var(--border-subtle)] rounded-[var(--radius-md)]">
                          {selectedDetails.payments.map((p) => (
                            <div key={p.id} className="px-3 py-2 flex items-center justify-between text-xs">
                              <div>
                                <p className="font-medium text-[var(--text-primary)] tabular-nums">
                                  {fmtMoney(p.amountPaid, p.currency)}
                                </p>
                                <p className="text-[11px] text-[var(--text-muted)]">
                                  {p.paymentDate}
                                  {p.paymentMethod ? ` · ${p.paymentMethod}` : ""}
                                </p>
                              </div>
                              <Badge tone={p.recordStatus === "REVERSED" ? "neutral" : "success"}>
                                {p.recordStatus}
                              </Badge>
                            </div>
                          ))}
                        </div>
                      )}
                    </div>
                  </Card>
                </div>
              )}
            </div>
          )}

          {/* TAB 2: SUBSCRIPTIONS */}
          {tab === "subscriptions" && (
            <>
              {subscriptions.length === 0 ? (
                <EmptyState
                  icon={<Repeat size={20} />}
                  title="No subscriptions tracked"
                  description="Track streaming, cloud storage, software, and domain renewals to avoid surprise charges."
                  action={
                    <Button variant="primary" size="sm" onClick={() => setSubDialogOpen(true)}>
                      Add Subscription
                    </Button>
                  }
                />
              ) : (
                <Card padding="none" className="divide-y divide-[var(--border-subtle)] overflow-hidden">
                  {subscriptions.map((sub) => (
                    <div
                      key={sub.id}
                      className="px-4 py-3 flex flex-wrap items-center justify-between gap-3"
                    >
                      <div className="min-w-0">
                        <div className="flex items-center gap-2">
                          <p className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                            {sub.name}
                          </p>
                          <Badge tone={sub.status === "ACTIVE" ? "success" : "neutral"}>
                            {sub.status}
                          </Badge>
                          {sub.potentiallyForgotten && (
                            <Badge tone="warning">Review needed</Badge>
                          )}
                        </div>
                        <p className="text-[11px] text-[var(--text-muted)] mt-0.5">
                          {sub.provider || sub.category} · {sub.billingCycle.replace("_", " ")} · Next billing{" "}
                          {sub.nextBillingDate} · Est. {fmtMoney(sub.estimatedAnnualAmount, sub.currency)}/yr
                        </p>
                      </div>
                      <div className="flex items-center gap-3 shrink-0">
                        <span className="text-[13px] font-semibold text-[var(--text-primary)] tabular-nums">
                          {fmtMoney(sub.amount, sub.currency)}
                        </span>
                        {sub.status === "ACTIVE" && (
                          <Button
                            variant="ghost"
                            size="xs"
                            onClick={() => setCancelSubTarget(sub)}
                          >
                            Cancel
                          </Button>
                        )}
                      </div>
                    </div>
                  ))}
                </Card>
              )}
            </>
          )}

          {/* TAB 3: PAYMENT HISTORY */}
          {tab === "history" && (
            <>
              {payments.length === 0 ? (
                <EmptyState
                  icon={<History size={20} />}
                  title="No payments recorded yet"
                  description="Manually recorded payments appear here in an immutable chronological ledger."
                />
              ) : (
                <Card padding="none" className="divide-y divide-[var(--border-subtle)] overflow-hidden">
                  {payments.map((p) => (
                    <div key={p.id} className="px-4 py-2.5 flex items-center justify-between text-xs">
                      <div>
                        <p className="font-semibold text-[var(--text-primary)] tabular-nums">
                          {fmtMoney(p.amountPaid, p.currency)}
                        </p>
                        <p className="text-[11px] text-[var(--text-muted)]">
                          {p.paymentDate}
                          {p.paymentMethod ? ` · ${p.paymentMethod}` : ""}
                          {p.notes ? ` · ${p.notes}` : ""}
                        </p>
                      </div>
                      <Badge tone={p.recordStatus === "REVERSED" ? "neutral" : "success"}>
                        {p.recordStatus}
                      </Badge>
                    </div>
                  ))}
                </Card>
              )}
            </>
          )}

          {/* TAB 4: FINANCIAL DEADLINES */}
          {tab === "deadlines" && (
            <Card padding="none" className="overflow-hidden">
              <div className="px-4 py-3 border-b border-[var(--border-subtle)] flex items-center justify-between">
                <SectionHeader title="Upcoming Financial Deadlines" meta="Next 30 days & overdue" />
                {onNavigateRoute && (
                  <Button
                    variant="ghost"
                    size="xs"
                    leadingIcon={<Calendar size={12} />}
                    onClick={() => onNavigateRoute("calendar")}
                  >
                    Open Calendar
                  </Button>
                )}
              </div>
              {!overview || overview.upcomingDeadlines.length === 0 ? (
                <div className="p-4">
                  <EmptyState
                    icon={<Calendar size={18} />}
                    title="No upcoming financial deadlines"
                    description="Bills and subscription renewals due in the next 30 days will appear here."
                  />
                </div>
              ) : (
                <div className="divide-y divide-[var(--border-subtle)]">
                  {overview.upcomingDeadlines.map((d) => (
                    <div key={`${d.itemType}-${d.id}`} className="px-4 py-2.5 flex items-center justify-between text-xs">
                      <div>
                        <p className="font-medium text-[var(--text-primary)]">{d.title}</p>
                        <p className="text-[11px] text-[var(--text-muted)]">
                          {d.date} · {d.itemType} · {d.category.replace("_", " ")}
                        </p>
                      </div>
                      <div className="flex items-center gap-2">
                        <span className="font-semibold text-[var(--text-primary)] tabular-nums">
                          {fmtMoney(d.amount, d.currency)}
                        </span>
                        <Badge tone={d.status === "OVERDUE" ? "error" : "neutral"}>{d.status}</Badge>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </Card>
          )}
        </>
      )}

      {/* Create Obligation Dialog */}
      <Dialog
        open={obDialogOpen}
        onClose={() => setObDialogOpen(false)}
        title="Add Financial Obligation"
        description="Stored locally on your device. DayFlow Zero tracks manual payment records only."
        footer={
          <>
            <Button variant="ghost" size="sm" onClick={() => setObDialogOpen(false)}>
              Cancel
            </Button>
            <Button variant="primary" size="sm" disabled={savingOb} onClick={() => void handleCreateObligation()}>
              Save Obligation
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div className="space-y-1">
            <label htmlFor="ob-name" className="block text-xs font-medium text-[var(--text-secondary)]">
              Name
            </label>
            <Input
              id="ob-name"
              value={obName}
              onChange={(e) => setObName(e.target.value)}
              placeholder="e.g., Electricity Bill"
            />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <label htmlFor="ob-cat" className="block text-xs font-medium text-[var(--text-secondary)]">
                Category
              </label>
              <Select
                id="ob-cat"
                value={obCat}
                onChange={(e) => setObCat(e.target.value as ObligationCategory)}
                options={OBLIGATION_CATEGORIES}
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="ob-freq" className="block text-xs font-medium text-[var(--text-secondary)]">
                Frequency
              </label>
              <Select
                id="ob-freq"
                value={obFreq}
                onChange={(e) => setObFreq(e.target.value as BillingFrequency)}
                options={FREQUENCIES}
              />
            </div>
          </div>
          <div className="grid grid-cols-3 gap-3">
            <div className="space-y-1">
              <label htmlFor="ob-amt" className="block text-xs font-medium text-[var(--text-secondary)]">
                Amount
              </label>
              <Input
                id="ob-amt"
                type="number"
                step="0.01"
                value={obAmount}
                onChange={(e) => setObAmount(e.target.value)}
                placeholder="85.00"
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="ob-cur" className="block text-xs font-medium text-[var(--text-secondary)]">
                Currency
              </label>
              <Input
                id="ob-cur"
                maxLength={3}
                value={obCurrency}
                onChange={(e) => setObCurrency(e.target.value)}
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="ob-due" className="block text-xs font-medium text-[var(--text-secondary)]">
                Due Date
              </label>
              <Input
                id="ob-due"
                type="date"
                value={obDueDate}
                onChange={(e) => setObDueDate(e.target.value)}
              />
            </div>
          </div>
          <Checkbox
            label="Variable amount (amount may vary each billing cycle)"
            checked={obVariable}
            onChange={setObVariable}
          />
          <div className="space-y-1">
            <label htmlFor="ob-prov" className="block text-xs font-medium text-[var(--text-secondary)]">
              Provider / Payee (Optional)
            </label>
            <Input
              id="ob-prov"
              value={obProvider}
              onChange={(e) => setObProvider(e.target.value)}
              placeholder="Utility company, landlord..."
            />
          </div>
          <div className="space-y-1">
            <label htmlFor="ob-notes" className="block text-xs font-medium text-[var(--text-secondary)]">
              Notes (Optional)
            </label>
            <Textarea id="ob-notes" rows={2} value={obNotes} onChange={(e) => setObNotes(e.target.value)} />
          </div>
        </div>
      </Dialog>

      {/* Record Payment Dialog */}
      <Dialog
        open={payTarget !== null}
        onClose={() => setPayTarget(null)}
        title={payTarget ? `Record Payment — ${payTarget.name}` : "Record Payment"}
        description="Appends an immutable local payment record. Supports full and partial payments."
        footer={
          <>
            <Button variant="ghost" size="sm" onClick={() => setPayTarget(null)}>
              Cancel
            </Button>
            <Button variant="primary" size="sm" disabled={savingPay} onClick={() => void handleRecordPayment()}>
              Confirm Payment
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <label htmlFor="pay-amt" className="block text-xs font-medium text-[var(--text-secondary)]">
                Amount Paid ({payTarget?.currency})
              </label>
              <Input
                id="pay-amt"
                type="number"
                step="0.01"
                value={payAmount}
                onChange={(e) => setPayAmount(e.target.value)}
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="pay-date" className="block text-xs font-medium text-[var(--text-secondary)]">
                Payment Date
              </label>
              <Input
                id="pay-date"
                type="date"
                value={payDate}
                onChange={(e) => setPayDate(e.target.value)}
              />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <label htmlFor="pay-method" className="block text-xs font-medium text-[var(--text-secondary)]">
                Payment Method (Optional)
              </label>
              <Input
                id="pay-method"
                value={payMethod}
                onChange={(e) => setPayMethod(e.target.value)}
                placeholder="UPI, Bank Transfer, Card"
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="pay-ref" className="block text-xs font-medium text-[var(--text-secondary)]">
                Reference (Optional)
              </label>
              <Input
                id="pay-ref"
                value={payRef}
                onChange={(e) => setPayRef(e.target.value)}
                placeholder="Receipt # or last 4"
              />
            </div>
          </div>
          <div className="space-y-1">
            <label htmlFor="pay-notes" className="block text-xs font-medium text-[var(--text-secondary)]">
              Notes (Optional)
            </label>
            <Textarea id="pay-notes" rows={2} value={payNotes} onChange={(e) => setPayNotes(e.target.value)} />
          </div>
        </div>
      </Dialog>

      {/* Add Subscription Dialog */}
      <Dialog
        open={subDialogOpen}
        onClose={() => setSubDialogOpen(false)}
        title="Add Subscription"
        description="Track recurring services and receive renewal reminders locally."
        footer={
          <>
            <Button variant="ghost" size="sm" onClick={() => setSubDialogOpen(false)}>
              Cancel
            </Button>
            <Button variant="primary" size="sm" disabled={savingSub} onClick={() => void handleCreateSubscription()}>
              Save Subscription
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div className="space-y-1">
            <label htmlFor="sub-name" className="block text-xs font-medium text-[var(--text-secondary)]">
              Subscription Name
            </label>
            <Input
              id="sub-name"
              value={subName}
              onChange={(e) => setSubName(e.target.value)}
              placeholder="e.g., iCloud+ Storage"
            />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <label htmlFor="sub-prov" className="block text-xs font-medium text-[var(--text-secondary)]">
                Provider
              </label>
              <Input
                id="sub-prov"
                value={subProvider}
                onChange={(e) => setSubProvider(e.target.value)}
                placeholder="Apple, Spotify, JetBrains"
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="sub-cat" className="block text-xs font-medium text-[var(--text-secondary)]">
                Category
              </label>
              <Select
                id="sub-cat"
                value={subCategory}
                onChange={(e) => setSubCategory(e.target.value)}
                options={[
                  { value: "SOFTWARE", label: "Software" },
                  { value: "STREAMING", label: "Streaming" },
                  { value: "MUSIC", label: "Music" },
                  { value: "CLOUD_STORAGE", label: "Cloud Storage" },
                  { value: "DOMAIN_HOSTING", label: "Domain & Hosting" },
                  { value: "MEMBERSHIP", label: "Membership" },
                  { value: "OTHER", label: "Other" },
                ]}
              />
            </div>
          </div>
          <div className="grid grid-cols-3 gap-3">
            <div className="space-y-1">
              <label htmlFor="sub-amt" className="block text-xs font-medium text-[var(--text-secondary)]">
                Amount
              </label>
              <Input
                id="sub-amt"
                type="number"
                step="0.01"
                value={subAmount}
                onChange={(e) => setSubAmount(e.target.value)}
                placeholder="9.99"
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="sub-cur" className="block text-xs font-medium text-[var(--text-secondary)]">
                Currency
              </label>
              <Input
                id="sub-cur"
                maxLength={3}
                value={subCurrency}
                onChange={(e) => setSubCurrency(e.target.value)}
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="sub-cycle" className="block text-xs font-medium text-[var(--text-secondary)]">
                Billing Cycle
              </label>
              <Select
                id="sub-cycle"
                value={subCycle}
                onChange={(e) => setSubCycle(e.target.value as BillingFrequency)}
                options={SUB_CYCLES}
              />
            </div>
          </div>
          <div className="space-y-1">
            <label htmlFor="sub-next" className="block text-xs font-medium text-[var(--text-secondary)]">
              Next Billing Date
            </label>
            <Input
              id="sub-next"
              type="date"
              value={subNextDate}
              onChange={(e) => setSubNextDate(e.target.value)}
            />
          </div>
          <Checkbox label="Auto-renewal enabled" checked={subAutoRenew} onChange={setSubAutoRenew} />
        </div>
      </Dialog>

      <ConfirmDialog
        open={cancelSubTarget !== null}
        onClose={() => setCancelSubTarget(null)}
        onConfirm={() => void handleConfirmCancelSub()}
        title="Cancel subscription tracking?"
        description="Marks the subscription cancelled locally and cancels future renewal reminders. Remember to cancel with the external provider as well."
        confirmLabel="Cancel Subscription"
        danger
      />

      <ConfirmDialog
        open={archiveObTarget !== null}
        onClose={() => setArchiveObTarget(null)}
        onConfirm={() => void handleConfirmArchiveOb()}
        title="Archive obligation?"
        description="Removes the obligation from active lists and cancels pending reminders while preserving payment history."
        confirmLabel="Archive"
      />
    </div>
  );
}
