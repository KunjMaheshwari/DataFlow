import { useCallback, useEffect, useMemo, useState, type ReactNode } from "react";
import {
  AlertTriangle,
  Briefcase,
  CheckCircle2,
  CreditCard,
  Eye,
  EyeOff,
  FileBadge,
  History,
  Pencil,
  Plus,
  RefreshCw,
  Search,
  Shield,
  ShieldCheck,
  Trash2,
  X,
} from "lucide-react";
import { cn } from "@/lib/utils";
import { Button, IconButton } from "@/components/ui/Button";
import { Checkbox, Select } from "@/components/ui/Controls";
import { Badge, Card, PageHeader, SectionHeader, Table, Tabs } from "@/components/ui/Surface";
import { EmptyState, ErrorState, LoadingState, useToast } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import { useSettings } from "@/features/settings/SettingsProvider";
import type {
  AdminBillItem,
  AdminExpiringDocumentItem,
  AdminInsurancePolicyItem,
  AdminSubscriptionItem,
  AdminWarrantyItem,
  BillingFrequency,
  BillPaymentItem,
  CurrencyCostSummary,
  ExpiringDocumentCategory,
  InsuranceCoverageType,
  PersonalAdminOverview,
} from "@/lib/api/client";
import {
  COMMON_CURRENCIES,
  formatDurationDays,
  formatMinorAmount,
  formatRelativeDays,
  minorToMajorInput,
  parseMajorToMinor,
} from "@/features/personal-admin/currencyFormat";

type AdminSectionTab =
  | "overview"
  | "bills"
  | "subscriptions"
  | "insurance"
  | "warranties"
  | "documents";

const FREQUENCY_OPTIONS: { value: BillingFrequency; label: string }[] = [
  { value: "WEEKLY", label: "Weekly" },
  { value: "MONTHLY", label: "Monthly" },
  { value: "QUARTERLY", label: "Quarterly" },
  { value: "HALF_YEARLY", label: "Half-yearly" },
  { value: "YEARLY", label: "Yearly" },
  { value: "CUSTOM", label: "Custom interval (days)" },
];

const BILL_CATEGORIES = [
  "UTILITIES",
  "ELECTRICITY",
  "INTERNET",
  "MOBILE",
  "RENT",
  "WATER",
  "GAS",
  "CREDIT_CARD",
  "LOAN",
  "OTHER",
];

const SUBSCRIPTION_CATEGORIES = [
  "SOFTWARE",
  "STREAMING",
  "CLOUD",
  "MEMBERSHIP",
  "NEWS",
  "FITNESS",
  "OTHER",
];

const COVERAGE_TYPES: { value: InsuranceCoverageType; label: string }[] = [
  { value: "HEALTH", label: "Health" },
  { value: "VEHICLE", label: "Vehicle" },
  { value: "LIFE", label: "Life" },
  { value: "TRAVEL", label: "Travel" },
  { value: "HOME", label: "Home" },
  { value: "OTHER", label: "Other" },
];

const DOCUMENT_CATEGORIES: { value: ExpiringDocumentCategory; label: string }[] = [
  { value: "DRIVING_LICENCE", label: "Driving Licence" },
  { value: "PASSPORT", label: "Passport" },
  { value: "VEHICLE_REGISTRATION", label: "Vehicle Registration" },
  { value: "IDENTITY", label: "Identity Document" },
  { value: "CERTIFICATE", label: "Professional Certificate" },
  { value: "MEMBERSHIP", label: "Membership Card" },
  { value: "OTHER", label: "Other" },
];

function billStatusTone(status: AdminBillItem["effectiveStatus"]) {
  switch (status) {
    case "OVERDUE":
      return "error" as const;
    case "DUE":
      return "warning" as const;
    case "PAID":
      return "success" as const;
    case "CANCELLED":
      return "neutral" as const;
    default:
      return "info" as const;
  }
}

function expiryStatusTone(status: "ACTIVE" | "EXPIRING_SOON" | "EXPIRED" | "CANCELLED") {
  switch (status) {
    case "EXPIRED":
      return "error" as const;
    case "EXPIRING_SOON":
      return "warning" as const;
    case "CANCELLED":
      return "neutral" as const;
    default:
      return "success" as const;
  }
}

function Modal({
  open,
  title,
  subtitle,
  onClose,
  children,
}: {
  open: boolean;
  title: string;
  subtitle?: string;
  onClose: () => void;
  children: ReactNode;
}) {
  if (!open) return null;
  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={title}
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/45 p-4"
    >
      <div className="w-full max-w-lg max-h-[90vh] overflow-y-auto rounded-[var(--radius-lg)] bg-[var(--bg-elevated)] border border-[var(--border-default)] shadow-[var(--shadow-lg)] p-5 space-y-4">
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <h2 className="text-[15px] font-semibold text-[var(--text-primary)]">{title}</h2>
            {subtitle && <p className="text-xs text-[var(--text-secondary)] mt-0.5">{subtitle}</p>}
          </div>
          <IconButton label="Close dialog" onClick={onClose}>
            <X size={15} />
          </IconButton>
        </div>
        {children}
      </div>
    </div>
  );
}

function FieldLabel({ label, required, children }: { label: string; required?: boolean; children: ReactNode }) {
  return (
    <label className="block space-y-1">
      <span className="text-xs font-medium text-[var(--text-secondary)]">
        {label}
        {required && <span className="text-[var(--status-error)] ml-0.5">*</span>}
      </span>
      {children}
    </label>
  );
}

const INPUT_CLASS =
  "w-full h-[var(--control-height-md)] px-3 text-[13px] bg-[var(--bg-elevated)] text-[var(--text-primary)] border border-[var(--border-default)] rounded-[var(--radius-md)] focus:border-[var(--accent)] focus:outline-none";

const TEXTAREA_CLASS =
  "w-full p-2.5 text-[13px] bg-[var(--bg-elevated)] text-[var(--text-primary)] border border-[var(--border-default)] rounded-[var(--radius-md)] focus:border-[var(--accent)] focus:outline-none";

export function PersonalAdminView() {
  const { apiClient } = useBackendRuntime();
  const { settings } = useSettings();
  const { notify } = useToast();

  const timezone = settings.regional.timezone || "UTC";

  const [tab, setTab] = useState<AdminSectionTab>("overview");
  const [overview, setOverview] = useState<PersonalAdminOverview | null>(null);
  const [bills, setBills] = useState<AdminBillItem[]>([]);
  const [subscriptions, setSubscriptions] = useState<AdminSubscriptionItem[]>([]);
  const [subCostSummaries, setSubCostSummaries] = useState<CurrencyCostSummary[]>([]);
  const [insurance, setInsurance] = useState<AdminInsurancePolicyItem[]>([]);
  const [warranties, setWarranties] = useState<AdminWarrantyItem[]>([]);
  const [documents, setDocuments] = useState<AdminExpiringDocumentItem[]>([]);

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  // Filters & sorting per section
  const [searchQuery, setSearchQuery] = useState("");
  const [billStatusFilter, setBillStatusFilter] = useState("");
  const [billSort, setBillSort] = useState("dueDate");
  const [subStatusFilter, setSubStatusFilter] = useState("");
  const [subSort, setSubSort] = useState("nextRenewalDate");
  const [insStatusFilter, setInsStatusFilter] = useState("");
  const [insCoverageFilter, setInsCoverageFilter] = useState("");
  const [insSort, setInsSort] = useState("expirationDate");
  const [warStatusFilter, setWarStatusFilter] = useState("");
  const [warSort, setWarSort] = useState("warrantyExpirationDate");
  const [docStatusFilter, setDocStatusFilter] = useState("");
  const [docCategoryFilter, setDocCategoryFilter] = useState("");
  const [docSort, setDocSort] = useState("expirationDate");

  // Reveal sensitive identifiers only when user explicitly clicks eye toggle
  const [revealedIds, setRevealedIds] = useState<Record<string, boolean>>({});
  const toggleReveal = (id: string) =>
    setRevealedIds((prev) => ({ ...prev, [id]: !prev[id] }));

  // Modals
  const [billModalOpen, setBillModalOpen] = useState(false);
  const [editingBill, setEditingBill] = useState<AdminBillItem | null>(null);
  const [paymentBill, setPaymentBill] = useState<AdminBillItem | null>(null);
  const [historyBill, setHistoryBill] = useState<AdminBillItem | null>(null);
  const [billPayments, setBillPayments] = useState<BillPaymentItem[]>([]);
  const [historyLoading, setHistoryLoading] = useState(false);

  const [subModalOpen, setSubModalOpen] = useState(false);
  const [editingSub, setEditingSub] = useState<AdminSubscriptionItem | null>(null);

  const [insModalOpen, setInsModalOpen] = useState(false);
  const [editingIns, setEditingIns] = useState<AdminInsurancePolicyItem | null>(null);

  const [warModalOpen, setWarModalOpen] = useState(false);
  const [editingWar, setEditingWar] = useState<AdminWarrantyItem | null>(null);

  const [docModalOpen, setDocModalOpen] = useState(false);
  const [editingDoc, setEditingDoc] = useState<AdminExpiringDocumentItem | null>(null);

  const [confirmDelete, setConfirmDelete] = useState<{
    kind: "bill" | "subscription" | "insurance" | "warranty" | "document";
    id: string;
    label: string;
  } | null>(null);

  const defaultCurrency = overview?.defaultCurrency || "USD";

  const loadAll = useCallback(async () => {
    if (!apiClient?.getPersonalAdminOverview) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [ov, billRes, subRes, insRes, warRes, docRes] = await Promise.all([
        apiClient.getPersonalAdminOverview(timezone),
        apiClient.listAdminBills?.({
          status: billStatusFilter || undefined,
          query: searchQuery || undefined,
          sort: billSort,
          dir: "asc",
          size: 50,
        }),
        apiClient.listAdminSubscriptions?.({
          status: subStatusFilter || undefined,
          query: searchQuery || undefined,
          sort: subSort,
          dir: "asc",
          size: 50,
        }),
        apiClient.listAdminInsurance?.({
          coverageType: insCoverageFilter || undefined,
          status: insStatusFilter || undefined,
          query: searchQuery || undefined,
          sort: insSort,
          dir: "asc",
          size: 50,
        }),
        apiClient.listAdminWarranties?.({
          status: warStatusFilter || undefined,
          query: searchQuery || undefined,
          sort: warSort,
          dir: "asc",
          size: 50,
        }),
        apiClient.listAdminExpiringDocuments?.({
          category: docCategoryFilter || undefined,
          status: docStatusFilter || undefined,
          query: searchQuery || undefined,
          sort: docSort,
          dir: "asc",
          size: 50,
        }),
      ]);
      setOverview(ov);
      if (billRes) setBills(billRes.items);
      if (subRes) {
        setSubscriptions(subRes.items);
        setSubCostSummaries(subRes.costSummaries);
      }
      if (insRes) setInsurance(insRes.items);
      if (warRes) setWarranties(warRes.items);
      if (docRes) setDocuments(docRes.items);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load Personal Admin records.");
    } finally {
      setLoading(false);
    }
  }, [
    apiClient,
    timezone,
    searchQuery,
    billStatusFilter,
    billSort,
    subStatusFilter,
    subSort,
    insCoverageFilter,
    insStatusFilter,
    insSort,
    warStatusFilter,
    warSort,
    docCategoryFilter,
    docStatusFilter,
    docSort,
  ]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  const currencyChoices = useMemo(() => {
    const set = new Set([defaultCurrency, ...COMMON_CURRENCIES]);
    return Array.from(set).map((c) => ({ value: c, label: c }));
  }, [defaultCurrency]);

  const openPaymentHistory = async (bill: AdminBillItem) => {
    setHistoryBill(bill);
    setBillPayments([]);
    if (!apiClient?.listAdminBillPayments) return;
    setHistoryLoading(true);
    try {
      const list = await apiClient.listAdminBillPayments(bill.id);
      setBillPayments(list);
    } catch (err) {
      notify({
        title: "Could not load payment history",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    } finally {
      setHistoryLoading(false);
    }
  };

  const handleConfirmDelete = async () => {
    if (!confirmDelete || !apiClient) return;
    try {
      switch (confirmDelete.kind) {
        case "bill":
          await apiClient.deleteAdminBill?.(confirmDelete.id);
          break;
        case "subscription":
          await apiClient.deleteAdminSubscription?.(confirmDelete.id);
          break;
        case "insurance":
          await apiClient.deleteAdminInsurance?.(confirmDelete.id);
          break;
        case "warranty":
          await apiClient.deleteAdminWarranty?.(confirmDelete.id);
          break;
        case "document":
          await apiClient.deleteAdminExpiringDocument?.(confirmDelete.id);
          break;
      }
      notify({ title: `Removed "${confirmDelete.label}"`, tone: "success" });
      setConfirmDelete(null);
      await loadAll();
    } catch (err) {
      notify({
        title: "Delete failed",
        description: err instanceof Error ? err.message : "Could not remove record.",
        tone: "error",
      });
    }
  };

  const handleCancelSubscription = async (sub: AdminSubscriptionItem) => {
    if (!apiClient?.updateAdminSubscription) return;
    try {
      await apiClient.updateAdminSubscription(sub.id, {
        status: sub.status === "ACTIVE" ? "CANCELLED" : "ACTIVE",
      });
      notify({
        title: sub.status === "ACTIVE" ? `Marked "${sub.name}" cancelled` : `Reactivated "${sub.name}"`,
        tone: "success",
      });
      await loadAll();
    } catch (err) {
      notify({
        title: "Update failed",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    }
  };

  return (
    <div className="space-y-5">
      <PageHeader
        title="Personal Admin"
        description="Track bills, subscriptions, insurance policies, warranties, and expiring documents locally."
        badge={<Badge tone="neutral">Local-only</Badge>}
        actions={
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              leadingIcon={<RefreshCw size={13} />}
              onClick={() => void loadAll()}
            >
              Refresh
            </Button>
            {tab === "bills" || tab === "overview" ? (
              <Button
                variant="primary"
                size="sm"
                leadingIcon={<Plus size={14} />}
                onClick={() => {
                  setEditingBill(null);
                  setBillModalOpen(true);
                }}
              >
                Add Bill
              </Button>
            ) : tab === "subscriptions" ? (
              <Button
                variant="primary"
                size="sm"
                leadingIcon={<Plus size={14} />}
                onClick={() => {
                  setEditingSub(null);
                  setSubModalOpen(true);
                }}
              >
                Add Subscription
              </Button>
            ) : tab === "insurance" ? (
              <Button
                variant="primary"
                size="sm"
                leadingIcon={<Plus size={14} />}
                onClick={() => {
                  setEditingIns(null);
                  setInsModalOpen(true);
                }}
              >
                Add Policy
              </Button>
            ) : tab === "warranties" ? (
              <Button
                variant="primary"
                size="sm"
                leadingIcon={<Plus size={14} />}
                onClick={() => {
                  setEditingWar(null);
                  setWarModalOpen(true);
                }}
              >
                Add Warranty
              </Button>
            ) : (
              <Button
                variant="primary"
                size="sm"
                leadingIcon={<Plus size={14} />}
                onClick={() => {
                  setEditingDoc(null);
                  setDocModalOpen(true);
                }}
              >
                Add Document
              </Button>
            )}
          </div>
        }
      />

      <div className="flex flex-wrap items-center justify-between gap-3">
        <Tabs
          activeId={tab}
          onChange={(id) => setTab(id as AdminSectionTab)}
          items={[
            { id: "overview", label: "Overview" },
            { id: "bills", label: "Bills", badge: String(bills.length) },
            { id: "subscriptions", label: "Subscriptions", badge: String(subscriptions.length) },
            { id: "insurance", label: "Insurance", badge: String(insurance.length) },
            { id: "warranties", label: "Warranties", badge: String(warranties.length) },
            { id: "documents", label: "Documents", badge: String(documents.length) },
          ]}
        />

        {tab !== "overview" && (
          <div className="relative w-full sm:w-64">
            <Search
              size={14}
              aria-hidden="true"
              className="pointer-events-none absolute left-2.5 top-1/2 -translate-y-1/2 text-[var(--text-muted)]"
            />
            <input
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search records..."
              aria-label="Search Personal Admin records"
              className={cn(INPUT_CLASS, "pl-8")}
            />
          </div>
        )}
      </div>

      {loading ? (
        <Card padding="lg">
          <LoadingState
            label="Loading Personal Admin..."
            detail="Reading persisted obligations from local SQLite."
          />
        </Card>
      ) : error ? (
        <ErrorState
          title="Unable to load Personal Admin"
          message={error}
          onRetry={() => void loadAll()}
        />
      ) : (
        <>
          {/* 1. OVERVIEW */}
          {tab === "overview" && (
            <div className="space-y-5">
              <div className="grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-7 gap-3">
                {[
                  {
                    label: "Active Obligations",
                    value: overview?.totalActiveObligations ?? 0,
                    tone: "text-[var(--text-primary)]",
                  },
                  {
                    label: "Bills Due Soon",
                    value: overview?.billsDueSoon ?? 0,
                    tone: "text-[var(--status-warning)]",
                  },
                  {
                    label: "Sub Renewals",
                    value: overview?.upcomingSubscriptionRenewals ?? 0,
                    tone: "text-[var(--accent)]",
                  },
                  {
                    label: "Insurance Renewals",
                    value: overview?.insuranceRenewalsSoon ?? 0,
                    tone: "text-[var(--text-primary)]",
                  },
                  {
                    label: "Expiring Warranties",
                    value: overview?.expiringWarranties ?? 0,
                    tone: "text-[var(--text-primary)]",
                  },
                  {
                    label: "Expiring Documents",
                    value: overview?.expiringDocuments ?? 0,
                    tone: "text-[var(--text-primary)]",
                  },
                  {
                    label: "Overdue",
                    value: overview?.overdueObligations ?? 0,
                    tone:
                      (overview?.overdueObligations ?? 0) > 0
                        ? "text-[var(--status-error)]"
                        : "text-[var(--status-success)]",
                  },
                ].map((stat) => (
                  <Card key={stat.label} padding="sm">
                    <p className="text-[11px] font-medium text-[var(--text-muted)]">{stat.label}</p>
                    <p className={cn("text-xl font-semibold tabular-nums mt-1", stat.tone)}>
                      {stat.value}
                    </p>
                  </Card>
                ))}
              </div>

              {/* Per-currency subscription summaries (never mixed across currencies) */}
              <Card>
                <SectionHeader
                  title="Recurring Subscription Cost Summary"
                  meta="Grouped strictly by currency (no estimated FX conversions)"
                  action={
                    <Button variant="ghost" size="xs" onClick={() => setTab("subscriptions")}>
                      Manage Subscriptions
                    </Button>
                  }
                />
                {!overview || overview.subscriptionCostSummaries.length === 0 ? (
                  <p className="text-xs text-[var(--text-secondary)]">
                    No active recurring subscriptions recorded yet.
                  </p>
                ) : (
                  <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                    {overview.subscriptionCostSummaries.map((sum) => (
                      <div
                        key={sum.currency}
                        className="p-3 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] space-y-1"
                      >
                        <div className="flex items-center justify-between">
                          <Badge tone="accent">{sum.currency}</Badge>
                          <span className="text-[11px] text-[var(--text-muted)]">
                            {sum.activeCount} active
                          </span>
                        </div>
                        <p className="text-sm font-semibold tabular-nums text-[var(--text-primary)]">
                          {formatMinorAmount(
                            sum.monthlyEquivalentMinor,
                            sum.currency,
                            sum.minorUnitDigits
                          )}{" "}
                          <span className="text-[11px] font-normal text-[var(--text-muted)]">
                            / month eq.
                          </span>
                        </p>
                        <p className="text-xs tabular-nums text-[var(--text-secondary)]">
                          {formatMinorAmount(
                            sum.annualEquivalentMinor,
                            sum.currency,
                            sum.minorUnitDigits
                          )}{" "}
                          / year eq.
                        </p>
                      </div>
                    ))}
                  </div>
                )}
              </Card>

              {/* Upcoming Obligations Timeline */}
              <Card>
                <SectionHeader
                  title="Upcoming Obligations Timeline"
                  meta="Bills, renewals, warranties, and documents sorted by target date"
                />
                {!overview || overview.upcomingTimeline.length === 0 ? (
                  <EmptyState
                    icon={<Briefcase size={18} />}
                    title="No upcoming administrative obligations"
                    description="Add a bill, subscription, insurance policy, warranty, or expiring document to track it here."
                    action={
                      <Button
                        variant="primary"
                        size="sm"
                        leadingIcon={<Plus size={14} />}
                        onClick={() => {
                          setEditingBill(null);
                          setBillModalOpen(true);
                        }}
                      >
                        Add First Bill
                      </Button>
                    }
                  />
                ) : (
                  <div className="divide-y divide-[var(--border-subtle)]">
                    {overview.upcomingTimeline.map((item) => (
                      <div
                        key={`${item.section}-${item.id}`}
                        className="py-2.5 flex flex-wrap items-center justify-between gap-3"
                      >
                        <div className="min-w-0 space-y-0.5">
                          <div className="flex items-center gap-2">
                            <Badge tone={item.overdue ? "error" : "neutral"}>{item.section}</Badge>
                            <span className="text-[13px] font-medium text-[var(--text-primary)] truncate">
                              {item.title}
                            </span>
                          </div>
                          <p className="text-xs text-[var(--text-secondary)]">
                            {item.subtitle ? `${item.subtitle} · ` : ""}
                            {item.targetDate} · {formatRelativeDays(item.daysRemaining)}
                          </p>
                        </div>
                        <div className="flex items-center gap-2.5 shrink-0">
                          {item.amountMinor !== null && item.currency && (
                            <span className="text-xs font-mono font-medium text-[var(--text-primary)] tabular-nums">
                              {formatMinorAmount(item.amountMinor, item.currency)}
                            </span>
                          )}
                          <Badge tone={item.overdue ? "error" : "info"}>{item.statusLabel}</Badge>
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </Card>
            </div>
          )}

          {/* 2. BILLS */}
          {tab === "bills" && (
            <div className="space-y-4">
              <div className="flex flex-wrap items-center gap-2.5">
                <div className="w-44">
                  <Select
                    aria-label="Filter bills by status"
                    value={billStatusFilter}
                    onChange={(e) => setBillStatusFilter(e.target.value)}
                    options={[
                      { value: "", label: "All statuses" },
                      { value: "DUE", label: "Due soon" },
                      { value: "OVERDUE", label: "Overdue" },
                      { value: "UPCOMING", label: "Upcoming" },
                      { value: "PAID", label: "Paid" },
                      { value: "CANCELLED", label: "Cancelled" },
                    ]}
                  />
                </div>
                <div className="w-44">
                  <Select
                    aria-label="Sort bills"
                    value={billSort}
                    onChange={(e) => setBillSort(e.target.value)}
                    options={[
                      { value: "dueDate", label: "Sort: Due date" },
                      { value: "amountMinor", label: "Sort: Amount" },
                      { value: "status", label: "Sort: Status" },
                      { value: "title", label: "Sort: Title" },
                    ]}
                  />
                </div>
              </div>

              {bills.length === 0 ? (
                <Card>
                  <EmptyState
                    icon={<CreditCard size={18} />}
                    title="No bills match your filters"
                    description="Track electricity, rent, internet, credit card statements, and other recurring bills locally."
                    action={
                      <Button
                        variant="primary"
                        size="sm"
                        leadingIcon={<Plus size={14} />}
                        onClick={() => {
                          setEditingBill(null);
                          setBillModalOpen(true);
                        }}
                      >
                        Add Bill
                      </Button>
                    }
                  />
                </Card>
              ) : (
                <Table
                  rows={bills}
                  rowKey={(b) => b.id}
                  columns={[
                    {
                      key: "title",
                      header: "Bill",
                      render: (b) => (
                        <div>
                          <p className="font-medium text-[var(--text-primary)]">{b.title}</p>
                          <p className="text-xs text-[var(--text-muted)]">
                            {b.provider || b.category} · {b.billingFrequency}
                          </p>
                        </div>
                      ),
                    },
                    {
                      key: "dueDate",
                      header: "Due Date",
                      render: (b) => (
                        <div>
                          <p className="tabular-nums">{b.dueDate}</p>
                          <p className="text-xs text-[var(--text-muted)]">
                            {b.effectiveStatus === "PAID" || b.effectiveStatus === "CANCELLED"
                              ? b.effectiveStatus
                              : formatRelativeDays(b.daysUntilDue)}
                          </p>
                        </div>
                      ),
                    },
                    {
                      key: "amount",
                      header: "Amount",
                      align: "right",
                      render: (b) => (
                        <span className="font-mono tabular-nums font-medium">
                          {formatMinorAmount(b.amountMinor, b.currency)}
                        </span>
                      ),
                    },
                    {
                      key: "status",
                      header: "Status",
                      render: (b) => (
                        <Badge tone={billStatusTone(b.effectiveStatus)}>{b.effectiveStatus}</Badge>
                      ),
                    },
                    {
                      key: "actions",
                      header: "Actions",
                      align: "right",
                      render: (b) => (
                        <div className="inline-flex items-center gap-1">
                          {b.status !== "CANCELLED" && (
                            <Button
                              variant="outline"
                              size="xs"
                              leadingIcon={<CheckCircle2 size={12} />}
                              onClick={() => setPaymentBill(b)}
                            >
                              Record Payment
                            </Button>
                          )}
                          <IconButton
                            label="Payment history"
                            onClick={() => void openPaymentHistory(b)}
                          >
                            <History size={14} />
                          </IconButton>
                          <IconButton
                            label="Edit bill"
                            onClick={() => {
                              setEditingBill(b);
                              setBillModalOpen(true);
                            }}
                          >
                            <Pencil size={14} />
                          </IconButton>
                          <IconButton
                            label="Delete bill"
                            onClick={() =>
                              setConfirmDelete({ kind: "bill", id: b.id, label: b.title })
                            }
                          >
                            <Trash2 size={14} />
                          </IconButton>
                        </div>
                      ),
                    },
                  ]}
                />
              )}
            </div>
          )}

          {/* 3. SUBSCRIPTIONS */}
          {tab === "subscriptions" && (
            <div className="space-y-4">
              {subCostSummaries.length > 0 && (
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                  {subCostSummaries.map((sum) => (
                    <Card key={sum.currency} padding="sm">
                      <div className="flex items-center justify-between">
                        <span className="text-xs font-medium text-[var(--text-secondary)]">
                          Active ({sum.currency})
                        </span>
                        <Badge tone="accent">{sum.activeCount}</Badge>
                      </div>
                      <p className="text-sm font-semibold tabular-nums mt-1">
                        {formatMinorAmount(
                          sum.monthlyEquivalentMinor,
                          sum.currency,
                          sum.minorUnitDigits
                        )}{" "}
                        <span className="text-xs font-normal text-[var(--text-muted)]">/ mo eq.</span>
                      </p>
                      <p className="text-xs tabular-nums text-[var(--text-muted)]">
                        {formatMinorAmount(
                          sum.annualEquivalentMinor,
                          sum.currency,
                          sum.minorUnitDigits
                        )}{" "}
                        / yr eq.
                      </p>
                    </Card>
                  ))}
                </div>
              )}

              <div className="flex flex-wrap items-center gap-2.5">
                <div className="w-44">
                  <Select
                    aria-label="Filter subscriptions by status"
                    value={subStatusFilter}
                    onChange={(e) => setSubStatusFilter(e.target.value)}
                    options={[
                      { value: "", label: "All statuses" },
                      { value: "ACTIVE", label: "Active" },
                      { value: "CANCELLED", label: "Cancelled" },
                    ]}
                  />
                </div>
                <div className="w-48">
                  <Select
                    aria-label="Sort subscriptions"
                    value={subSort}
                    onChange={(e) => setSubSort(e.target.value)}
                    options={[
                      { value: "nextRenewalDate", label: "Sort: Renewal date" },
                      { value: "costMinor", label: "Sort: Cost" },
                      { value: "name", label: "Sort: Name" },
                    ]}
                  />
                </div>
              </div>

              {subscriptions.length === 0 ? (
                <Card>
                  <EmptyState
                    icon={<RefreshCw size={18} />}
                    title="No subscriptions recorded"
                    description="Keep track of software, cloud, streaming, and membership renewals offline."
                    action={
                      <Button
                        variant="primary"
                        size="sm"
                        leadingIcon={<Plus size={14} />}
                        onClick={() => {
                          setEditingSub(null);
                          setSubModalOpen(true);
                        }}
                      >
                        Add Subscription
                      </Button>
                    }
                  />
                </Card>
              ) : (
                <Table
                  rows={subscriptions}
                  rowKey={(s) => s.id}
                  columns={[
                    {
                      key: "name",
                      header: "Subscription",
                      render: (s) => (
                        <div>
                          <p className="font-medium">{s.name}</p>
                          <p className="text-xs text-[var(--text-muted)]">
                            {s.provider || s.category} · {s.billingFrequency}
                            {s.autoRenew ? " · Auto-renew" : ""}
                          </p>
                        </div>
                      ),
                    },
                    {
                      key: "renewal",
                      header: "Next Renewal",
                      render: (s) => (
                        <div>
                          <p className="tabular-nums">{s.nextRenewalDate ?? "—"}</p>
                          {s.status === "ACTIVE" && s.daysUntilRenewal !== null && (
                            <p className="text-xs text-[var(--text-muted)]">
                              {s.renewalApproaching
                                ? "Renewal approaching"
                                : formatRelativeDays(s.daysUntilRenewal)}
                            </p>
                          )}
                        </div>
                      ),
                    },
                    {
                      key: "cost",
                      header: "Cost / Monthly Eq.",
                      align: "right",
                      render: (s) => (
                        <div className="font-mono tabular-nums">
                          <p className="font-medium">{formatMinorAmount(s.costMinor, s.currency)}</p>
                          <p className="text-[11px] text-[var(--text-muted)]">
                            {formatMinorAmount(s.monthlyEquivalentMinor, s.currency)} / mo
                          </p>
                        </div>
                      ),
                    },
                    {
                      key: "status",
                      header: "Status",
                      render: (s) => (
                        <Badge
                          tone={
                            s.status === "CANCELLED"
                              ? "neutral"
                              : s.renewalApproaching
                                ? "warning"
                                : "success"
                          }
                        >
                          {s.renewalApproaching ? "RENEWAL APPROACHING" : s.status}
                        </Badge>
                      ),
                    },
                    {
                      key: "actions",
                      header: "Actions",
                      align: "right",
                      render: (s) => (
                        <div className="inline-flex items-center gap-1">
                          <Button
                            variant="outline"
                            size="xs"
                            onClick={() => void handleCancelSubscription(s)}
                          >
                            {s.status === "ACTIVE" ? "Mark Cancelled" : "Reactivate"}
                          </Button>
                          <IconButton
                            label="Edit subscription"
                            onClick={() => {
                              setEditingSub(s);
                              setSubModalOpen(true);
                            }}
                          >
                            <Pencil size={14} />
                          </IconButton>
                          <IconButton
                            label="Delete subscription"
                            onClick={() =>
                              setConfirmDelete({ kind: "subscription", id: s.id, label: s.name })
                            }
                          >
                            <Trash2 size={14} />
                          </IconButton>
                        </div>
                      ),
                    },
                  ]}
                />
              )}
            </div>
          )}

          {/* 4. INSURANCE */}
          {tab === "insurance" && (
            <div className="space-y-4">
              <div className="flex flex-wrap items-center gap-2.5">
                <div className="w-44">
                  <Select
                    aria-label="Filter insurance coverage type"
                    value={insCoverageFilter}
                    onChange={(e) => setInsCoverageFilter(e.target.value)}
                    options={[
                      { value: "", label: "All coverage types" },
                      ...COVERAGE_TYPES,
                    ]}
                  />
                </div>
                <div className="w-44">
                  <Select
                    aria-label="Filter insurance status"
                    value={insStatusFilter}
                    onChange={(e) => setInsStatusFilter(e.target.value)}
                    options={[
                      { value: "", label: "All statuses" },
                      { value: "ACTIVE", label: "Active" },
                      { value: "EXPIRING_SOON", label: "Expiring soon" },
                      { value: "EXPIRED", label: "Expired" },
                      { value: "CANCELLED", label: "Cancelled" },
                    ]}
                  />
                </div>
                <div className="w-48">
                  <Select
                    aria-label="Sort insurance policies"
                    value={insSort}
                    onChange={(e) => setInsSort(e.target.value)}
                    options={[
                      { value: "expirationDate", label: "Sort: Expiration date" },
                      { value: "premiumMinor", label: "Sort: Premium" },
                      { value: "policyName", label: "Sort: Policy name" },
                    ]}
                  />
                </div>
              </div>

              {insurance.length === 0 ? (
                <Card>
                  <EmptyState
                    icon={<Shield size={18} />}
                    title="No insurance policies recorded"
                    description="Track health, vehicle, life, travel, and home insurance expirations locally."
                    action={
                      <Button
                        variant="primary"
                        size="sm"
                        leadingIcon={<Plus size={14} />}
                        onClick={() => {
                          setEditingIns(null);
                          setInsModalOpen(true);
                        }}
                      >
                        Add Policy
                      </Button>
                    }
                  />
                </Card>
              ) : (
                <Table
                  rows={insurance}
                  rowKey={(p) => p.id}
                  columns={[
                    {
                      key: "policy",
                      header: "Policy",
                      render: (p) => (
                        <div>
                          <p className="font-medium">{p.policyName}</p>
                          <p className="text-xs text-[var(--text-muted)]">
                            {p.coverageType}
                            {p.provider ? ` · ${p.provider}` : ""}
                          </p>
                        </div>
                      ),
                    },
                    {
                      key: "number",
                      header: "Policy No.",
                      render: (p) =>
                        p.policyNumber ? (
                          <div className="inline-flex items-center gap-1.5 font-mono text-xs">
                            <span>{revealedIds[p.id] ? p.policyNumber : p.maskedPolicyNumber}</span>
                            <IconButton
                              label={revealedIds[p.id] ? "Hide policy number" : "Show policy number"}
                              size="xs"
                              onClick={() => toggleReveal(p.id)}
                            >
                              {revealedIds[p.id] ? <EyeOff size={12} /> : <Eye size={12} />}
                            </IconButton>
                          </div>
                        ) : (
                          <span className="text-xs text-[var(--text-muted)]">—</span>
                        ),
                    },
                    {
                      key: "expiration",
                      header: "Expires",
                      render: (p) => (
                        <div>
                          <p className="tabular-nums">{p.expirationDate}</p>
                          <p className="text-xs text-[var(--text-muted)]">
                            {formatRelativeDays(p.daysUntilExpiration)}
                          </p>
                        </div>
                      ),
                    },
                    {
                      key: "premium",
                      header: "Premium",
                      align: "right",
                      render: (p) => (
                        <span className="font-mono tabular-nums">
                          {formatMinorAmount(p.premiumMinor, p.currency)}
                        </span>
                      ),
                    },
                    {
                      key: "status",
                      header: "Status",
                      render: (p) => (
                        <Badge tone={expiryStatusTone(p.effectiveStatus)}>
                          {p.effectiveStatus}
                        </Badge>
                      ),
                    },
                    {
                      key: "actions",
                      header: "Actions",
                      align: "right",
                      render: (p) => (
                        <div className="inline-flex items-center gap-1">
                          <IconButton
                            label="Edit policy"
                            onClick={() => {
                              setEditingIns(p);
                              setInsModalOpen(true);
                            }}
                          >
                            <Pencil size={14} />
                          </IconButton>
                          <IconButton
                            label="Delete policy"
                            onClick={() =>
                              setConfirmDelete({ kind: "insurance", id: p.id, label: p.policyName })
                            }
                          >
                            <Trash2 size={14} />
                          </IconButton>
                        </div>
                      ),
                    },
                  ]}
                />
              )}
            </div>
          )}

          {/* 5. WARRANTIES */}
          {tab === "warranties" && (
            <div className="space-y-4">
              <div className="flex flex-wrap items-center gap-2.5">
                <div className="w-44">
                  <Select
                    aria-label="Filter warranty status"
                    value={warStatusFilter}
                    onChange={(e) => setWarStatusFilter(e.target.value)}
                    options={[
                      { value: "", label: "All statuses" },
                      { value: "ACTIVE", label: "Active" },
                      { value: "EXPIRING_SOON", label: "Expiring soon" },
                      { value: "EXPIRED", label: "Expired" },
                    ]}
                  />
                </div>
                <div className="w-52">
                  <Select
                    aria-label="Sort warranties"
                    value={warSort}
                    onChange={(e) => setWarSort(e.target.value)}
                    options={[
                      { value: "warrantyExpirationDate", label: "Sort: Expiration date" },
                      { value: "purchaseDate", label: "Sort: Purchase date" },
                      { value: "productName", label: "Sort: Product name" },
                    ]}
                  />
                </div>
              </div>

              {warranties.length === 0 ? (
                <Card>
                  <EmptyState
                    icon={<ShieldCheck size={18} />}
                    title="No warranties tracked"
                    description="Register product purchases, warranty coverage dates, and local receipt references."
                    action={
                      <Button
                        variant="primary"
                        size="sm"
                        leadingIcon={<Plus size={14} />}
                        onClick={() => {
                          setEditingWar(null);
                          setWarModalOpen(true);
                        }}
                      >
                        Add Warranty
                      </Button>
                    }
                  />
                </Card>
              ) : (
                <Table
                  rows={warranties}
                  rowKey={(w) => w.id}
                  columns={[
                    {
                      key: "product",
                      header: "Product",
                      render: (w) => (
                        <div>
                          <p className="font-medium">{w.productName}</p>
                          <p className="text-xs text-[var(--text-muted)]">
                            {[w.brand, w.model, w.seller].filter(Boolean).join(" · ") || "—"}
                          </p>
                        </div>
                      ),
                    },
                    {
                      key: "coverage",
                      header: "Coverage",
                      render: (w) => (
                        <div>
                          <p className="tabular-nums">
                            {w.warrantyStartDate} → {w.warrantyExpirationDate}
                          </p>
                          <p className="text-xs text-[var(--text-muted)]">
                            {formatDurationDays(w.warrantyDurationDays)} ·{" "}
                            {formatRelativeDays(w.daysUntilExpiration)}
                          </p>
                        </div>
                      ),
                    },
                    {
                      key: "price",
                      header: "Price",
                      align: "right",
                      render: (w) =>
                        w.purchasePriceMinor !== null && w.currency ? (
                          <span className="font-mono tabular-nums">
                            {formatMinorAmount(w.purchasePriceMinor, w.currency)}
                          </span>
                        ) : (
                          <span className="text-xs text-[var(--text-muted)]">—</span>
                        ),
                    },
                    {
                      key: "status",
                      header: "Status",
                      render: (w) => (
                        <Badge tone={expiryStatusTone(w.effectiveStatus)}>
                          {w.effectiveStatus}
                        </Badge>
                      ),
                    },
                    {
                      key: "actions",
                      header: "Actions",
                      align: "right",
                      render: (w) => (
                        <div className="inline-flex items-center gap-1">
                          <IconButton
                            label="Edit warranty"
                            onClick={() => {
                              setEditingWar(w);
                              setWarModalOpen(true);
                            }}
                          >
                            <Pencil size={14} />
                          </IconButton>
                          <IconButton
                            label="Delete warranty"
                            onClick={() =>
                              setConfirmDelete({
                                kind: "warranty",
                                id: w.id,
                                label: w.productName,
                              })
                            }
                          >
                            <Trash2 size={14} />
                          </IconButton>
                        </div>
                      ),
                    },
                  ]}
                />
              )}
            </div>
          )}

          {/* 6. EXPIRING DOCUMENTS */}
          {tab === "documents" && (
            <div className="space-y-4">
              <div className="flex flex-wrap items-center gap-2.5">
                <div className="w-48">
                  <Select
                    aria-label="Filter document category"
                    value={docCategoryFilter}
                    onChange={(e) => setDocCategoryFilter(e.target.value)}
                    options={[
                      { value: "", label: "All categories" },
                      ...DOCUMENT_CATEGORIES,
                    ]}
                  />
                </div>
                <div className="w-44">
                  <Select
                    aria-label="Filter document status"
                    value={docStatusFilter}
                    onChange={(e) => setDocStatusFilter(e.target.value)}
                    options={[
                      { value: "", label: "All statuses" },
                      { value: "ACTIVE", label: "Active" },
                      { value: "EXPIRING_SOON", label: "Expiring soon" },
                      { value: "EXPIRED", label: "Expired" },
                    ]}
                  />
                </div>
                <div className="w-48">
                  <Select
                    aria-label="Sort documents"
                    value={docSort}
                    onChange={(e) => setDocSort(e.target.value)}
                    options={[
                      { value: "expirationDate", label: "Sort: Expiration date" },
                      { value: "documentName", label: "Sort: Name" },
                      { value: "documentCategory", label: "Sort: Category" },
                    ]}
                  />
                </div>
              </div>

              {documents.length === 0 ? (
                <Card>
                  <EmptyState
                    icon={<FileBadge size={18} />}
                    title="No expiring documents tracked"
                    description="Track passports, driving licences, vehicle registrations, and certificates with local reminders."
                    action={
                      <Button
                        variant="primary"
                        size="sm"
                        leadingIcon={<Plus size={14} />}
                        onClick={() => {
                          setEditingDoc(null);
                          setDocModalOpen(true);
                        }}
                      >
                        Add Document
                      </Button>
                    }
                  />
                </Card>
              ) : (
                <Table
                  rows={documents}
                  rowKey={(d) => d.id}
                  columns={[
                    {
                      key: "name",
                      header: "Document",
                      render: (d) => (
                        <div>
                          <p className="font-medium">{d.documentName}</p>
                          <p className="text-xs text-[var(--text-muted)]">
                            {d.documentCategory.replace(/_/g, " ")}
                            {d.issuingAuthority ? ` · ${d.issuingAuthority}` : ""}
                          </p>
                        </div>
                      ),
                    },
                    {
                      key: "number",
                      header: "Document No.",
                      render: (d) =>
                        d.documentNumber ? (
                          <div className="inline-flex items-center gap-1.5 font-mono text-xs">
                            <span>
                              {revealedIds[d.id] ? d.documentNumber : d.maskedDocumentNumber}
                            </span>
                            <IconButton
                              label={
                                revealedIds[d.id] ? "Hide document number" : "Show document number"
                              }
                              size="xs"
                              onClick={() => toggleReveal(d.id)}
                            >
                              {revealedIds[d.id] ? <EyeOff size={12} /> : <Eye size={12} />}
                            </IconButton>
                          </div>
                        ) : (
                          <span className="text-xs text-[var(--text-muted)]">—</span>
                        ),
                    },
                    {
                      key: "expiration",
                      header: "Expires",
                      render: (d) => (
                        <div>
                          <p className="tabular-nums">{d.expirationDate}</p>
                          <p className="text-xs text-[var(--text-muted)]">
                            {formatRelativeDays(d.daysUntilExpiration)}
                          </p>
                        </div>
                      ),
                    },
                    {
                      key: "status",
                      header: "Status",
                      render: (d) => (
                        <Badge tone={expiryStatusTone(d.effectiveStatus)}>
                          {d.effectiveStatus}
                        </Badge>
                      ),
                    },
                    {
                      key: "actions",
                      header: "Actions",
                      align: "right",
                      render: (d) => (
                        <div className="inline-flex items-center gap-1">
                          <IconButton
                            label="Edit document"
                            onClick={() => {
                              setEditingDoc(d);
                              setDocModalOpen(true);
                            }}
                          >
                            <Pencil size={14} />
                          </IconButton>
                          <IconButton
                            label="Delete document"
                            onClick={() =>
                              setConfirmDelete({
                                kind: "document",
                                id: d.id,
                                label: d.documentName,
                              })
                            }
                          >
                            <Trash2 size={14} />
                          </IconButton>
                        </div>
                      ),
                    },
                  ]}
                />
              )}
            </div>
          )}
        </>
      )}

      {/* ==================== DIALOGS ==================== */}
      <BillFormModal
        open={billModalOpen}
        initial={editingBill}
        defaultCurrency={defaultCurrency}
        currencyChoices={currencyChoices}
        onClose={() => setBillModalOpen(false)}
        onSaved={() => {
          setBillModalOpen(false);
          void loadAll();
        }}
      />

      <RecordPaymentModal
        bill={paymentBill}
        onClose={() => setPaymentBill(null)}
        onRecorded={() => {
          setPaymentBill(null);
          void loadAll();
        }}
      />

      <Modal
        open={Boolean(historyBill)}
        title={`Payment History — ${historyBill?.title ?? ""}`}
        subtitle="Recorded manual payments (tracking only)"
        onClose={() => setHistoryBill(null)}
      >
        {historyLoading ? (
          <LoadingState label="Loading payment history..." />
        ) : billPayments.length === 0 ? (
          <EmptyState
            icon={<History size={18} />}
            title="No payments recorded yet"
            description="Use Record Payment to log a payment date, amount, and optional reference ID."
          />
        ) : (
          <div className="divide-y divide-[var(--border-subtle)]">
            {billPayments.map((p) => (
              <div key={p.id} className="py-2.5 flex items-center justify-between gap-3 text-xs">
                <div>
                  <p className="font-medium text-[var(--text-primary)]">{p.paymentDate}</p>
                  <p className="text-[var(--text-muted)]">
                    {[p.paymentMethod, p.referenceId ? `Ref: ${p.referenceId}` : "", p.notes]
                      .filter(Boolean)
                      .join(" · ") || "Manual payment record"}
                  </p>
                </div>
                <span className="font-mono font-semibold text-[var(--text-primary)] tabular-nums">
                  {formatMinorAmount(p.amountPaidMinor, p.currency)}
                </span>
              </div>
            ))}
          </div>
        )}
      </Modal>

      <SubscriptionFormModal
        open={subModalOpen}
        initial={editingSub}
        defaultCurrency={defaultCurrency}
        currencyChoices={currencyChoices}
        onClose={() => setSubModalOpen(false)}
        onSaved={() => {
          setSubModalOpen(false);
          void loadAll();
        }}
      />

      <InsuranceFormModal
        open={insModalOpen}
        initial={editingIns}
        defaultCurrency={defaultCurrency}
        currencyChoices={currencyChoices}
        onClose={() => setInsModalOpen(false)}
        onSaved={() => {
          setInsModalOpen(false);
          void loadAll();
        }}
      />

      <WarrantyFormModal
        open={warModalOpen}
        initial={editingWar}
        defaultCurrency={defaultCurrency}
        currencyChoices={currencyChoices}
        onClose={() => setWarModalOpen(false)}
        onSaved={() => {
          setWarModalOpen(false);
          void loadAll();
        }}
      />

      <DocumentFormModal
        open={docModalOpen}
        initial={editingDoc}
        onClose={() => setDocModalOpen(false)}
        onSaved={() => {
          setDocModalOpen(false);
          void loadAll();
        }}
      />

      <Modal
        open={Boolean(confirmDelete)}
        title="Confirm Removal"
        subtitle="This archives the administrative record and cancels any linked future reminders."
        onClose={() => setConfirmDelete(null)}
      >
        <div className="flex items-start gap-2.5 p-3 rounded-[var(--radius-md)] bg-[var(--status-warning-soft)] text-xs text-[var(--text-primary)]">
          <AlertTriangle size={15} className="shrink-0 mt-0.5 text-[var(--status-warning)]" />
          <span>
            Remove <strong>{confirmDelete?.label}</strong> from Personal Admin?
          </span>
        </div>
        <div className="flex justify-end gap-2">
          <Button variant="ghost" size="sm" onClick={() => setConfirmDelete(null)}>
            Cancel
          </Button>
          <Button variant="danger" size="sm" onClick={() => void handleConfirmDelete()}>
            Remove
          </Button>
        </div>
      </Modal>
    </div>
  );
}

/* ==================== FORM MODALS ==================== */

function BillFormModal({
  open,
  initial,
  defaultCurrency,
  currencyChoices,
  onClose,
  onSaved,
}: {
  open: boolean;
  initial: AdminBillItem | null;
  defaultCurrency: string;
  currencyChoices: { value: string; label: string }[];
  onClose: () => void;
  onSaved: () => void;
}) {
  const { apiClient } = useBackendRuntime();
  const { notify } = useToast();

  const [title, setTitle] = useState("");
  const [provider, setProvider] = useState("");
  const [category, setCategory] = useState("UTILITIES");
  const [currency, setCurrency] = useState(defaultCurrency);
  const [amountInput, setAmountInput] = useState("");
  const [frequency, setFrequency] = useState<BillingFrequency>("MONTHLY");
  const [customDays, setCustomDays] = useState("30");
  const [billingDate, setBillingDate] = useState("");
  const [dueDate, setDueDate] = useState("");
  const [paymentMethod, setPaymentMethod] = useState("");
  const [documentReference, setDocumentReference] = useState("");
  const [notes, setNotes] = useState("");
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    if (initial) {
      setTitle(initial.title);
      setProvider(initial.provider);
      setCategory(initial.category);
      setCurrency(initial.currency);
      setAmountInput(minorToMajorInput(initial.amountMinor, initial.currency));
      setFrequency(initial.billingFrequency);
      setCustomDays(initial.customIntervalDays ? String(initial.customIntervalDays) : "30");
      setBillingDate(initial.billingDate ?? "");
      setDueDate(initial.dueDate);
      setPaymentMethod(initial.paymentMethod);
      setDocumentReference(initial.documentReference);
      setNotes(initial.notes);
    } else {
      const todayIso = new Date().toISOString().slice(0, 10);
      setTitle("");
      setProvider("");
      setCategory("UTILITIES");
      setCurrency(defaultCurrency);
      setAmountInput("");
      setFrequency("MONTHLY");
      setCustomDays("30");
      setBillingDate("");
      setDueDate(todayIso);
      setPaymentMethod("");
      setDocumentReference("");
      setNotes("");
    }
  }, [open, initial, defaultCurrency]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const minor = parseMajorToMinor(amountInput, currency);
    if (minor === null) {
      notify({ title: "Enter a valid non-negative amount", tone: "error" });
      return;
    }
    if (!apiClient) return;
    setSaving(true);
    try {
      const payload = {
        title: title.trim(),
        provider: provider.trim(),
        category,
        amountMinor: minor,
        currency,
        billingFrequency: frequency,
        customIntervalDays: frequency === "CUSTOM" ? Number.parseInt(customDays, 10) : null,
        billingDate: billingDate || null,
        dueDate,
        paymentMethod: paymentMethod.trim(),
        documentReference: documentReference.trim(),
        notes: notes.trim(),
      };
      if (initial) {
        await apiClient.updateAdminBill?.(initial.id, {
          ...payload,
          clearBillingDate: !billingDate,
        });
        notify({ title: "Bill updated", tone: "success" });
      } else {
        await apiClient.createAdminBill?.(payload);
        notify({ title: "Bill created", tone: "success" });
      }
      onSaved();
    } catch (err) {
      notify({
        title: "Could not save bill",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal open={open} title={initial ? "Edit Bill" : "Add Bill"} onClose={onClose}>
      <form onSubmit={(e) => void handleSubmit(e)} className="space-y-3">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Title" required>
            <input
              required
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="e.g., Electricity Bill"
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Provider">
            <input
              value={provider}
              onChange={(e) => setProvider(e.target.value)}
              placeholder="e.g., BESCOM"
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <FieldLabel label="Category">
            <Select
              value={category}
              onChange={(e) => setCategory(e.target.value)}
              options={BILL_CATEGORIES.map((c) => ({ value: c, label: c.replace(/_/g, " ") }))}
            />
          </FieldLabel>
          <FieldLabel label="Currency" required>
            <Select
              value={currency}
              onChange={(e) => setCurrency(e.target.value)}
              options={currencyChoices}
            />
          </FieldLabel>
          <FieldLabel label="Amount" required>
            <input
              required
              inputMode="decimal"
              value={amountInput}
              onChange={(e) => setAmountInput(e.target.value)}
              placeholder="0.00"
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <FieldLabel label="Frequency">
            <Select
              value={frequency}
              onChange={(e) => setFrequency(e.target.value as BillingFrequency)}
              options={FREQUENCY_OPTIONS}
            />
          </FieldLabel>
          <FieldLabel label="Billing Date">
            <input
              type="date"
              value={billingDate}
              onChange={(e) => setBillingDate(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Due Date" required>
            <input
              required
              type="date"
              value={dueDate}
              onChange={(e) => setDueDate(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        {frequency === "CUSTOM" && (
          <FieldLabel label="Custom Interval (days)" required>
            <input
              required
              type="number"
              min={1}
              max={3650}
              value={customDays}
              onChange={(e) => setCustomDays(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        )}
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Payment Method (descriptive only)">
            <input
              value={paymentMethod}
              onChange={(e) => setPaymentMethod(e.target.value)}
              placeholder="e.g., Auto-debit, Bank transfer"
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Local Document Reference">
            <input
              value={documentReference}
              onChange={(e) => setDocumentReference(e.target.value)}
              placeholder="Optional local filename or note"
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <FieldLabel label="Notes">
          <textarea
            rows={2}
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            className={TEXTAREA_CLASS}
          />
        </FieldLabel>
        <div className="flex justify-end gap-2 pt-2">
          <Button variant="ghost" size="sm" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" variant="primary" size="sm" disabled={saving}>
            {saving ? "Saving..." : initial ? "Save Changes" : "Create Bill"}
          </Button>
        </div>
      </form>
    </Modal>
  );
}

function RecordPaymentModal({
  bill,
  onClose,
  onRecorded,
}: {
  bill: AdminBillItem | null;
  onClose: () => void;
  onRecorded: () => void;
}) {
  const { apiClient } = useBackendRuntime();
  const { notify } = useToast();

  const [paymentDate, setPaymentDate] = useState("");
  const [amountInput, setAmountInput] = useState("");
  const [referenceId, setReferenceId] = useState("");
  const [paymentMethod, setPaymentMethod] = useState("");
  const [notes, setNotes] = useState("");
  const [advanceToNextCycle, setAdvanceToNextCycle] = useState(true);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!bill) return;
    setPaymentDate(new Date().toISOString().slice(0, 10));
    setAmountInput(minorToMajorInput(bill.amountMinor, bill.currency));
    setReferenceId("");
    setPaymentMethod(bill.paymentMethod);
    setNotes("");
    setAdvanceToNextCycle(true);
  }, [bill]);

  if (!bill) return null;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const minor = parseMajorToMinor(amountInput, bill.currency);
    if (minor === null) {
      notify({ title: "Enter a valid non-negative payment amount", tone: "error" });
      return;
    }
    setSaving(true);
    try {
      await apiClient?.recordAdminBillPayment?.(bill.id, {
        paymentDate,
        amountPaidMinor: minor,
        currency: bill.currency,
        referenceId: referenceId.trim(),
        paymentMethod: paymentMethod.trim(),
        notes: notes.trim(),
        advanceToNextCycle,
      });
      notify({
        title: "Payment recorded",
        description: advanceToNextCycle
          ? "Next billing cycle due date updated."
          : "Bill marked as paid.",
        tone: "success",
      });
      onRecorded();
    } catch (err) {
      notify({
        title: "Could not record payment",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={Boolean(bill)}
      title={`Record Payment — ${bill.title}`}
      subtitle="Tracking only: recording a payment logs local history and does not initiate any financial transaction."
      onClose={onClose}
    >
      <form onSubmit={(e) => void handleSubmit(e)} className="space-y-3">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Payment Date" required>
            <input
              required
              type="date"
              value={paymentDate}
              onChange={(e) => setPaymentDate(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label={`Amount Paid (${bill.currency})`} required>
            <input
              required
              inputMode="decimal"
              value={amountInput}
              onChange={(e) => setAmountInput(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Reference / Receipt ID">
            <input
              value={referenceId}
              onChange={(e) => setReferenceId(e.target.value)}
              placeholder="Optional local reference"
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Payment Method (descriptive)">
            <input
              value={paymentMethod}
              onChange={(e) => setPaymentMethod(e.target.value)}
              placeholder="e.g., Bank transfer"
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <FieldLabel label="Notes">
          <textarea
            rows={2}
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            className={TEXTAREA_CLASS}
          />
        </FieldLabel>
        <Checkbox
          checked={advanceToNextCycle}
          onChange={setAdvanceToNextCycle}
          label="Advance due date to next recurring cycle"
        />
        <div className="flex justify-end gap-2 pt-2">
          <Button variant="ghost" size="sm" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" variant="primary" size="sm" disabled={saving}>
            {saving ? "Recording..." : "Save Payment Record"}
          </Button>
        </div>
      </form>
    </Modal>
  );
}

function SubscriptionFormModal({
  open,
  initial,
  defaultCurrency,
  currencyChoices,
  onClose,
  onSaved,
}: {
  open: boolean;
  initial: AdminSubscriptionItem | null;
  defaultCurrency: string;
  currencyChoices: { value: string; label: string }[];
  onClose: () => void;
  onSaved: () => void;
}) {
  const { apiClient } = useBackendRuntime();
  const { notify } = useToast();

  const [name, setName] = useState("");
  const [provider, setProvider] = useState("");
  const [category, setCategory] = useState("SOFTWARE");
  const [currency, setCurrency] = useState(defaultCurrency);
  const [costInput, setCostInput] = useState("");
  const [frequency, setFrequency] = useState<BillingFrequency>("MONTHLY");
  const [customDays, setCustomDays] = useState("30");
  const [startDate, setStartDate] = useState("");
  const [nextRenewalDate, setNextRenewalDate] = useState("");
  const [autoRenew, setAutoRenew] = useState(true);
  const [websiteUrl, setWebsiteUrl] = useState("");
  const [notes, setNotes] = useState("");
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    if (initial) {
      setName(initial.name);
      setProvider(initial.provider);
      setCategory(initial.category);
      setCurrency(initial.currency);
      setCostInput(minorToMajorInput(initial.costMinor, initial.currency));
      setFrequency(initial.billingFrequency);
      setCustomDays(initial.customIntervalDays ? String(initial.customIntervalDays) : "30");
      setStartDate(initial.startDate);
      setNextRenewalDate(initial.nextRenewalDate ?? "");
      setAutoRenew(initial.autoRenew);
      setWebsiteUrl(initial.websiteUrl);
      setNotes(initial.notes);
    } else {
      const todayIso = new Date().toISOString().slice(0, 10);
      setName("");
      setProvider("");
      setCategory("SOFTWARE");
      setCurrency(defaultCurrency);
      setCostInput("");
      setFrequency("MONTHLY");
      setCustomDays("30");
      setStartDate(todayIso);
      setNextRenewalDate("");
      setAutoRenew(true);
      setWebsiteUrl("");
      setNotes("");
    }
  }, [open, initial, defaultCurrency]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const minor = parseMajorToMinor(costInput, currency);
    if (minor === null) {
      notify({ title: "Enter a valid non-negative cost", tone: "error" });
      return;
    }
    setSaving(true);
    try {
      const payload = {
        name: name.trim(),
        provider: provider.trim(),
        category,
        costMinor: minor,
        currency,
        billingFrequency: frequency,
        customIntervalDays: frequency === "CUSTOM" ? Number.parseInt(customDays, 10) : null,
        startDate,
        nextRenewalDate: nextRenewalDate || null,
        autoRenew,
        websiteUrl: websiteUrl.trim(),
        notes: notes.trim(),
      };
      if (initial) {
        await apiClient?.updateAdminSubscription?.(initial.id, payload);
        notify({ title: "Subscription updated", tone: "success" });
      } else {
        await apiClient?.createAdminSubscription?.(payload);
        notify({ title: "Subscription created", tone: "success" });
      }
      onSaved();
    } catch (err) {
      notify({
        title: "Could not save subscription",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal open={open} title={initial ? "Edit Subscription" : "Add Subscription"} onClose={onClose}>
      <form onSubmit={(e) => void handleSubmit(e)} className="space-y-3">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Subscription Name" required>
            <input
              required
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g., JetBrains All Products"
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Provider">
            <input
              value={provider}
              onChange={(e) => setProvider(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <FieldLabel label="Category">
            <Select
              value={category}
              onChange={(e) => setCategory(e.target.value)}
              options={SUBSCRIPTION_CATEGORIES.map((c) => ({ value: c, label: c }))}
            />
          </FieldLabel>
          <FieldLabel label="Currency" required>
            <Select
              value={currency}
              onChange={(e) => setCurrency(e.target.value)}
              options={currencyChoices}
            />
          </FieldLabel>
          <FieldLabel label="Cost" required>
            <input
              required
              inputMode="decimal"
              value={costInput}
              onChange={(e) => setCostInput(e.target.value)}
              placeholder="0.00"
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <FieldLabel label="Frequency">
            <Select
              value={frequency}
              onChange={(e) => setFrequency(e.target.value as BillingFrequency)}
              options={FREQUENCY_OPTIONS}
            />
          </FieldLabel>
          <FieldLabel label="Start Date" required>
            <input
              required
              type="date"
              value={startDate}
              onChange={(e) => setStartDate(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Next Renewal">
            <input
              type="date"
              value={nextRenewalDate}
              onChange={(e) => setNextRenewalDate(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        {frequency === "CUSTOM" && (
          <FieldLabel label="Custom Interval (days)" required>
            <input
              required
              type="number"
              min={1}
              max={3650}
              value={customDays}
              onChange={(e) => setCustomDays(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        )}
        <FieldLabel label="Website URL (optional)">
          <input
            type="url"
            value={websiteUrl}
            onChange={(e) => setWebsiteUrl(e.target.value)}
            placeholder="https://example.com"
            className={INPUT_CLASS}
          />
        </FieldLabel>
        <Checkbox checked={autoRenew} onChange={setAutoRenew} label="Auto-renew enabled" />
        <FieldLabel label="Notes">
          <textarea
            rows={2}
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            className={TEXTAREA_CLASS}
          />
        </FieldLabel>
        <div className="flex justify-end gap-2 pt-2">
          <Button variant="ghost" size="sm" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" variant="primary" size="sm" disabled={saving}>
            {saving ? "Saving..." : initial ? "Save Changes" : "Create Subscription"}
          </Button>
        </div>
      </form>
    </Modal>
  );
}

function InsuranceFormModal({
  open,
  initial,
  defaultCurrency,
  currencyChoices,
  onClose,
  onSaved,
}: {
  open: boolean;
  initial: AdminInsurancePolicyItem | null;
  defaultCurrency: string;
  currencyChoices: { value: string; label: string }[];
  onClose: () => void;
  onSaved: () => void;
}) {
  const { apiClient } = useBackendRuntime();
  const { notify } = useToast();

  const [policyName, setPolicyName] = useState("");
  const [provider, setProvider] = useState("");
  const [policyNumber, setPolicyNumber] = useState("");
  const [coverageType, setCoverageType] = useState<InsuranceCoverageType>("HEALTH");
  const [currency, setCurrency] = useState(defaultCurrency);
  const [premiumInput, setPremiumInput] = useState("");
  const [startDate, setStartDate] = useState("");
  const [expirationDate, setExpirationDate] = useState("");
  const [renewalFrequency, setRenewalFrequency] = useState<BillingFrequency>("YEARLY");
  const [documentReference, setDocumentReference] = useState("");
  const [notes, setNotes] = useState("");
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    if (initial) {
      setPolicyName(initial.policyName);
      setProvider(initial.provider);
      setPolicyNumber(initial.policyNumber);
      setCoverageType(initial.coverageType);
      setCurrency(initial.currency);
      setPremiumInput(minorToMajorInput(initial.premiumMinor, initial.currency));
      setStartDate(initial.startDate);
      setExpirationDate(initial.expirationDate);
      setRenewalFrequency(initial.renewalFrequency);
      setDocumentReference(initial.documentReference);
      setNotes(initial.notes);
    } else {
      const todayIso = new Date().toISOString().slice(0, 10);
      setPolicyName("");
      setProvider("");
      setPolicyNumber("");
      setCoverageType("HEALTH");
      setCurrency(defaultCurrency);
      setPremiumInput("");
      setStartDate(todayIso);
      setExpirationDate(todayIso);
      setRenewalFrequency("YEARLY");
      setDocumentReference("");
      setNotes("");
    }
  }, [open, initial, defaultCurrency]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const minor = parseMajorToMinor(premiumInput, currency);
    if (minor === null) {
      notify({ title: "Enter a valid non-negative premium", tone: "error" });
      return;
    }
    setSaving(true);
    try {
      const payload = {
        policyName: policyName.trim(),
        provider: provider.trim(),
        policyNumber: policyNumber.trim(),
        coverageType,
        premiumMinor: minor,
        currency,
        startDate,
        expirationDate,
        renewalFrequency,
        documentReference: documentReference.trim(),
        notes: notes.trim(),
      };
      if (initial) {
        await apiClient?.updateAdminInsurance?.(initial.id, payload);
        notify({ title: "Insurance policy updated", tone: "success" });
      } else {
        await apiClient?.createAdminInsurance?.(payload);
        notify({ title: "Insurance policy created", tone: "success" });
      }
      onSaved();
    } catch (err) {
      notify({
        title: "Could not save policy",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      title={initial ? "Edit Insurance Policy" : "Add Insurance Policy"}
      subtitle="Policy numbers stay local and are never written to logs or dashboard summaries."
      onClose={onClose}
    >
      <form onSubmit={(e) => void handleSubmit(e)} className="space-y-3">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Policy Name" required>
            <input
              required
              value={policyName}
              onChange={(e) => setPolicyName(e.target.value)}
              placeholder="e.g., Family Health Cover"
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Provider">
            <input
              value={provider}
              onChange={(e) => setProvider(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Coverage Type">
            <Select
              value={coverageType}
              onChange={(e) => setCoverageType(e.target.value as InsuranceCoverageType)}
              options={COVERAGE_TYPES}
            />
          </FieldLabel>
          <FieldLabel label="Policy Number (optional, kept local)">
            <input
              value={policyNumber}
              onChange={(e) => setPolicyNumber(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <FieldLabel label="Currency" required>
            <Select
              value={currency}
              onChange={(e) => setCurrency(e.target.value)}
              options={currencyChoices}
            />
          </FieldLabel>
          <FieldLabel label="Premium" required>
            <input
              required
              inputMode="decimal"
              value={premiumInput}
              onChange={(e) => setPremiumInput(e.target.value)}
              placeholder="0.00"
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Renewal Frequency">
            <Select
              value={renewalFrequency}
              onChange={(e) => setRenewalFrequency(e.target.value as BillingFrequency)}
              options={FREQUENCY_OPTIONS.filter((f) => f.value !== "CUSTOM")}
            />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Start Date" required>
            <input
              required
              type="date"
              value={startDate}
              onChange={(e) => setStartDate(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Expiration Date" required>
            <input
              required
              type="date"
              value={expirationDate}
              onChange={(e) => setExpirationDate(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <FieldLabel label="Local Document Reference">
          <input
            value={documentReference}
            onChange={(e) => setDocumentReference(e.target.value)}
            className={INPUT_CLASS}
          />
        </FieldLabel>
        <FieldLabel label="Notes">
          <textarea
            rows={2}
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            className={TEXTAREA_CLASS}
          />
        </FieldLabel>
        <div className="flex justify-end gap-2 pt-2">
          <Button variant="ghost" size="sm" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" variant="primary" size="sm" disabled={saving}>
            {saving ? "Saving..." : initial ? "Save Changes" : "Create Policy"}
          </Button>
        </div>
      </form>
    </Modal>
  );
}

function WarrantyFormModal({
  open,
  initial,
  defaultCurrency,
  currencyChoices,
  onClose,
  onSaved,
}: {
  open: boolean;
  initial: AdminWarrantyItem | null;
  defaultCurrency: string;
  currencyChoices: { value: string; label: string }[];
  onClose: () => void;
  onSaved: () => void;
}) {
  const { apiClient } = useBackendRuntime();
  const { notify } = useToast();

  const [productName, setProductName] = useState("");
  const [brand, setBrand] = useState("");
  const [model, setModel] = useState("");
  const [serialNumber, setSerialNumber] = useState("");
  const [purchaseDate, setPurchaseDate] = useState("");
  const [currency, setCurrency] = useState(defaultCurrency);
  const [priceInput, setPriceInput] = useState("");
  const [warrantyStartDate, setWarrantyStartDate] = useState("");
  const [warrantyExpirationDate, setWarrantyExpirationDate] = useState("");
  const [seller, setSeller] = useState("");
  const [receiptReference, setReceiptReference] = useState("");
  const [notes, setNotes] = useState("");
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    if (initial) {
      setProductName(initial.productName);
      setBrand(initial.brand);
      setModel(initial.model);
      setSerialNumber(initial.serialNumber);
      setPurchaseDate(initial.purchaseDate);
      setCurrency(initial.currency ?? defaultCurrency);
      setPriceInput(
        initial.purchasePriceMinor !== null && initial.currency
          ? minorToMajorInput(initial.purchasePriceMinor, initial.currency)
          : ""
      );
      setWarrantyStartDate(initial.warrantyStartDate);
      setWarrantyExpirationDate(initial.warrantyExpirationDate);
      setSeller(initial.seller);
      setReceiptReference(initial.receiptReference);
      setNotes(initial.notes);
    } else {
      const todayIso = new Date().toISOString().slice(0, 10);
      setProductName("");
      setBrand("");
      setModel("");
      setSerialNumber("");
      setPurchaseDate(todayIso);
      setCurrency(defaultCurrency);
      setPriceInput("");
      setWarrantyStartDate(todayIso);
      setWarrantyExpirationDate(todayIso);
      setSeller("");
      setReceiptReference("");
      setNotes("");
    }
  }, [open, initial, defaultCurrency]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    let priceMinor: number | null = null;
    if (priceInput.trim()) {
      priceMinor = parseMajorToMinor(priceInput, currency);
      if (priceMinor === null) {
        notify({ title: "Enter a valid non-negative purchase price", tone: "error" });
        return;
      }
    }
    setSaving(true);
    try {
      const payload = {
        productName: productName.trim(),
        brand: brand.trim(),
        model: model.trim(),
        serialNumber: serialNumber.trim(),
        purchaseDate,
        purchasePriceMinor: priceMinor,
        currency: priceMinor !== null ? currency : null,
        warrantyStartDate,
        warrantyExpirationDate,
        seller: seller.trim(),
        receiptReference: receiptReference.trim(),
        notes: notes.trim(),
      };
      if (initial) {
        await apiClient?.updateAdminWarranty?.(initial.id, {
          ...payload,
          clearPurchasePrice: priceMinor === null,
        });
        notify({ title: "Warranty updated", tone: "success" });
      } else {
        await apiClient?.createAdminWarranty?.(payload);
        notify({ title: "Warranty created", tone: "success" });
      }
      onSaved();
    } catch (err) {
      notify({
        title: "Could not save warranty",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal open={open} title={initial ? "Edit Warranty" : "Add Warranty"} onClose={onClose}>
      <form onSubmit={(e) => void handleSubmit(e)} className="space-y-3">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Product Name" required>
            <input
              required
              value={productName}
              onChange={(e) => setProductName(e.target.value)}
              placeholder="e.g., MacBook Pro 14"
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Brand">
            <input value={brand} onChange={(e) => setBrand(e.target.value)} className={INPUT_CLASS} />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Model">
            <input value={model} onChange={(e) => setModel(e.target.value)} className={INPUT_CLASS} />
          </FieldLabel>
          <FieldLabel label="Serial Number (optional)">
            <input
              value={serialNumber}
              onChange={(e) => setSerialNumber(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <FieldLabel label="Purchase Date" required>
            <input
              required
              type="date"
              value={purchaseDate}
              onChange={(e) => setPurchaseDate(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Currency">
            <Select
              value={currency}
              onChange={(e) => setCurrency(e.target.value)}
              options={currencyChoices}
            />
          </FieldLabel>
          <FieldLabel label="Purchase Price">
            <input
              inputMode="decimal"
              value={priceInput}
              onChange={(e) => setPriceInput(e.target.value)}
              placeholder="Optional"
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Warranty Start" required>
            <input
              required
              type="date"
              value={warrantyStartDate}
              onChange={(e) => setWarrantyStartDate(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Warranty Expiration" required>
            <input
              required
              type="date"
              value={warrantyExpirationDate}
              onChange={(e) => setWarrantyExpirationDate(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Seller">
            <input value={seller} onChange={(e) => setSeller(e.target.value)} className={INPUT_CLASS} />
          </FieldLabel>
          <FieldLabel label="Receipt Reference">
            <input
              value={receiptReference}
              onChange={(e) => setReceiptReference(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <FieldLabel label="Notes">
          <textarea
            rows={2}
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            className={TEXTAREA_CLASS}
          />
        </FieldLabel>
        <div className="flex justify-end gap-2 pt-2">
          <Button variant="ghost" size="sm" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" variant="primary" size="sm" disabled={saving}>
            {saving ? "Saving..." : initial ? "Save Changes" : "Create Warranty"}
          </Button>
        </div>
      </form>
    </Modal>
  );
}

function DocumentFormModal({
  open,
  initial,
  onClose,
  onSaved,
}: {
  open: boolean;
  initial: AdminExpiringDocumentItem | null;
  onClose: () => void;
  onSaved: () => void;
}) {
  const { apiClient } = useBackendRuntime();
  const { notify } = useToast();

  const [documentName, setDocumentName] = useState("");
  const [documentCategory, setDocumentCategory] = useState<ExpiringDocumentCategory>("PASSPORT");
  const [issuingAuthority, setIssuingAuthority] = useState("");
  const [documentNumber, setDocumentNumber] = useState("");
  const [issueDate, setIssueDate] = useState("");
  const [expirationDate, setExpirationDate] = useState("");
  const [documentReference, setDocumentReference] = useState("");
  const [notes, setNotes] = useState("");
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    if (initial) {
      setDocumentName(initial.documentName);
      setDocumentCategory(initial.documentCategory);
      setIssuingAuthority(initial.issuingAuthority);
      setDocumentNumber(initial.documentNumber);
      setIssueDate(initial.issueDate ?? "");
      setExpirationDate(initial.expirationDate);
      setDocumentReference(initial.documentReference);
      setNotes(initial.notes);
    } else {
      const todayIso = new Date().toISOString().slice(0, 10);
      setDocumentName("");
      setDocumentCategory("PASSPORT");
      setIssuingAuthority("");
      setDocumentNumber("");
      setIssueDate("");
      setExpirationDate(todayIso);
      setDocumentReference("");
      setNotes("");
    }
  }, [open, initial]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    try {
      const payload = {
        documentName: documentName.trim(),
        documentCategory,
        issuingAuthority: issuingAuthority.trim(),
        documentNumber: documentNumber.trim(),
        issueDate: issueDate || null,
        expirationDate,
        documentReference: documentReference.trim(),
        notes: notes.trim(),
      };
      if (initial) {
        await apiClient?.updateAdminExpiringDocument?.(initial.id, {
          ...payload,
          clearIssueDate: !issueDate,
        });
        notify({ title: "Document updated", tone: "success" });
      } else {
        await apiClient?.createAdminExpiringDocument?.(payload);
        notify({ title: "Document added", tone: "success" });
      }
      onSaved();
    } catch (err) {
      notify({
        title: "Could not save document",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      title={initial ? "Edit Expiring Document" : "Add Expiring Document"}
      subtitle="Document numbers are optional, stay local, and are never exposed in logs or summaries."
      onClose={onClose}
    >
      <form onSubmit={(e) => void handleSubmit(e)} className="space-y-3">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Document Name" required>
            <input
              required
              value={documentName}
              onChange={(e) => setDocumentName(e.target.value)}
              placeholder="e.g., Passport"
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Category">
            <Select
              value={documentCategory}
              onChange={(e) => setDocumentCategory(e.target.value as ExpiringDocumentCategory)}
              options={DOCUMENT_CATEGORIES}
            />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Issuing Authority">
            <input
              value={issuingAuthority}
              onChange={(e) => setIssuingAuthority(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Document Number (optional, kept local)">
            <input
              value={documentNumber}
              onChange={(e) => setDocumentNumber(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FieldLabel label="Issue Date">
            <input
              type="date"
              value={issueDate}
              onChange={(e) => setIssueDate(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
          <FieldLabel label="Expiration Date" required>
            <input
              required
              type="date"
              value={expirationDate}
              onChange={(e) => setExpirationDate(e.target.value)}
              className={INPUT_CLASS}
            />
          </FieldLabel>
        </div>
        <FieldLabel label="Local Document Reference">
          <input
            value={documentReference}
            onChange={(e) => setDocumentReference(e.target.value)}
            className={INPUT_CLASS}
          />
        </FieldLabel>
        <FieldLabel label="Notes">
          <textarea
            rows={2}
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            className={TEXTAREA_CLASS}
          />
        </FieldLabel>
        <div className="flex justify-end gap-2 pt-2">
          <Button variant="ghost" size="sm" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" variant="primary" size="sm" disabled={saving}>
            {saving ? "Saving..." : initial ? "Save Changes" : "Add Document"}
          </Button>
        </div>
      </form>
    </Modal>
  );
}
