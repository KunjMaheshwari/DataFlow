import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import {
  DEFAULT_APPLICATION_SETTINGS,
  type AdminBillItem,
  type AdminExpiringDocumentItem,
  type AdminInsurancePolicyItem,
  type AdminSubscriptionItem,
  type AdminWarrantyItem,
  type DashboardOverview,
  type PersonalAdminOverview,
  type SystemApiClient,
} from "@/lib/api/client";
import type { BackendConnectionInfo, BackendTransport } from "@/lib/tauri/backend";

afterEach(() => {
  cleanup();
  window.localStorage.clear();
  delete document.documentElement.dataset.theme;
});

function createTransport(): BackendTransport {
  const readyConn: BackendConnectionInfo = {
    status: "ready",
    baseUrl: "http://127.0.0.1:49300",
    token: "test-token",
    restartCount: 0,
    error: null,
  };
  return {
    isDesktopRuntime: () => true,
    getConnection: vi.fn().mockResolvedValue(readyConn),
    restart: vi.fn().mockResolvedValue(readyConn),
    subscribe: vi.fn().mockResolvedValue(() => {}),
  };
}

function makeDashboardOverview(): DashboardOverview {
  return {
    greeting: "Good morning",
    profileDisplayName: "Kunj",
    timezone: "UTC",
    currentDate: "2026-12-06",
    weekday: "Sunday",
    dailySummary: {
      tasksDueToday: 0,
      tasksCompletedToday: 0,
      activePendingTasks: 0,
      overdueTasks: 0,
      upcomingCommitmentsCount: 1,
      overdueCommitmentsCount: 0,
      dueRemindersCount: 0,
    },
    focusItems: [],
    upcomingSchedule: [],
    inboxSnapshot: {
      awaitingReviewCount: 0,
      processingCount: 0,
      needsOcrCount: 0,
      failedCount: 0,
      recentItems: [],
    },
    upcomingCommitments: [],
    reminderSnapshot: {
      upcomingCount: 0,
      dueCount: 0,
      failedCount: 0,
      unreadNotificationCount: 0,
      items: [],
    },
    productivity: {
      period: "7d",
      fromDate: "2026-11-30",
      toDate: "2026-12-06",
      timezone: "UTC",
      completedToday: 0,
      completedInPeriod: 0,
      pendingTasks: 0,
      overdueTasks: 0,
      commitmentsDueSoon: 1,
      completionRatePercent: 0,
      dailyTrend: [],
    },
    personalAdminSnapshot: {
      totalActiveObligations: 4,
      billsDueSoon: 1,
      upcomingSubscriptionRenewals: 1,
      insuranceRenewals: 1,
      expiringWarranties: 0,
      expiringDocuments: 1,
      overdueObligations: 0,
      upcomingItems: [
        {
          id: "bill-1",
          obligationType: "BILL",
          title: "Electricity Bill",
          provider: "BESCOM",
          date: "2026-12-08",
          daysRemaining: 2,
          status: "DUE",
          amountMinor: 245000,
          currency: "INR",
          minorUnitScale: 2,
        },
      ],
    },
    degradedSections: [],
  };
}

function createMockClient(overrides: Partial<SystemApiClient> = {}): SystemApiClient {
  const bills: AdminBillItem[] = [
    {
      id: "bill-1",
      title: "Electricity Bill",
      provider: "BESCOM",
      category: "ELECTRICITY",
      amountMinor: 245000,
      currency: "INR",
      billingFrequency: "MONTHLY",
      customIntervalDays: null,
      billingDate: "2026-12-01",
      dueDate: "2026-12-08",
      status: "UPCOMING",
      effectiveStatus: "DUE",
      daysUntilDue: 2,
      paymentMethod: "Auto-debit",
      notes: "",
      attachmentId: null,
      documentReference: "",
      linkedCommitmentId: "comm-1",
      linkedReminderId: "rem-1",
      createdAt: "2026-12-01T00:00:00Z",
      updatedAt: "2026-12-01T00:00:00Z",
    },
  ];

  const subscriptions: AdminSubscriptionItem[] = [
    {
      id: "sub-1",
      name: "JetBrains All Products",
      provider: "JetBrains",
      category: "SOFTWARE",
      costMinor: 24900,
      currency: "USD",
      billingFrequency: "YEARLY",
      customIntervalDays: null,
      monthlyEquivalentMinor: 2075,
      annualEquivalentMinor: 24900,
      startDate: "2026-01-01",
      nextRenewalDate: "2026-12-10",
      cancellationDate: null,
      autoRenew: true,
      status: "ACTIVE",
      renewalApproaching: true,
      daysUntilRenewal: 4,
      websiteUrl: "https://jetbrains.com",
      notes: "",
      linkedCommitmentId: "comm-2",
      linkedReminderId: "rem-2",
      createdAt: "2026-01-01T00:00:00Z",
      updatedAt: "2026-01-01T00:00:00Z",
    },
  ];

  const insurance: AdminInsurancePolicyItem[] = [
    {
      id: "ins-1",
      policyName: "Family Health Cover",
      provider: "HDFC Ergo",
      policyNumber: "POL-11223344",
      maskedPolicyNumber: "****3344",
      coverageType: "HEALTH",
      premiumMinor: 1800000,
      currency: "INR",
      startDate: "2026-01-01",
      expirationDate: "2026-12-25",
      renewalFrequency: "YEARLY",
      customIntervalDays: null,
      status: "ACTIVE",
      effectiveStatus: "EXPIRING_SOON",
      daysUntilExpiration: 19,
      notes: "",
      attachmentId: null,
      documentReference: "",
      linkedCommitmentId: "comm-3",
      linkedReminderId: "rem-3",
      createdAt: "2026-01-01T00:00:00Z",
      updatedAt: "2026-01-01T00:00:00Z",
    },
  ];

  const warranties: AdminWarrantyItem[] = [
    {
      id: "war-1",
      productName: "MacBook Pro 14",
      brand: "Apple",
      model: "M4 Pro",
      serialNumber: "SN-9988",
      purchaseDate: "2026-01-10",
      purchasePriceMinor: 199900,
      currency: "USD",
      warrantyStartDate: "2026-01-10",
      warrantyExpirationDate: "2027-01-10",
      warrantyDurationDays: 365,
      effectiveStatus: "ACTIVE",
      daysUntilExpiration: 35,
      seller: "Apple Store",
      attachmentId: null,
      receiptReference: "receipt.pdf",
      notes: "",
      linkedReminderId: "rem-4",
      createdAt: "2026-01-10T00:00:00Z",
      updatedAt: "2026-01-10T00:00:00Z",
    },
  ];

  const documents: AdminExpiringDocumentItem[] = [
    {
      id: "doc-1",
      documentName: "Passport",
      documentCategory: "PASSPORT",
      issuingAuthority: "Passport Seva",
      documentNumber: "Z9988771",
      maskedDocumentNumber: "****8771",
      issueDate: "2017-01-01",
      expirationDate: "2026-12-28",
      effectiveStatus: "EXPIRING_SOON",
      daysUntilExpiration: 22,
      attachmentId: null,
      documentReference: "",
      notes: "",
      linkedReminderId: "rem-5",
      createdAt: "2026-01-01T00:00:00Z",
      updatedAt: "2026-01-01T00:00:00Z",
    },
  ];

  const overview: PersonalAdminOverview = {
    defaultCurrency: "INR",
    timezone: "UTC",
    totalActiveObligations: 5,
    billsDueSoon: 1,
    overdueBills: 0,
    upcomingSubscriptionRenewals: 1,
    insuranceRenewalsSoon: 1,
    expiringWarranties: 0,
    expiringDocuments: 1,
    overdueObligations: 0,
    subscriptionCostSummaries: [
      {
        currency: "USD",
        minorUnitDigits: 2,
        activeCount: 1,
        monthlyEquivalentMinor: 2075,
        annualEquivalentMinor: 24900,
      },
    ],
    upcomingTimeline: [
      {
        id: "bill-1",
        section: "BILL",
        title: "Electricity Bill",
        subtitle: "BESCOM",
        targetDate: "2026-12-08",
        daysRemaining: 2,
        statusLabel: "DUE",
        overdue: false,
        amountMinor: 245000,
        currency: "INR",
      },
    ],
  };

  return {
    getHealth: vi.fn().mockResolvedValue({
      status: "UP",
      version: "0.1.0",
      dbSchemaVersion: "6",
      uptimeMs: 100,
    }),
    getDiagnostics: vi.fn().mockResolvedValue({
      dataDir: "/tmp/dayflow",
      dbSizeBytes: 4096,
      vaultSizeBytes: 0,
      tesseractAvailable: false,
      tesseractVersion: null,
      ollamaEnabled: false,
      ollamaReachable: false,
    }),
    getSettings: vi.fn().mockResolvedValue(DEFAULT_APPLICATION_SETTINGS),
    listNotifications: vi.fn().mockResolvedValue([]),
    getReminderDiagnostics: vi.fn().mockResolvedValue({
      schedulerStatus: "RUNNING",
      pendingCount: 0,
      dueCount: 0,
      failedCount: 0,
      unreadNotificationCount: 0,
      lastSchedulerRunAt: null,
      nativeAdapterName: "local",
      nativeNotificationAvailable: false,
      notificationPermissionState: "UNKNOWN",
    }),
    getDashboardOverview: vi.fn().mockResolvedValue(makeDashboardOverview()),
    getPersonalAdminOverview: vi.fn().mockResolvedValue(overview),
    listAdminBills: vi.fn().mockResolvedValue({
      items: bills,
      page: 0,
      size: 50,
      totalElements: bills.length,
      totalPages: 1,
    }),
    createAdminBill: vi.fn().mockImplementation(async (payload) => {
      const created: AdminBillItem = {
        ...bills[0],
        id: "bill-2",
        title: payload.title,
        amountMinor: payload.amountMinor,
        currency: payload.currency ?? "INR",
      };
      bills.push(created);
      return created;
    }),
    deleteAdminBill: vi.fn().mockResolvedValue(undefined),
    recordAdminBillPayment: vi.fn().mockResolvedValue({
      payment: {
        id: "pay-1",
        billId: "bill-1",
        paymentDate: "2026-12-06",
        amountPaidMinor: 245000,
        currency: "INR",
        referenceId: "REF-001",
        paymentMethod: "Auto-debit",
        notes: "",
        createdAt: "2026-12-06T00:00:00Z",
      },
      bill: { ...bills[0], dueDate: "2027-01-08", effectiveStatus: "UPCOMING", daysUntilDue: 33 },
    }),
    listAdminBillPayments: vi.fn().mockResolvedValue([
      {
        id: "pay-1",
        billId: "bill-1",
        paymentDate: "2026-12-06",
        amountPaidMinor: 245000,
        currency: "INR",
        referenceId: "REF-001",
        paymentMethod: "Auto-debit",
        notes: "",
        createdAt: "2026-12-06T00:00:00Z",
      },
    ]),
    listAdminSubscriptions: vi.fn().mockResolvedValue({
      items: subscriptions,
      page: 0,
      size: 50,
      totalElements: subscriptions.length,
      totalPages: 1,
      costSummaries: overview.subscriptionCostSummaries,
    }),
    createAdminSubscription: vi.fn().mockResolvedValue(subscriptions[0]),
    updateAdminSubscription: vi.fn().mockResolvedValue({
      ...subscriptions[0],
      status: "CANCELLED",
    }),
    deleteAdminSubscription: vi.fn().mockResolvedValue(undefined),
    listAdminInsurance: vi.fn().mockResolvedValue({
      items: insurance,
      page: 0,
      size: 50,
      totalElements: insurance.length,
      totalPages: 1,
    }),
    createAdminInsurance: vi.fn().mockResolvedValue(insurance[0]),
    deleteAdminInsurance: vi.fn().mockResolvedValue(undefined),
    listAdminWarranties: vi.fn().mockResolvedValue({
      items: warranties,
      page: 0,
      size: 50,
      totalElements: warranties.length,
      totalPages: 1,
    }),
    createAdminWarranty: vi.fn().mockResolvedValue(warranties[0]),
    deleteAdminWarranty: vi.fn().mockResolvedValue(undefined),
    listAdminExpiringDocuments: vi.fn().mockResolvedValue({
      items: documents,
      page: 0,
      size: 50,
      totalElements: documents.length,
      totalPages: 1,
    }),
    createAdminExpiringDocument: vi.fn().mockResolvedValue(documents[0]),
    deleteAdminExpiringDocument: vi.fn().mockResolvedValue(undefined),
    ...overrides,
  };
}

describe("Phase 9 Personal Admin Workspace & Dashboard Integration", () => {
  it("displays Personal Admin summary on Dashboard and navigates to all 6 Personal Admin sections", async () => {
    const client = createMockClient();
    render(<App transport={createTransport()} clientFactory={() => client} />);

    // Dashboard shows Personal Admin summary card
    await waitFor(() => {
      expect(screen.getByLabelText("Personal Admin summary")).toBeTruthy();
    });
    expect(screen.getByText("Open Personal Admin")).toBeTruthy();

    // Navigate via Dashboard CTA
    fireEvent.click(screen.getByText("Open Personal Admin"));

    await waitFor(() => {
      expect(screen.getByRole("heading", { name: "Personal Admin" })).toBeTruthy();
    });
    expect(screen.getByText("Recurring Subscription Cost Summary")).toBeTruthy();
    expect(screen.getByText("Upcoming Obligations Timeline")).toBeTruthy();

    // Switch through Bills, Subscriptions, Insurance, Warranties, Documents
    fireEvent.click(screen.getByRole("tab", { name: /Bills/i }));
    expect(await screen.findByText("Electricity Bill")).toBeTruthy();

    // Record payment flow
    fireEvent.click(screen.getByRole("button", { name: /Record Payment/i }));
    expect(await screen.findByText(/Record Payment — Electricity Bill/i)).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: /Save Payment Record/i }));
    await waitFor(() => expect(client.recordAdminBillPayment).toHaveBeenCalledTimes(1));

    // Payment history modal
    fireEvent.click(screen.getByRole("button", { name: "Payment history" }));
    expect(await screen.findByText(/Ref: REF-001/i)).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Close dialog" }));

    // Delete confirmation dialog
    fireEvent.click(screen.getByRole("button", { name: "Delete bill" }));
    expect(await screen.findByText("Confirm Removal")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Remove" }));
    await waitFor(() => expect(client.deleteAdminBill).toHaveBeenCalledWith("bill-1"));

    // Wait for reload after delete to complete before switching remaining tabs
    await screen.findByText("Electricity Bill");

    // Subscriptions
    fireEvent.click(screen.getByRole("tab", { name: /Subscriptions/i }));
    expect(await screen.findByText("JetBrains All Products")).toBeTruthy();

    // Insurance (masked policy number)
    fireEvent.click(screen.getByRole("tab", { name: /Insurance/i }));
    expect(await screen.findByText("Family Health Cover")).toBeTruthy();
    expect(screen.getByText("****3344")).toBeTruthy();

    // Warranties
    fireEvent.click(screen.getByRole("tab", { name: /Warranties/i }));
    expect(await screen.findByText("MacBook Pro 14")).toBeTruthy();

    // Expiring Documents (masked document number)
    const docsTab = screen.getByRole("tab", { name: /Documents/i });
    fireEvent.click(docsTab);
    await waitFor(() => expect(docsTab.getAttribute("aria-selected")).toBe("true"));
    expect((await screen.findAllByText("Passport")).length).toBeGreaterThanOrEqual(2);
    expect(screen.getByText("****8771")).toBeTruthy();
  });

  it("supports empty state, error/retry state, and dark theme rendering", async () => {
    const emptyClient = createMockClient({
      getPersonalAdminOverview: vi
        .fn()
        .mockRejectedValueOnce(new Error("SQLite busy"))
        .mockResolvedValue({
          defaultCurrency: "USD",
          timezone: "UTC",
          totalActiveObligations: 0,
          billsDueSoon: 0,
          overdueBills: 0,
          upcomingSubscriptionRenewals: 0,
          insuranceRenewalsSoon: 0,
          expiringWarranties: 0,
          expiringDocuments: 0,
          overdueObligations: 0,
          subscriptionCostSummaries: [],
          upcomingTimeline: [],
        }),
      listAdminBills: vi.fn().mockResolvedValue({
        items: [],
        page: 0,
        size: 50,
        totalElements: 0,
        totalPages: 0,
      }),
      getSettings: vi.fn().mockResolvedValue({
        ...DEFAULT_APPLICATION_SETTINGS,
        appearance: {
          ...DEFAULT_APPLICATION_SETTINGS.appearance,
          theme: "dark",
        },
      }),
    });

    window.localStorage.setItem("dayflow.theme.preference", "dark");
    render(<App transport={createTransport()} clientFactory={() => emptyClient} />);
    await waitFor(() => {
      expect(document.documentElement.dataset.theme).toBe("dark");
    });

    fireEvent.click(screen.getByRole("button", { name: /Personal Admin/i }));
    expect(await screen.findByText("Unable to load Personal Admin")).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: /Try Again/i }));
    expect(await screen.findByText("No upcoming administrative obligations")).toBeTruthy();
  });
});
