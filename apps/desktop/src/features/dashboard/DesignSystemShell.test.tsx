import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import type { SystemApiClient } from "@/lib/api/client";
import type { BackendConnectionInfo, BackendTransport } from "@/lib/tauri/backend";

afterEach(() => {
  cleanup();
  window.localStorage.clear();
  document.documentElement.removeAttribute("data-theme");
  document.documentElement.classList.remove("dark");
});

function createReadyAppProps() {
  const readyConn: BackendConnectionInfo = {
    baseUrl: "http://127.0.0.1:59123",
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
      dbSchemaVersion: "1",
      uptimeMs: 1200,
    })),
    getDiagnostics: vi.fn(async () => ({
      dataDir: "/Users/test/Library/Application Support/DayFlowZero",
      dbSizeBytes: 65536,
      vaultSizeBytes: 0,
      tesseractAvailable: false,
      tesseractVersion: null,
      ollamaEnabled: false,
      ollamaReachable: false,
    })),
  };

  return { transport, clientFactory: () => client };
}

describe("Phase 2 Design System & Desktop Application UI", () => {
  it("renders Home Dashboard with overview metrics, focus list, schedule, and weekly chart", async () => {
    const props = createReadyAppProps();
    render(<App {...props} />);

    await waitFor(() => {
      expect(screen.getByText("Today's Tasks")).toBeTruthy();
    });
    expect(screen.getByText("Today's Focus")).toBeTruthy();
    expect(screen.getByText("Upcoming Schedule")).toBeTruthy();
    expect(screen.getByText("Productivity Overview")).toBeTruthy();
    expect(screen.getByText("Preview Data")).toBeTruthy();
    expect(screen.getByText("Local Engine Ready")).toBeTruthy();
  });

  it("navigates across all sidebar destinations and renders module preview & settings", async () => {
    const props = createReadyAppProps();
    render(<App {...props} />);

    await waitFor(() => {
      expect(screen.getByText("Today's Focus")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: /^Inbox/i }));
    expect(screen.getByText(/Inbox module is planned for Phase 3/i)).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: /^Documents/i }));
    expect(screen.getByText(/Documents module is planned for Phase 9–10/i)).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: /^Settings$/i }));
    expect(screen.getByRole("button", { name: /^Profile$/i })).toBeTruthy();
    expect(screen.getByRole("button", { name: /^Data & Storage$/i })).toBeTruthy();
  });

  it("collapses and expands the sidebar and persists preference", async () => {
    const props = createReadyAppProps();
    render(<App {...props} />);

    await waitFor(() => {
      expect(screen.getByRole("button", { name: "Collapse sidebar" })).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: "Collapse sidebar" }));
    expect(window.localStorage.getItem("dayflow.sidebar.collapsed")).toBe("true");
    expect(screen.getByRole("button", { name: "Expand sidebar" })).toBeTruthy();

    // Keyboard shortcut Cmd/Ctrl+\ toggles back to expanded
    fireEvent.keyDown(window, { key: "\\", metaKey: true });
    expect(window.localStorage.getItem("dayflow.sidebar.collapsed")).toBe("false");
    expect(screen.getByRole("button", { name: "Collapse sidebar" })).toBeTruthy();
  });

  it("switches themes (light/dark) and persists preference across remounts", async () => {
    const props = createReadyAppProps();
    const { unmount } = render(<App {...props} />);

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /^Settings$/i })).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: /^Settings$/i }));
    fireEvent.click(screen.getByRole("button", { name: /^Appearance$/i }));
    fireEvent.click(screen.getByRole("radio", { name: /Dark/i }));
    fireEvent.click(screen.getByRole("button", { name: /Save Changes/i }));

    await waitFor(() => {
      expect(document.documentElement.getAttribute("data-theme")).toBe("dark");
    });
    expect(window.localStorage.getItem("dayflow.theme.preference")).toBe("dark");

    unmount();

    render(<App {...props} />);
    await waitFor(() => {
      expect(document.documentElement.getAttribute("data-theme")).toBe("dark");
    });
  });

  it("opens Global Search via Cmd/Ctrl+K, shows empty state on unmatched query, and closes on Escape", async () => {
    const props = createReadyAppProps();
    render(<App {...props} />);

    await waitFor(() => {
      expect(screen.getByText("Today's Focus")).toBeTruthy();
    });

    fireEvent.keyDown(window, { key: "k", metaKey: true });
    const searchBox = await screen.findByLabelText("Search workspace");
    expect(searchBox).toBeTruthy();

    fireEvent.change(searchBox, { target: { value: "zzzz-no-such-item" } });
    await waitFor(() => {
      expect(screen.getByText(/No results for "zzzz-no-such-item"/i)).toBeTruthy();
    });

    fireEvent.keyDown(document, { key: "Escape" });
    await waitFor(() => {
      expect(screen.queryByRole("dialog")).toBeNull();
    });
  });

  it("opens Quick Capture via Cmd/Ctrl+J, submits mock capture with toast, and closes", async () => {
    const props = createReadyAppProps();
    render(<App {...props} />);

    await waitFor(() => {
      expect(screen.getByText("Today's Focus")).toBeTruthy();
    });

    fireEvent.keyDown(window, { key: "j", metaKey: true });
    const textarea = await screen.findByLabelText(/What do you want to remember/i);
    fireEvent.change(textarea, { target: { value: "Call plumber tomorrow morning" } });
    fireEvent.click(screen.getByRole("button", { name: "Capture Item" }));

    await waitFor(() => {
      expect(screen.queryByRole("dialog")).toBeNull();
    });
    expect(screen.getByText(/Captured \(task preview\)/i)).toBeTruthy();
  });
});
