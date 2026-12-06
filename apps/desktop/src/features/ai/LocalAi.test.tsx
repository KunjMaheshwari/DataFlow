import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import {
  DEFAULT_APPLICATION_SETTINGS,
  type SystemApiClient,
} from "@/lib/api/client";
import type { BackendConnectionInfo, BackendTransport } from "@/lib/tauri/backend";

afterEach(() => {
  cleanup();
  window.localStorage.clear();
});

function createTransport(): BackendTransport {
  const readyConn: BackendConnectionInfo = {
    status: "ready",
    baseUrl: "http://127.0.0.1:49400",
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
  let currentSettings = structuredClone(DEFAULT_APPLICATION_SETTINGS);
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
    getSettings: vi.fn().mockImplementation(async () => currentSettings),
    patchSettingsCategory: vi.fn().mockImplementation(async (cat, patch) => {
      currentSettings = {
        ...currentSettings,
        [cat]: { ...(currentSettings[cat as keyof typeof currentSettings] as object), ...(patch as object) },
      };
      return currentSettings[cat as keyof typeof currentSettings];
    }),
    resetSettings: vi.fn().mockImplementation(async () => {
      currentSettings = structuredClone(DEFAULT_APPLICATION_SETTINGS);
      return { resetScope: "ai", settings: currentSettings };
    }),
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
    testAiConnection: vi.fn().mockResolvedValue({
      reachable: true,
      modelAvailable: true,
      endpoint: "http://127.0.0.1:11434",
      selectedModel: "llama3.2:latest",
      availableModels: ["llama3.2:latest", "mistral:7b"],
      latencyMs: 12,
      message: "Connected to local Ollama and model 'llama3.2:latest' is ready.",
    }),
  };
}

describe("Phase 12 Component A — Optional Local AI Settings UI", () => {
  it("shows Local AI disabled by default, tests local Ollama connection, and saves settings", async () => {
    const client = createMockClient();
    render(<App transport={createTransport()} clientFactory={() => client} />);

    await waitFor(() => {
      expect(screen.getByText("Today's Focus")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: "Settings" }));
    fireEvent.click(await screen.findByRole("button", { name: "Local AI" }));

    expect(await screen.findByText("Optional Local AI (Ollama)")).toBeTruthy();
    expect(screen.getByText("Disabled")).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: "Test Connection" }));
    expect(await screen.findByText(/Reachable \(12ms\)/)).toBeTruthy();
    expect(screen.getByText("llama3.2:latest")).toBeTruthy();

    fireEvent.click(screen.getByRole("switch"));
    fireEvent.click(screen.getByText("llama3.2:latest"));
    fireEvent.click(screen.getByRole("button", { name: "Save AI Settings" }));

    await waitFor(() => {
      expect(client.patchSettingsCategory).toHaveBeenCalledWith(
        "ai",
        expect.objectContaining({
          enabled: true,
          provider: "ollama",
          model: "llama3.2:latest",
        })
      );
    });
  });
});
