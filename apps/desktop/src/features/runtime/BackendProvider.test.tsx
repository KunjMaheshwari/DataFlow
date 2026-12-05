import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import type { SystemApiClient } from "@/lib/api/client";
import type {
  BackendConnectionInfo,
  BackendEventHandlers,
  BackendTransport,
} from "@/lib/tauri/backend";

afterEach(() => {
  cleanup();
});

function createMockClient(healthy = true): SystemApiClient {
  return {
    getHealth: vi.fn(async () => {
      if (!healthy) {
        throw new Error("Health check failed");
      }
      return {
        status: "UP" as const,
        version: "0.1.0",
        dbSchemaVersion: "1",
        uptimeMs: 420,
      };
    }),
    getDiagnostics: vi.fn(async () => ({
      dataDir: "/tmp/dayflow-test",
      dbSizeBytes: 32768,
      vaultSizeBytes: 0,
      tesseractAvailable: false,
      tesseractVersion: null,
      ollamaEnabled: false,
      ollamaReachable: false,
    })),
  };
}

describe("Phase 1 Frontend Runtime Connection Manager", () => {
  it("shows starting state, verifies backend health, then renders operational shell", async () => {
    let handlers: BackendEventHandlers = {};
    let currentConn: BackendConnectionInfo = {
      baseUrl: null,
      token: null,
      status: "starting",
      restartCount: 0,
      error: null,
    };

    const transport: BackendTransport = {
      isDesktopRuntime: () => true,
      getConnection: vi.fn(async () => currentConn),
      restart: vi.fn(async () => currentConn),
      subscribe: vi.fn(async (h) => {
        handlers = h;
        return () => {};
      }),
    };

    const mockClient = createMockClient(true);
    const clientFactory = vi.fn(() => mockClient);

    render(<App transport={transport} clientFactory={clientFactory} />);

    // Initially displays startup screen and does NOT render operational shell
    expect(screen.getByText(/Starting local engine/i)).toBeTruthy();
    expect(screen.queryByText(/Local-First Runtime Ready/i)).toBeNull();

    // Backend transitions to READY on an ephemeral port
    currentConn = {
      baseUrl: "http://127.0.0.1:54321",
      token: "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
      status: "ready",
      restartCount: 0,
      error: null,
    };

    await act(async () => {
      handlers.onReady?.();
    });

    await waitFor(() => {
      expect(screen.getByText(/Local-First Runtime Ready/i)).toBeTruthy();
    });
    expect(clientFactory).toHaveBeenCalledWith(
      "http://127.0.0.1:54321",
      "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    );
    expect(screen.getByText("v1")).toBeTruthy();
    // Session token must NEVER appear in the rendered UI
    expect(screen.queryByText(/0123456789abcdef/)).toBeNull();
  });

  it("handles backend crash (disconnected state) and recovers on backend:ready", async () => {
    let handlers: BackendEventHandlers = {};
    const readyConn: BackendConnectionInfo = {
      baseUrl: "http://127.0.0.1:55555",
      token: "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
      status: "ready",
      restartCount: 0,
      error: null,
    };

    const transport: BackendTransport = {
      isDesktopRuntime: () => true,
      getConnection: vi.fn(async () => readyConn),
      restart: vi.fn(async () => readyConn),
      subscribe: vi.fn(async (h) => {
        handlers = h;
        return () => {};
      }),
    };

    render(<App transport={transport} clientFactory={() => createMockClient(true)} />);

    await waitFor(() => {
      expect(screen.getByText(/Local-First Runtime Ready/i)).toBeTruthy();
    });

    // Simulate backend crash event from Tauri supervisor
    await act(async () => {
      handlers.onCrashed?.({ attempt: 1, maxAttempts: 3 });
    });

    expect(screen.getByText(/Local backend disconnected/i)).toBeTruthy();
    expect(screen.getByText(/attempt 1\/3/i)).toBeTruthy();

    // Simulate automatic recovery
    await act(async () => {
      handlers.onReady?.();
    });

    await waitFor(() => {
      expect(screen.getByText(/Local-First Runtime Ready/i)).toBeTruthy();
    });
  });

  it("shows failure state and supports manual restart", async () => {
    const failedConn: BackendConnectionInfo = {
      baseUrl: null,
      token: null,
      status: "failed",
      restartCount: 3,
      error: "Backend exceeded restart attempts.",
    };
    const recoveredConn: BackendConnectionInfo = {
      baseUrl: "http://127.0.0.1:56666",
      token: "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
      status: "ready",
      restartCount: 0,
      error: null,
    };

    const transport: BackendTransport = {
      isDesktopRuntime: () => true,
      getConnection: vi.fn(async () => failedConn),
      restart: vi.fn(async () => recoveredConn),
      subscribe: vi.fn(async () => () => {}),
    };

    render(<App transport={transport} clientFactory={() => createMockClient(true)} />);

    await waitFor(() => {
      expect(screen.getByText(/Local engine unavailable/i)).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: /Retry Startup/i }));

    await waitFor(() => {
      expect(screen.getByText(/Local-First Runtime Ready/i)).toBeTruthy();
    });
    expect(transport.restart).toHaveBeenCalledTimes(1);
  });

  it("refuses to hardcode backend port when launched outside Tauri desktop runtime", async () => {
    const transport: BackendTransport = {
      isDesktopRuntime: () => false,
      getConnection: vi.fn(),
      restart: vi.fn(),
      subscribe: vi.fn(async () => () => {}),
    };

    render(<App transport={transport} clientFactory={() => createMockClient(true)} />);

    await waitFor(() => {
      expect(screen.getByText(/Local engine unavailable/i)).toBeTruthy();
    });
    expect(transport.getConnection).not.toHaveBeenCalled();
  });
});
