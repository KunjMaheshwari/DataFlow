import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import type {
  FinancialObligationItem,
  FinancialOverview,
  PaymentRecordItem,
  SubscriptionItem,
  SystemApiClient,
} from "@/lib/api/client";
import type { BackendConnectionInfo, BackendTransport } from "@/lib/tauri/backend";

afterEach(() => {
  cleanup();
  window.localStorage.clear();
});

function createPhase9MockApp() {
  const readyConn: BackendConnectionInfo = {
    status: "ready",
    baseUrl: "http://127.0.0.1:49400",
    token: "test-token",
    restartCount: 0,
    error: null,
  };
  const transport: BackendTransport = {
    isDesktopRuntime: () => true,
    getConnection: vi.fn().mockResolvedValue(readyConn),
    restart: vi.fn().mockResolvedValue(readyConn),
    subscribe: vi.fn().mockResolvedValue(() => {}),
  };

  let obligations: FinancialObligationItem[] = [];
  let subscriptions: SubscriptionItem[] = [];
  let payments: PaymentRecordItem[] = [];

  const buildOverview = (): FinancialOverview => ({
    asOfDate: "2026-09-01",
    activeObligationsCount: obligations.filter((o) => o.status !== "PAID").length,
    dueTodayCount: 0,
    dueThisWeekCount: obligations.length,
    overdueCount: 0,
    partiallyPaidCount: obligations.filter((o) => o.status === "PARTIALLY_PAID").length,
    paidThisMonthCount: payments.length,
    paymentCompletionRatePercent: 0,
    activeSubscriptionsCount: subscriptions.filter((s) => s.status === "ACTIVE").length,
    upcomingRenewalsCount: subscriptions.filter((s) => s.status === "ACTIVE").length,
    cancelledSubscriptionsCount: subscriptions.filter((s) => s.status === "CANCELLED").length,
    potentiallyForgottenSubscriptionsCount: 0,
    totalsByCurrency: obligations.length
      ? {
          USD: {
            currency: "USD",
            totalOutstanding: obligations.reduce((a, o) => a + o.remainingBalance, 0),
            dueToday: 0,
            dueThisWeek: obligations.reduce((a, o) => a + o.remainingBalance, 0),
            overdueAmount: 0,
            paidThisMonth: payments.reduce((a, p) => a + p.amountPaid, 0),
            estimatedMonthlySubscriptions: subscriptions
              .filter((s) => s.status === "ACTIVE")
              .reduce((a, s) => a + s.estimatedMonthlyAmount, 0),
            estimatedAnnualSubscriptions: subscriptions
              .filter((s) => s.status === "ACTIVE")
              .reduce((a, s) => a + s.estimatedAnnualAmount, 0),
          },
        }
      : {},
    categoryBreakdown: [],
    upcomingDeadlines: [],
  });

  const client: SystemApiClient = {
    getHealth: vi.fn().mockResolvedValue({
      status: "UP",
      version: "0.1.0",
      dbSchemaVersion: "6",
      uptimeMs: 100,
    }),
    getDiagnostics: vi.fn().mockResolvedValue({
      dataDir: "/tmp/dayflow",
      dbSizeBytes: 1024,
      vaultSizeBytes: 0,
      tesseractAvailable: false,
      tesseractVersion: null,
      ollamaEnabled: false,
      ollamaReachable: false,
    }),
    getFinancialOverview: vi.fn(async () => buildOverview()),
    listObligations: vi.fn(async () => obligations),
    listSubscriptions: vi.fn(async () => subscriptions),
    listPaymentHistory: vi.fn(async () => payments),
    createObligation: vi.fn(async (payload) => {
      const amt = Number(payload.amount);
      const ob: FinancialObligationItem = {
        id: `ob-${obligations.length + 1}`,
        recurrenceGroupId: "grp-1",
        name: String(payload.name),
        category: "UTILITIES",
        description: "",
        amount: amt,
        variableAmount: false,
        currency: String(payload.currency ?? "USD"),
        dueDate: String(payload.dueDate ?? "2026-09-15"),
        billingFrequency: "MONTHLY",
        status: "UNPAID",
        effectiveStatus: "UNPAID",
        totalPaid: 0,
        remainingBalance: amt,
        paymentMethod: "",
        provider: String(payload.provider ?? ""),
        notes: "",
        startDate: "2026-09-01",
        endDate: null,
        reminderDaysBefore: [7, 3, 1, 0],
        remindIfOverdue: true,
        archivedAt: null,
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
      };
      obligations = [...obligations, ob];
      return ob;
    }),
    recordPayment: vi.fn(async (obligationId, payload) => {
      const paidAmt = Number(payload.amountPaid);
      const p: PaymentRecordItem = {
        id: `pay-${payments.length + 1}`,
        obligationId,
        amountPaid: paidAmt,
        currency: "USD",
        paymentDate: String(payload.paymentDate ?? "2026-09-10"),
        paymentMethod: String(payload.paymentMethod ?? ""),
        transactionReference: "",
        notes: "",
        recordStatus: "RECORDED",
        correctsPaymentId: null,
        idempotencyKey: null,
        createdAt: new Date().toISOString(),
      };
      payments = [...payments, p];
      obligations = obligations.map((o) => {
        if (o.id !== obligationId) return o;
        const newPaid = o.totalPaid + paidAmt;
        const rem = Math.max(0, o.amount - newPaid);
        const st = rem === 0 ? "PAID" : "PARTIALLY_PAID";
        return { ...o, totalPaid: newPaid, remainingBalance: rem, status: st, effectiveStatus: st };
      });
      return {
        payment: p,
        updatedObligation: obligations.find((o) => o.id === obligationId)!,
        nextRecurrenceObligation: null,
      };
    }),
    createSubscription: vi.fn(async (payload) => {
      const amt = Number(payload.amount);
      const sub: SubscriptionItem = {
        id: `sub-${subscriptions.length + 1}`,
        name: String(payload.name),
        provider: String(payload.provider ?? ""),
        category: "SOFTWARE",
        amount: amt,
        currency: "USD",
        billingCycle: "MONTHLY",
        startDate: "2026-09-01",
        nextBillingDate: "2026-10-01",
        renewalDate: "2026-10-01",
        autoRenewal: true,
        paymentMethod: "",
        status: "ACTIVE",
        cancelledAt: null,
        archivedAt: null,
        notes: "",
        lastReviewedAt: null,
        potentiallyForgotten: false,
        estimatedMonthlyAmount: amt,
        estimatedAnnualAmount: amt * 12,
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
      };
      subscriptions = [...subscriptions, sub];
      return sub;
    }),
    cancelSubscription: vi.fn(async (id) => {
      subscriptions = subscriptions.map((s) =>
        s.id === id ? { ...s, status: "CANCELLED" as const, estimatedMonthlyAmount: 0, estimatedAnnualAmount: 0 } : s
      );
      return subscriptions.find((s) => s.id === id)!;
    }),
  };

  return { transport, client, clientFactory: () => client };
}

describe("Phase 9 Personal Admin & Financial Obligations UI", () => {
  it("creates an obligation, records a partial payment, adds and cancels a subscription", async () => {
    const { transport, client, clientFactory } = createPhase9MockApp();
    render(<App transport={transport} clientFactory={clientFactory} />);

    // Navigate to Personal Admin
    await waitFor(() => {
      expect(screen.getByRole("button", { name: /^Personal Admin$/i })).toBeTruthy();
    });
    fireEvent.click(screen.getByRole("button", { name: /^Personal Admin$/i }));

    await waitFor(() => {
      expect(screen.getByText("No financial obligations")).toBeTruthy();
    });

    // Add Obligation
    fireEvent.click(screen.getAllByRole("button", { name: "Add Obligation" })[0]);
    const obDialog = await screen.findByRole("dialog");
    fireEvent.change(within(obDialog).getByLabelText("Name"), { target: { value: "Electricity Bill" } });
    fireEvent.change(within(obDialog).getByLabelText("Amount"), { target: { value: "120.55" } });
    fireEvent.click(within(obDialog).getByRole("button", { name: "Save Obligation" }));

    await waitFor(() => {
      expect(client.createObligation).toHaveBeenCalledTimes(1);
      expect(screen.getByText("Electricity Bill")).toBeTruthy();
    });

    // Record partial payment
    fireEvent.click(screen.getByRole("button", { name: "Record Payment" }));
    const payDialog = await screen.findByRole("dialog");
    fireEvent.change(within(payDialog).getByLabelText(/Amount Paid/i), { target: { value: "50.25" } });
    fireEvent.click(within(payDialog).getByRole("button", { name: "Confirm Payment" }));

    await waitFor(() => {
      expect(client.recordPayment).toHaveBeenCalledTimes(1);
      expect(screen.getByText(/Bal: USD 70.30/i)).toBeTruthy();
    });

    // Add & cancel subscription
    fireEvent.click(screen.getByRole("button", { name: "Add Subscription" }));
    const subDialog = await screen.findByRole("dialog");
    fireEvent.change(within(subDialog).getByLabelText("Subscription Name"), {
      target: { value: "iCloud+ 2TB" },
    });
    fireEvent.change(within(subDialog).getByLabelText("Amount"), { target: { value: "9.99" } });
    fireEvent.click(within(subDialog).getByRole("button", { name: "Save Subscription" }));

    await waitFor(() => {
      expect(client.createSubscription).toHaveBeenCalledTimes(1);
    });

    fireEvent.click(screen.getByRole("button", { name: /Subscriptions \(1\)/i }));
    await waitFor(() => {
      expect(screen.getByText("iCloud+ 2TB")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    const confirmDialog = await screen.findByRole("dialog");
    fireEvent.click(within(confirmDialog).getByRole("button", { name: "Cancel Subscription" }));

    await waitFor(() => {
      expect(client.cancelSubscription).toHaveBeenCalledWith("sub-1");
    });
  });
});
