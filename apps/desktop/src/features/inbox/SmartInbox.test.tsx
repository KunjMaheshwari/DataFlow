import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import type {
  InboxItem,
  InboxOverview,
  SystemApiClient,
} from "@/lib/api/client";
import type { BackendConnectionInfo, BackendTransport } from "@/lib/tauri/backend";

afterEach(() => {
  cleanup();
  window.localStorage.clear();
});

function createInboxMockApp(initialItems: InboxItem[] = []) {
  let items = [...initialItems];

  const computeOverview = (): InboxOverview => ({
    total: items.length,
    awaitingReview: items.filter((i) => i.processingStatus === "READY_FOR_REVIEW" && !i.reviewedAt).length,
    processing: items.filter((i) => i.processingStatus === "QUEUED" || i.processingStatus === "PROCESSING").length,
    processed: items.filter((i) => i.processingStatus === "READY_FOR_REVIEW").length,
    needsOcr: items.filter((i) => i.processingStatus === "NEEDS_OCR").length,
    failed: items.filter((i) => i.processingStatus === "FAILED").length,
    archived: items.filter((i) => i.processingStatus === "ARCHIVED").length,
  });

  const readyConn: BackendConnectionInfo = {
    baseUrl: "http://127.0.0.1:59888",
    token: "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
    status: "ready",
    restartCount: 0,
    error: null,
  };

  const transport: BackendTransport = {
    isDesktopRuntime: () => true,
    getConnection: vi.fn(async () => readyConn),
    restart: vi.fn(async () => readyConn),
    subscribe: vi.fn(async () => () => {}),
  };

  const client: SystemApiClient = {
    getHealth: vi.fn(async () => ({
      status: "UP" as const,
      version: "0.1.0",
      dbSchemaVersion: "3",
      uptimeMs: 500,
    })),
    getDiagnostics: vi.fn(async () => ({
      dataDir: "/tmp/dayflow-p5",
      dbPath: "/tmp/dayflow-p5/db/dayflow.db",
      dbSizeBytes: 120000,
      vaultSizeBytes: 0,
      backupSizeBytes: 0,
      tesseractAvailable: false,
      tesseractVersion: null,
      ollamaEnabled: false,
      ollamaReachable: false,
    })),
    listInbox: vi.fn(async (params = {}) => {
      let filtered = [...items];
      if (!params.includeArchived && !params.status) {
        filtered = filtered.filter((i) => i.processingStatus !== "ARCHIVED");
      }
      if (params.status) filtered = filtered.filter((i) => i.processingStatus === params.status);
      if (params.captureType) filtered = filtered.filter((i) => i.captureType === params.captureType);
      if (params.q) {
        const q = params.q.toLowerCase();
        filtered = filtered.filter((i) => i.title.toLowerCase().includes(q));
      }
      return {
        items: filtered,
        page: {
          page: 0,
          size: 50,
          totalElements: filtered.length,
          totalPages: filtered.length ? 1 : 0,
          hasNext: false,
          hasPrevious: false,
        },
      };
    }),
    getInboxOverview: vi.fn(async () => computeOverview()),
    getInboxDiagnostics: vi.fn(async () => ({
      ocrEnabled: true,
      ocrAvailable: false,
      ocrVersion: null,
      ocrLanguage: "eng",
      installedOcrLanguages: [],
      maxUploadBytes: 20 * 1024 * 1024,
      maxPdfPages: 100,
      maxTextLength: 100000,
      supportedCaptureTypes: ["TEXT", "PDF", "PNG", "JPEG"],
    })),
    captureText: vi.fn(async ({ title, content }) => {
      const created: InboxItem = {
        id: `txt-${items.length + 1}`,
        title: title ?? content.slice(0, 40),
        captureType: "TEXT",
        originalFilename: null,
        mimeType: "text/plain",
        fileSizeBytes: content.length,
        sha256Checksum: null,
        processingStatus: "READY_FOR_REVIEW",
        extractedText: content,
        extractedTextLength: content.length,
        pageCount: null,
        extractionMethod: "DIRECT_TEXT",
        extractionErrorCode: null,
        extractionErrorMessage: null,
        capturedAt: "2026-12-05T06:00:00Z",
        processingStartedAt: "2026-12-05T06:00:00Z",
        processingCompletedAt: "2026-12-05T06:00:00Z",
        reviewedAt: null,
        archivedAt: null,
        createdAt: "2026-12-05T06:00:00Z",
        updatedAt: "2026-12-05T06:00:00Z",
      };
      items = [created, ...items];
      return created;
    }),
    captureFile: vi.fn(async (file: File) => {
      const existing = items.find((i) => i.originalFilename === file.name);
      if (existing) {
        return { duplicate: true, item: existing };
      }
      const created: InboxItem = {
        id: `file-${items.length + 1}`,
        title: file.name.replace(/\.[^.]+$/, ""),
        captureType: file.type === "application/pdf" ? "PDF" : "PNG",
        originalFilename: file.name,
        mimeType: file.type,
        fileSizeBytes: file.size,
        sha256Checksum: "abcdef1234567890",
        processingStatus: "READY_FOR_REVIEW",
        extractedText: "Extracted PDF text content",
        extractedTextLength: 26,
        pageCount: 1,
        extractionMethod: "PDFBOX_TEXT",
        extractionErrorCode: null,
        extractionErrorMessage: null,
        capturedAt: "2026-12-05T06:05:00Z",
        processingStartedAt: "2026-12-05T06:05:00Z",
        processingCompletedAt: "2026-12-05T06:05:01Z",
        reviewedAt: null,
        archivedAt: null,
        createdAt: "2026-12-05T06:05:00Z",
        updatedAt: "2026-12-05T06:05:01Z",
      };
      items = [created, ...items];
      return { duplicate: false, item: created };
    }),
    fetchInboxContentBlobUrl: vi.fn(async () => "blob:mock-preview"),
    updateInboxItem: vi.fn(async (id, patch) => {
      items = items.map((i) =>
        i.id === id
          ? {
              ...i,
              title: patch.title ?? i.title,
              extractedText: patch.extractedText ?? i.extractedText,
              extractedTextLength: (patch.extractedText ?? i.extractedText).length,
            }
          : i
      );
      return items.find((i) => i.id === id)!;
    }),
    reviewInboxItem: vi.fn(async (id) => {
      items = items.map((i) => (i.id === id ? { ...i, reviewedAt: "2026-12-05T06:10:00Z" } : i));
      return items.find((i) => i.id === id)!;
    }),
    archiveInboxItem: vi.fn(async (id) => {
      items = items.map((i) =>
        i.id === id ? { ...i, processingStatus: "ARCHIVED", archivedAt: "2026-12-05T06:11:00Z" } : i
      );
      return items.find((i) => i.id === id)!;
    }),
    deleteInboxItem: vi.fn(async (id) => {
      items = items.filter((i) => i.id !== id);
    }),
    retryInboxItem: vi.fn(async (id) => items.find((i) => i.id === id)!),
  };

  return { transport, client, clientFactory: () => client };
}

describe("Phase 5 Smart Inbox & Universal Capture UI", () => {
  it("renders empty state, captures text, imports PDF, edits, marks reviewed, archives & deletes", async () => {
    const { transport, client, clientFactory } = createInboxMockApp();
    render(<App transport={transport} clientFactory={clientFactory} />);

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /^Inbox$/i })).toBeTruthy();
    });
    fireEvent.click(screen.getByRole("button", { name: /^Inbox$/i }));

    // Empty state
    await waitFor(() => {
      expect(screen.getByText("Your Smart Inbox is empty")).toBeTruthy();
    });

    // Capture text via Quick Capture
    fireEvent.click(screen.getAllByRole("button", { name: "Capture Text" })[0]);
    const textarea = await screen.findByLabelText(/What do you want to remember/i);
    fireEvent.change(screen.getByLabelText(/Title \(Optional\)/i), {
      target: { value: "Water Utility Bill" },
    });
    fireEvent.change(textarea, { target: { value: "Due on December 20, amount $42" } });
    fireEvent.click(screen.getByRole("button", { name: "Capture Item" }));

    await waitFor(() => {
      expect(screen.getByText("Water Utility Bill")).toBeTruthy();
    });

    // Import PDF file
    fireEvent.click(screen.getByRole("button", { name: "Import PDF / Image" }));
    const fileInput = await screen.findByLabelText("Select PDF or image file");
    const pdfFile = new File(["%PDF-1.4 sample"], "insurance.pdf", { type: "application/pdf" });
    fireEvent.change(fileInput, { target: { files: [pdfFile] } });

    await waitFor(() => {
      expect(client.captureFile).toHaveBeenCalledTimes(1);
      expect(screen.getByText("Item Details")).toBeTruthy();
    });

    // Mark reviewed
    fireEvent.click(screen.getByRole("button", { name: "Mark Reviewed" }));
    await waitFor(() => {
      expect(client.reviewInboxItem).toHaveBeenCalledTimes(1);
    });

    // Archive with confirmation dialog
    fireEvent.click(screen.getByRole("button", { name: "Archive" }));
    expect(screen.getByText("Archive inbox item?")).toBeTruthy();
    fireEvent.click(screen.getAllByRole("button", { name: "Archive" }).pop()!);
    await waitFor(() => {
      expect(client.archiveInboxItem).toHaveBeenCalledTimes(1);
    });

    // Open text item & delete with confirmation dialog
    fireEvent.click(screen.getByText("Water Utility Bill"));
    fireEvent.click(screen.getByRole("button", { name: "Delete" }));
    expect(screen.getByText("Delete inbox item permanently?")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Delete Permanently" }));
    await waitFor(() => {
      expect(client.deleteInboxItem).toHaveBeenCalledTimes(1);
    });
  });
});
