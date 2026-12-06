import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import {
  DEFAULT_APPLICATION_SETTINGS,
  type GlobalSearchResponse,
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

function createMockClient(overrides: Partial<SystemApiClient> = {}): SystemApiClient {
  const searchResp: GlobalSearchResponse = {
    query: "electricity",
    latencyMs: 2,
    results: {
      items: [
        {
          entityId: "bill-1",
          entityType: "BILL",
          title: "Electricity Bill",
          snippet: "BESCOM monthly utility",
          category: "ELECTRICITY",
          status: "DUE",
          relevantDate: "2026-12-08",
          archived: false,
          routeId: "personal-admin",
          updatedAt: "2026-12-06T00:00:00Z",
        },
        {
          entityId: "doc-1",
          entityType: "DOCUMENT",
          title: "Electricity Invoice Dec.pdf",
          snippet: "Paid receipt",
          category: "Financial",
          status: "PDF",
          relevantDate: "2026-12-01",
          archived: false,
          routeId: "documents",
          updatedAt: "2026-12-06T00:00:00Z",
        },
      ],
      page: 0,
      size: 20,
      totalElements: 2,
      totalPages: 1,
    },
  };

  return {
    getHealth: vi.fn().mockResolvedValue({
      status: "UP",
      version: "0.1.0",
      dbSchemaVersion: "8",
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
    globalSearch: vi.fn().mockResolvedValue(searchResp),
    listRecentSearches: vi.fn().mockResolvedValue([
      {
        id: "r-1",
        queryText: "electricity",
        lastUsedAt: "2026-12-06T00:00:00Z",
        useCount: 2,
      },
    ]),
    clearRecentSearches: vi.fn().mockResolvedValue(undefined),
    getSearchSuggestions: vi.fn().mockResolvedValue({
      recentItems: [],
      categories: ["Financial", "Utilities"],
    }),
    getPersonalAdminOverview: vi.fn().mockResolvedValue({
      defaultCurrency: "INR",
      timezone: "UTC",
      totalActiveObligations: 1,
      billsDueSoon: 1,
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
    listAdminSubscriptions: vi.fn().mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      totalElements: 0,
      totalPages: 0,
      costSummaries: [],
    }),
    listAdminInsurance: vi.fn().mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      totalElements: 0,
      totalPages: 0,
    }),
    listAdminWarranties: vi.fn().mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      totalElements: 0,
      totalPages: 0,
    }),
    listAdminExpiringDocuments: vi.fn().mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      totalElements: 0,
      totalPages: 0,
    }),
    listLibraryDocuments: vi.fn().mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      totalElements: 0,
      totalPages: 0,
    }),
    listLibraryDocumentFolders: vi.fn().mockResolvedValue([]),
    listLibraryDocumentCategories: vi.fn().mockResolvedValue([]),
    ...overrides,
  };
}

describe("Phase 11 Global Search & Intelligent Navigation UI", () => {
  it("opens via Cmd+K, filters, navigates via ArrowDown + Enter, and clears recent searches", async () => {
    const client = createMockClient();
    render(<App transport={createTransport()} clientFactory={() => client} />);

    await waitFor(() => {
      expect(screen.getByText("Today's Focus")).toBeTruthy();
    });

    // Open with Cmd+K
    fireEvent.keyDown(window, { key: "k", metaKey: true });
    const searchBox = await screen.findByLabelText("Search workspace");

    // Recent search chip visible & clearable
    expect(await screen.findByText("electricity")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: /Clear/i }));
    await waitFor(() => expect(client.clearRecentSearches).toHaveBeenCalledTimes(1));

    // Type query & wait for debounced search
    fireEvent.change(searchBox, { target: { value: "electricity" } });
    expect(await screen.findByText("Electricity Bill")).toBeTruthy();
    expect(screen.getByText("Electricity Invoice Dec.pdf")).toBeTruthy();

    // Filter pill click (scoped to filter bar inside search dialog)
    const filterBar = screen.getByRole("group", { name: "Filter by module" });
    fireEvent.click(within(filterBar).getByRole("button", { name: "Documents" }));
    await waitFor(() => {
      expect(client.globalSearch).toHaveBeenCalledWith(
        expect.objectContaining({ types: "DOCUMENT" })
      );
    });

    // ArrowDown to second item (Documents) and press Enter -> navigates to Documents workspace
    fireEvent.keyDown(searchBox, { key: "ArrowDown" });
    fireEvent.keyDown(searchBox, { key: "Enter" });

    await waitFor(() => {
      expect(screen.getByRole("heading", { name: "Documents" })).toBeTruthy();
    });
  });

  it("handles error/retry state and dark theme", async () => {
    const client = createMockClient({
      globalSearch: vi
        .fn()
        .mockRejectedValueOnce(new Error("FTS5 unavailable"))
        .mockResolvedValue({
          query: "",
          latencyMs: 1,
          results: { items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 },
        }),
    });

    window.localStorage.setItem("dayflow.theme.preference", "dark");
    render(<App transport={createTransport()} clientFactory={() => client} />);
    await waitFor(() => {
      expect(document.documentElement.dataset.theme).toBe("dark");
      expect(screen.getByText("Today's Focus")).toBeTruthy();
    });

    fireEvent.keyDown(window, { key: "k", metaKey: true });
    expect(await screen.findByText("Search unavailable")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: /Try Again/i }));
    await waitFor(() => expect(client.globalSearch).toHaveBeenCalledTimes(2));

    // Cmd+K toggles the dialog closed
    fireEvent.keyDown(window, { key: "k", metaKey: true });
    await waitFor(() => {
      expect(screen.queryByLabelText("Search workspace")).toBeNull();
    });
  });

  it("does not pollute recent searches on live typing and records recent query on selection", async () => {
    const client = createMockClient();
    render(<App transport={createTransport()} clientFactory={() => client} />);

    await waitFor(() => {
      expect(screen.getByText("Today's Focus")).toBeTruthy();
    });

    fireEvent.keyDown(window, { key: "k", metaKey: true });
    const searchBox = await screen.findByLabelText("Search workspace");

    fireEvent.change(searchBox, { target: { value: "electricity" } });
    expect(await screen.findByText("Electricity Bill")).toBeTruthy();

    // Live debounced search must pass recordRecent: false
    await waitFor(() => {
      expect(client.globalSearch).toHaveBeenCalledWith(
        expect.objectContaining({ q: "electricity", recordRecent: false })
      );
    });

    // Selecting a result records the final query with recordRecent: true
    fireEvent.click(screen.getByText("Electricity Bill"));
    await waitFor(() => {
      expect(client.globalSearch).toHaveBeenCalledWith(
        expect.objectContaining({ q: "electricity", recordRecent: true })
      );
    });
  });
});
