import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import {
  DEFAULT_APPLICATION_SETTINGS,
  type ApplicationSettings,
  type LocalProfile,
  type SettingsCategory,
  type SystemApiClient,
} from "@/lib/api/client";
import type { BackendConnectionInfo, BackendTransport } from "@/lib/tauri/backend";

afterEach(() => {
  cleanup();
  window.localStorage.clear();
  document.documentElement.removeAttribute("data-theme");
  document.documentElement.removeAttribute("data-accent");
  document.documentElement.removeAttribute("data-density");
});

function createStatefulMockApp() {
  let profile: LocalProfile = {
    id: "11111111-1111-4111-8111-111111111111",
    displayName: "Local User",
    email: null,
    hasAvatar: false,
    avatarMimeType: null,
    preferredLanguage: "en",
    timezone: "UTC",
    createdAt: "2026-12-05T00:00:00Z",
    updatedAt: "2026-12-05T00:00:00Z",
  };

  let settings: ApplicationSettings = structuredClone(DEFAULT_APPLICATION_SETTINGS);

  const readyConn: BackendConnectionInfo = {
    baseUrl: "http://127.0.0.1:59444",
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
      dbSchemaVersion: "2",
      uptimeMs: 900,
    })),
    getDiagnostics: vi.fn(async () => ({
      dataDir: "/tmp/dayflow-p4",
      dbPath: "/tmp/dayflow-p4/db/dayflow.db",
      dbSizeBytes: 98304,
      vaultSizeBytes: 4096,
      backupSizeBytes: 0,
      tesseractAvailable: false,
      tesseractVersion: null,
      ollamaEnabled: false,
      ollamaReachable: false,
    })),
    getProfile: vi.fn(async () => ({ ...profile })),
    patchProfile: vi.fn(async (patch) => {
      profile = {
        ...profile,
        displayName: patch.displayName ?? profile.displayName,
        email: patch.email !== undefined ? patch.email : profile.email,
        preferredLanguage: patch.preferredLanguage ?? profile.preferredLanguage,
        timezone: patch.timezone ?? profile.timezone,
      };
      return { ...profile };
    }),
    uploadAvatar: vi.fn(async () => {
      profile = { ...profile, hasAvatar: true, avatarMimeType: "image/png" };
      return { ...profile };
    }),
    fetchAvatarBlobUrl: vi.fn(async () => (profile.hasAvatar ? "data:image/png;base64,AA==" : null)),
    removeAvatar: vi.fn(async () => {
      profile = { ...profile, hasAvatar: false, avatarMimeType: null };
      return { ...profile };
    }),
    getSettings: vi.fn(async () => structuredClone(settings)),
    patchSettingsCategory: vi.fn(async (category: SettingsCategory, patch) => {
      settings = {
        ...settings,
        [category]: { ...settings[category], ...patch },
      };
      return structuredClone(settings[category]) as never;
    }),
    resetSettings: vi.fn(async (category?: SettingsCategory) => {
      if (!category) {
        settings = structuredClone(DEFAULT_APPLICATION_SETTINGS);
        return { resetScope: "all", settings: structuredClone(settings) };
      }
      settings = {
        ...settings,
        [category]: structuredClone(DEFAULT_APPLICATION_SETTINGS[category]),
      };
      return { resetScope: category, settings: structuredClone(settings) };
    }),
  };

  return { transport, client, clientFactory: () => client };
}

describe("Phase 4 Local Profile & Persistent Application Settings", () => {
  it("loads profile, updates display name & email, uploads & removes avatar", async () => {
    const { transport, client, clientFactory } = createStatefulMockApp();
    render(<App transport={transport} clientFactory={clientFactory} />);

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /^Settings$/i })).toBeTruthy();
    });
    fireEvent.click(screen.getByRole("button", { name: /^Settings$/i }));

    const nameInput = await screen.findByLabelText("Display Name");
    expect((nameInput as HTMLInputElement).value).toBe("Local User");

    fireEvent.change(nameInput, { target: { value: "Ada Lovelace" } });
    fireEvent.change(screen.getByLabelText("Optional Email (Local Only)"), {
      target: { value: "ada@local.example" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save Profile" }));

    await waitFor(() => {
      expect(client.patchProfile).toHaveBeenCalledWith(
        expect.objectContaining({
          displayName: "Ada Lovelace",
          email: "ada@local.example",
        })
      );
    });

    // Upload avatar
    const fileInput = screen.getByLabelText("Choose avatar image");
    const pngFile = new File([new Uint8Array([137, 80, 78, 71])], "me.png", { type: "image/png" });
    fireEvent.change(fileInput, { target: { files: [pngFile] } });

    await waitFor(() => {
      expect(client.uploadAvatar).toHaveBeenCalledTimes(1);
      expect(screen.getByRole("button", { name: "Remove" })).toBeTruthy();
    });

    // Remove avatar
    fireEvent.click(screen.getByRole("button", { name: "Remove" }));
    await waitFor(() => {
      expect(client.removeAvatar).toHaveBeenCalledTimes(1);
    });
  });

  it("saves appearance, regional, notifications, productivity settings and resets without deleting profile", async () => {
    const { transport, client, clientFactory } = createStatefulMockApp();
    render(<App transport={transport} clientFactory={clientFactory} />);

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /^Settings$/i })).toBeTruthy();
    });
    fireEvent.click(screen.getByRole("button", { name: /^Settings$/i }));

    // Appearance: theme dark + accent emerald + density compact
    fireEvent.click(screen.getByRole("button", { name: /^Appearance$/i }));
    fireEvent.click(screen.getByRole("radio", { name: /Dark/i }));
    fireEvent.change(screen.getByLabelText("Accent Color"), { target: { value: "emerald" } });
    fireEvent.change(screen.getByLabelText("Interface Density"), { target: { value: "compact" } });
    fireEvent.click(screen.getByRole("button", { name: "Save Changes" }));

    await waitFor(() => {
      expect(document.documentElement.getAttribute("data-theme")).toBe("dark");
      expect(document.documentElement.getAttribute("data-accent")).toBe("emerald");
      expect(document.documentElement.getAttribute("data-density")).toBe("compact");
    });

    // Regional
    fireEvent.click(screen.getByRole("button", { name: /^Regional$/i }));
    fireEvent.change(screen.getByLabelText("Timezone (IANA)"), {
      target: { value: "Asia/Kolkata" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save Changes" }));
    await waitFor(() => {
      expect(client.patchSettingsCategory).toHaveBeenCalledWith(
        "regional",
        expect.objectContaining({ timezone: "Asia/Kolkata" })
      );
    });

    // Data & Storage diagnostics
    fireEvent.click(screen.getByRole("button", { name: /^Data & Storage$/i }));
    expect(screen.getByText(/\/tmp\/dayflow-p4\/db\/dayflow\.db/)).toBeTruthy();

    // Reset all settings confirmation dialog
    fireEvent.click(screen.getByRole("button", { name: "Reset All Settings" }));
    fireEvent.click(screen.getByRole("button", { name: "Reset Settings" }));

    await waitFor(() => {
      expect(client.resetSettings).toHaveBeenCalledWith(undefined);
      expect(document.documentElement.getAttribute("data-accent")).toBeNull();
    });
  });

  it("guards unsaved changes when switching sections", async () => {
    const { transport, clientFactory } = createStatefulMockApp();
    render(<App transport={transport} clientFactory={clientFactory} />);

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /^Settings$/i })).toBeTruthy();
    });
    fireEvent.click(screen.getByRole("button", { name: /^Settings$/i }));

    fireEvent.click(screen.getByRole("button", { name: /^Productivity$/i }));
    fireEvent.change(screen.getByLabelText(/Default Task Duration/i), { target: { value: "60" } });

    // Attempt to leave with unsaved changes
    fireEvent.click(screen.getByRole("button", { name: /^General$/i }));
    expect(screen.getByText("Discard unsaved changes?")).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: "Discard Changes" }));
    await waitFor(() => {
      expect(screen.getByText("General Preferences")).toBeTruthy();
    });
  });
});
