import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import {
  DEFAULT_APPLICATION_SETTINGS,
  type LibraryDocumentCategory,
  type LibraryDocumentDetails,
  type LibraryDocumentFolder,
  type LibraryDocumentSummary,
  type LibraryStorageOverview,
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

function makeSummary(): LibraryDocumentSummary {
  return {
    id: "doc-1",
    displayName: "Tax Return 2026",
    description: "Annual filing",
    folderId: "folder-1",
    folderName: "Taxes",
    categoryId: "cat-financial",
    categoryName: "Financial",
    currentVersionId: "ver-1",
    currentVersionNumber: 1,
    originalFilename: "tax-return-2026.txt",
    mimeType: "text/plain; charset=utf-8",
    fileExtension: "txt",
    fileSizeBytes: 2048,
    sha256Checksum: "abc123def456",
    pageCount: null,
    sourceType: "IMPORT",
    sourceInboxItemId: null,
    starred: false,
    previewable: true,
    extractionStatus: "COMPLETED",
    tags: ["tax", "2026"],
    referenceCount: 1,
    lastAccessedAt: "2026-12-06T00:00:00Z",
    archivedAt: null,
    createdAt: "2026-12-06T00:00:00Z",
    updatedAt: "2026-12-06T00:00:00Z",
  };
}

function makeDetails(summary: LibraryDocumentSummary): LibraryDocumentDetails {
  return {
    summary,
    extraction: {
      documentId: summary.id,
      versionId: summary.currentVersionId,
      status: "COMPLETED",
      method: "DIRECT_TEXT",
      extractedText: "Income tax summary 2026",
      extractedTextLength: 23,
      pageCount: null,
      errorCode: null,
      errorMessage: null,
      extractedAt: "2026-12-06T00:00:00Z",
      updatedAt: "2026-12-06T00:00:00Z",
    },
    versions: [
      {
        id: "ver-1",
        documentId: summary.id,
        versionNumber: 1,
        originalFilename: "tax-return-2026.txt",
        storageRef: "documents/ab/ver-1.txt",
        mimeType: "text/plain; charset=utf-8",
        fileExtension: "txt",
        fileSizeBytes: 2048,
        sha256Checksum: "abc123def456",
        pageCount: null,
        changeNote: "Initial import",
        current: true,
        createdAt: "2026-12-06T00:00:00Z",
      },
    ],
    references: [
      {
        id: "ref-1",
        documentId: summary.id,
        targetType: "TASK",
        targetId: "task-1",
        targetLabel: "File 2026 Return",
        createdAt: "2026-12-06T00:00:00Z",
      },
    ],
    auditLog: [],
  };
}

function createMockClient(overrides: Partial<SystemApiClient> = {}): SystemApiClient {
  const summary = makeSummary();
  const details = makeDetails(summary);
  const folders: LibraryDocumentFolder[] = [
    {
      id: "folder-1",
      name: "Taxes",
      parentFolderId: null,
      documentCount: 1,
      archivedAt: null,
      createdAt: "2026-12-06T00:00:00Z",
      updatedAt: "2026-12-06T00:00:00Z",
    },
  ];
  const categories: LibraryDocumentCategory[] = [
    {
      id: "cat-financial",
      name: "Financial",
      system: true,
      documentCount: 1,
      createdAt: "2026-01-01T00:00:00Z",
      updatedAt: "2026-01-01T00:00:00Z",
    },
  ];
  const storage: LibraryStorageOverview = {
    totalDocuments: 1,
    totalVersions: 1,
    totalStorageBytes: 2048,
    activeDocuments: 1,
    archivedDocuments: 0,
    starredDocuments: 0,
    duplicateChecksumGroups: 0,
    duplicateExtraBytes: 0,
    logicalStorageLocation: "Local Vault (vault/documents)",
    storageScopeNote: "Totals reflect persisted document versions stored in the DayFlow Zero local vault.",
    byFileType: [{ fileExtension: "txt", mimeType: "text/plain", documentCount: 1, totalBytes: 2048 }],
    byCategory: [{ categoryId: "cat-financial", categoryName: "Financial", documentCount: 1, totalBytes: 2048 }],
  };

  return {
    getHealth: vi.fn().mockResolvedValue({
      status: "UP",
      version: "0.1.0",
      dbSchemaVersion: "7",
      uptimeMs: 100,
    }),
    getDiagnostics: vi.fn().mockResolvedValue({
      dataDir: "/tmp/dayflow",
      dbSizeBytes: 4096,
      vaultSizeBytes: 2048,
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
    listLibraryDocuments: vi.fn().mockResolvedValue({
      items: [summary],
      page: 0,
      size: 50,
      totalElements: 1,
      totalPages: 1,
    }),
    searchLibraryDocuments: vi.fn().mockResolvedValue({
      items: [summary],
      page: 0,
      size: 50,
      totalElements: 1,
      totalPages: 1,
    }),
    listLibraryDocumentFolders: vi.fn().mockResolvedValue(folders),
    createLibraryDocumentFolder: vi.fn().mockResolvedValue({
      ...folders[0],
      id: "folder-2",
      name: "Insurance",
      documentCount: 0,
    }),
    listLibraryDocumentCategories: vi.fn().mockResolvedValue(categories),
    getLibraryDocumentDetails: vi.fn().mockResolvedValue(details),
    getLibraryDocumentPreview: vi.fn().mockResolvedValue({
      documentId: summary.id,
      displayName: summary.displayName,
      mimeType: summary.mimeType,
      fileExtension: summary.fileExtension,
      fileSizeBytes: summary.fileSizeBytes,
      pageCount: null,
      previewable: true,
      previewKind: "TEXT",
      textContent: "Income tax summary 2026",
      extractedText: "Income tax summary 2026",
      importedAt: summary.createdAt,
    }),
    updateLibraryDocumentMetadata: vi.fn().mockResolvedValue(details),
    starLibraryDocument: vi.fn().mockResolvedValue({
      ...details,
      summary: { ...summary, starred: true },
    }),
    getLibraryStorageOverview: vi.fn().mockResolvedValue(storage),
    ...overrides,
  };
}

describe("Phase 10 Documents & Personal Knowledge Management UI", () => {
  it("renders Documents workspace, switches views, previews text, edits metadata, inspects versions/links, and shows storage overview", async () => {
    const client = createMockClient();
    render(<App transport={createTransport()} clientFactory={() => client} />);

    // Navigate to Documents via sidebar
    await waitFor(() => {
      expect(screen.getByRole("button", { name: /^Documents$/i })).toBeTruthy();
    });
    fireEvent.click(screen.getByRole("button", { name: /^Documents$/i }));

    expect(await screen.findByText("Tax Return 2026")).toBeTruthy();

    // Grid / List toggle
    fireEvent.click(screen.getByRole("button", { name: "Grid view" }));
    expect(screen.getByText("#tax")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "List view" }));

    // Open document details & text preview
    fireEvent.click(screen.getByText("Tax Return 2026"));
    expect(await screen.findByText("Income tax summary 2026")).toBeTruthy();

    // Details tab -> save metadata
    fireEvent.click(screen.getByRole("tab", { name: "Details" }));
    fireEvent.click(screen.getByRole("button", { name: "Save Metadata" }));
    await waitFor(() => expect(client.updateLibraryDocumentMetadata).toHaveBeenCalledTimes(1));

    // Versions tab
    fireEvent.click(screen.getByRole("tab", { name: /Versions/i }));
    expect(await screen.findByText("v1")).toBeTruthy();

    // Links tab
    fireEvent.click(screen.getByRole("tab", { name: /Links/i }));
    expect(await screen.findByText("File 2026 Return")).toBeTruthy();

    // Storage Overview section
    fireEvent.click(screen.getByRole("button", { name: "Storage Overview" }));
    expect(await screen.findByText("Local Vault (vault/documents)")).toBeTruthy();
  });

  it("supports empty state, error/retry state, and dark theme", async () => {
    const client = createMockClient({
      listLibraryDocuments: vi
        .fn()
        .mockRejectedValueOnce(new Error("Vault unavailable"))
        .mockResolvedValue({
          items: [],
          page: 0,
          size: 50,
          totalElements: 0,
          totalPages: 0,
        }),
    });

    window.localStorage.setItem("dayflow.theme.preference", "dark");
    render(<App transport={createTransport()} clientFactory={() => client} />);

    await waitFor(() => {
      expect(document.documentElement.dataset.theme).toBe("dark");
    });

    fireEvent.click(screen.getByRole("button", { name: /^Documents$/i }));
    expect(await screen.findByText("Unable to load documents")).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: /Try Again/i }));
    expect(await screen.findByText("No documents found")).toBeTruthy();
  });
});
