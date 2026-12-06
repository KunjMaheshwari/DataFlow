import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { Sidebar } from "@/components/layout/Sidebar";
import { UpdaterProvider } from "@/features/updater/UpdaterProvider";
import { UpdateApplicationSection } from "@/features/settings/UpdateApplicationSection";
import type { UpdaterDriver } from "@/lib/tauri/updater";

vi.mock("@/features/runtime/BackendProvider", () => ({
  useBackendRuntime: () => ({
    phase: "ready",
    health: { status: "UP", version: "1.0.0", dbSchemaVersion: "9", uptimeMs: 100 },
  }),
}));

afterEach(() => {
  cleanup();
});

function makeDriver(overrides: Partial<UpdaterDriver> = {}): UpdaterDriver {
  return {
    isTauriRuntime: () => true,
    isOnline: () => true,
    getConfigStatus: vi.fn().mockResolvedValue({
      configured: true,
      currentVersion: "1.0.0",
      endpoint: "https://github.com/KunjMaheshwari/DataFlow/releases/latest/download/latest.json",
      reason: null,
    }),
    checkForUpdate: vi.fn().mockResolvedValue(null),
    restartForUpdate: vi.fn().mockResolvedValue(undefined),
    ...overrides,
  };
}

describe("Sidebar Collapsed Alignment, Tooltips & Logo Size", () => {
  it("renders centered 40x40 collapsed nav icons with hover tooltips and preserves 32px logo", () => {
    const onSelect = vi.fn();
    const onToggle = vi.fn();
    const { rerender } = render(
      <Sidebar
        activeRoute="home"
        collapsed={false}
        onSelectRoute={onSelect}
        onToggleCollapse={onToggle}
      />
    );

    const expandedLogo = screen.getByAltText("Kunj’s Productivity App");
    expect(expandedLogo.className).toContain("h-8");
    expect(expandedLogo.className).toContain("w-8");
    expect(expandedLogo.className).toContain("aspect-square");

    rerender(
      <Sidebar
        activeRoute="home"
        collapsed={true}
        onSelectRoute={onSelect}
        onToggleCollapse={onToggle}
      />
    );

    const collapsedLogo = screen.getByAltText("Kunj’s Productivity App");
    expect(collapsedLogo.className).toContain("h-8");
    expect(collapsedLogo.className).toContain("w-8");

    const tasksBtn = screen.getByRole("button", { name: "Tasks" });
    expect(tasksBtn.className).toContain("w-10");
    expect(tasksBtn.className).toContain("h-10");
    expect(tasksBtn.className).toContain("justify-center");
    expect(tasksBtn.className).toContain("mx-auto");

    // Hovering collapsed nav item displays tooltip with label
    fireEvent.mouseEnter(tasksBtn.parentElement!);
    expect(screen.getByRole("tooltip").textContent).toBe("Tasks");
    fireEvent.mouseLeave(tasksBtn.parentElement!);

    // Clicking still routes cleanly
    fireEvent.click(tasksBtn);
    expect(onSelect).toHaveBeenCalledWith("tasks");
  });
});

describe("Automatic Application Updater Scenarios", () => {
  it("shows clear unavailable state when signing key / update channel is unconfigured", async () => {
    const driver = makeDriver({
      getConfigStatus: vi.fn().mockResolvedValue({
        configured: false,
        currentVersion: "1.0.0",
        endpoint: "https://github.com/KunjMaheshwari/DataFlow/releases/latest/download/latest.json",
        reason: "Updater signing public key is not configured yet.",
      }),
    });

    render(
      <UpdaterProvider driver={driver} disableAutoCheck>
        <UpdateApplicationSection />
      </UpdaterProvider>
    );

    await waitFor(() => {
      expect(screen.getByText("Updates Unavailable")).toBeTruthy();
    });
    expect(screen.getByText(/signing public key is not configured/i)).toBeTruthy();
    expect(screen.getByRole("button", { name: /Check for Updates/i })).toHaveProperty(
      "disabled",
      true
    );
  });

  it("handles available update -> download progress -> verified install -> user-confirmed restart", async () => {
    const restartForUpdate = vi.fn().mockResolvedValue(undefined);
    const driver = makeDriver({
      restartForUpdate,
      checkForUpdate: vi.fn().mockResolvedValue({
        version: "1.1.0",
        currentVersion: "1.0.0",
        date: "2026-12-10",
        body: "- Improved sidebar alignment\n- Added macOS auto-updater",
        downloadAndInstall: vi.fn().mockImplementation(async (onEvent) => {
          onEvent?.({ event: "Started", contentLength: 10_000_000 });
          onEvent?.({ event: "Progress", chunkLength: 5_000_000 });
          onEvent?.({ event: "Finished" });
        }),
      }),
    });

    render(
      <UpdaterProvider driver={driver} disableAutoCheck>
        <UpdateApplicationSection />
      </UpdaterProvider>
    );

    fireEvent.click(screen.getByRole("button", { name: /Check for Updates/i }));

    await waitFor(() => {
      expect(screen.getByText(/Version v1\.1\.0 is available/i)).toBeTruthy();
    });
    expect(screen.getByText(/Improved sidebar alignment/i)).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: /Download & Install/i }));

    await waitFor(() => {
      expect(screen.getByText(/Update v1\.1\.0 verified and ready to install/i)).toBeTruthy();
    });
    // Must not force-restart without user confirmation
    expect(restartForUpdate).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: /Restart to Apply Update/i }));
    fireEvent.click(screen.getByRole("button", { name: /Restart Now/i }));

    await waitFor(() => {
      expect(restartForUpdate).toHaveBeenCalledTimes(1);
    });
  });

  it("blocks installation and reports error on invalid cryptographic signature", async () => {
    const driver = makeDriver({
      checkForUpdate: vi.fn().mockResolvedValue({
        version: "1.1.0",
        currentVersion: "1.0.0",
        downloadAndInstall: vi
          .fn()
          .mockRejectedValue(new Error("minisign signature verification failed")),
      }),
    });

    render(
      <UpdaterProvider driver={driver} disableAutoCheck>
        <UpdateApplicationSection />
      </UpdaterProvider>
    );

    fireEvent.click(screen.getByRole("button", { name: /Check for Updates/i }));
    await waitFor(() => expect(screen.getByText(/Version v1\.1\.0/i)).toBeTruthy());

    fireEvent.click(screen.getByRole("button", { name: /Download & Install/i }));
    await waitFor(() => {
      expect(screen.getByText("Signature Verification Failed")).toBeTruthy();
    });
    expect(screen.getByText(/Installation was blocked for your security/i)).toBeTruthy();
  });

  it("handles interrupted download gracefully while preserving existing installation", async () => {
    const driver = makeDriver({
      checkForUpdate: vi.fn().mockResolvedValue({
        version: "1.1.0",
        currentVersion: "1.0.0",
        downloadAndInstall: vi.fn().mockImplementation(async (onEvent) => {
          onEvent?.({ event: "Started", contentLength: 10_000_000 });
          onEvent?.({ event: "Progress", chunkLength: 2_000_000 });
          throw new Error("connection reset: unexpected EOF");
        }),
      }),
    });

    render(
      <UpdaterProvider driver={driver} disableAutoCheck>
        <UpdateApplicationSection />
      </UpdaterProvider>
    );

    fireEvent.click(screen.getByRole("button", { name: /Check for Updates/i }));
    await waitFor(() => expect(screen.getByText(/Version v1\.1\.0/i)).toBeTruthy());

    fireEvent.click(screen.getByRole("button", { name: /Download & Install/i }));
    await waitFor(() => {
      expect(screen.getByText("Download Interrupted")).toBeTruthy();
    });
    expect(screen.getByText(/existing installation and data are untouched/i)).toBeTruthy();
  });

  it("handles installation failure safely after download finishes", async () => {
    const driver = makeDriver({
      checkForUpdate: vi.fn().mockResolvedValue({
        version: "1.1.0",
        currentVersion: "1.0.0",
        downloadAndInstall: vi.fn().mockImplementation(async (onEvent) => {
          onEvent?.({ event: "Started", contentLength: 10_000_000 });
          onEvent?.({ event: "Finished" });
          throw new Error("failed to replace application bundle");
        }),
      }),
    });

    render(
      <UpdaterProvider driver={driver} disableAutoCheck>
        <UpdateApplicationSection />
      </UpdaterProvider>
    );

    fireEvent.click(screen.getByRole("button", { name: /Check for Updates/i }));
    await waitFor(() => expect(screen.getByText(/Version v1\.1\.0/i)).toBeTruthy());

    fireEvent.click(screen.getByRole("button", { name: /Download & Install/i }));
    await waitFor(() => {
      expect(screen.getByText("Installation Failed")).toBeTruthy();
    });
    expect(screen.getByText(/existing application and local data remain intact/i)).toBeTruthy();
  });

  it("handles offline mode gracefully without blocking the app", async () => {
    const driver = makeDriver({
      isOnline: () => false,
    });

    render(
      <UpdaterProvider driver={driver} disableAutoCheck>
        <UpdateApplicationSection />
      </UpdaterProvider>
    );

    fireEvent.click(screen.getByRole("button", { name: /Check for Updates/i }));
    await waitFor(() => {
      expect(screen.getByText("Offline")).toBeTruthy();
    });
    expect(screen.getByText(/appear to be offline/i)).toBeTruthy();
  });
});
