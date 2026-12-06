import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import { DEFAULT_APPLICATION_SETTINGS, type SystemApiClient } from "@/lib/api/client";
import type { BackendConnectionInfo, BackendTransport } from "@/lib/tauri/backend";

afterEach(() => {
  cleanup();
  window.localStorage.clear();
});

function createTransport(): BackendTransport {
  const readyConn: BackendConnectionInfo = {
    status: "ready",
    baseUrl: "http://127.0.0.1:49700",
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

function createMockClient(): SystemApiClient {
  return {
    getHealth: vi.fn().mockResolvedValue({ status: "UP", version: "0.1.0", dbSchemaVersion: "9", uptimeMs: 100 }),
    getDiagnostics: vi.fn().mockResolvedValue({
      dataDir: "/tmp/dayflow",
      dbSizeBytes: 8192,
      vaultSizeBytes: 1024,
      backupSizeBytes: 4096,
      tesseractAvailable: false,
      tesseractVersion: null,
      ollamaEnabled: false,
      ollamaReachable: false,
    }),
    getProfile: vi.fn().mockResolvedValue({
      id: "local-profile",
      displayName: "Local User",
      email: null,
      preferredLanguage: "en",
      timezone: "UTC",
      hasAvatar: false,
      avatarMimeType: null,
      createdAt: "2026-12-06T00:00:00Z",
      updatedAt: "2026-12-06T00:00:00Z",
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
    listBackups: vi.fn().mockResolvedValue([
      {
        id: "b-1",
        fileName: "dayflow-backup-20261206-120000-b1.zip",
        filePath: "/tmp/dayflow/backups/dayflow-backup-20261206-120000-b1.zip",
        byteSize: 4096,
        sha256: "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
        triggerType: "MANUAL",
        status: "SUCCESS",
        errorMessage: null,
        createdAt: "2026-12-06T12:00:00Z",
        fileExists: true,
      },
    ]),
    createBackup: vi.fn().mockResolvedValue({
      id: "b-2",
      fileName: "dayflow-backup-20261206-120500-b2.zip",
      filePath: "/tmp/dayflow/backups/dayflow-backup-20261206-120500-b2.zip",
      byteSize: 4096,
      sha256: "1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef",
      triggerType: "MANUAL",
      status: "SUCCESS",
      errorMessage: null,
      createdAt: "2026-12-06T12:05:00Z",
      fileExists: true,
    }),
    validateBackup: vi.fn().mockResolvedValue({
      valid: true,
      backupId: "b-1",
      schemaVersion: "9",
      appVersion: "0.1.0",
      verifiedFileCount: 2,
      totalBytes: 4096,
      archiveChecksumOk: true,
      dbIntegrityOk: true,
      foreignKeysOk: true,
      errors: [],
    }),
    restoreBackup: vi.fn().mockResolvedValue({
      restored: true,
      restoredBackupId: "b-1",
      preRestoreSnapshotId: "pre-1",
      dbIntegrityOk: true,
      foreignKeysOk: true,
      reindexedSearchCount: 5,
      message: "Backup restored and verified successfully.",
    }),
  };
}

describe("Phase 13 Component A — Backup & Recovery Settings UI", () => {
  it("lists backups, creates a backup, validates integrity, and requires confirmation to restore", async () => {
    const client = createMockClient();
    render(<App transport={createTransport()} clientFactory={() => client} />);

    await waitFor(() => expect(screen.getByText("Today's Focus")).toBeTruthy());

    fireEvent.click(screen.getByRole("button", { name: /^Settings$/i }));
    fireEvent.click(await screen.findByRole("button", { name: /^Data & Storage$/i }));

    expect(await screen.findByText("Local Backup & Disaster Recovery")).toBeTruthy();
    expect(await screen.findByText("dayflow-backup-20261206-120000-b1.zip")).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: "Create Backup" }));
    await waitFor(() => expect(client.createBackup).toHaveBeenCalledTimes(1));

    fireEvent.click(screen.getByRole("button", { name: "Validate" }));
    expect(await screen.findByText(/Integrity & FK OK/)).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: "Restore" }));
    expect(await screen.findByText("Restore local backup?")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Restore Backup" }));
    await waitFor(() => expect(client.restoreBackup).toHaveBeenCalledWith("b-1", true));
  });
});
