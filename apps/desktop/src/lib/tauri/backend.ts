import { invoke } from "@tauri-apps/api/core";
import { listen, type UnlistenFn } from "@tauri-apps/api/event";

export type SupervisorStatus =
  | "starting"
  | "ready"
  | "restarting"
  | "crashed"
  | "failed"
  | "stopped";

export interface BackendConnectionInfo {
  baseUrl: string | null;
  token: string | null;
  status: SupervisorStatus;
  restartCount: number;
  error: string | null;
}

export interface BackendEventHandlers {
  onReady?: () => void;
  onCrashed?: (payload: { attempt: number; maxAttempts: number }) => void;
  onFailed?: (payload: { error: string }) => void;
}

export interface BackendTransport {
  isDesktopRuntime(): boolean;
  getConnection(): Promise<BackendConnectionInfo>;
  restart(): Promise<BackendConnectionInfo>;
  subscribe(handlers: BackendEventHandlers): Promise<() => void>;
}

export function isTauriRuntime(): boolean {
  return typeof window !== "undefined" && "__TAURI_INTERNALS__" in window;
}

export const tauriBackendTransport: BackendTransport = {
  isDesktopRuntime: isTauriRuntime,

  async getConnection(): Promise<BackendConnectionInfo> {
    return invoke<BackendConnectionInfo>("get_backend_connection");
  },

  async restart(): Promise<BackendConnectionInfo> {
    return invoke<BackendConnectionInfo>("restart_backend");
  },

  async subscribe(handlers: BackendEventHandlers): Promise<() => void> {
    if (!isTauriRuntime()) {
      return () => {};
    }
    const unlisteners: UnlistenFn[] = [];

    if (handlers.onReady) {
      unlisteners.push(await listen("backend:ready", () => handlers.onReady?.()));
    }
    if (handlers.onCrashed) {
      unlisteners.push(
        await listen<{ attempt: number; maxAttempts: number }>("backend:crashed", (ev) =>
          handlers.onCrashed?.(ev.payload)
        )
      );
    }
    if (handlers.onFailed) {
      unlisteners.push(
        await listen<{ error: string }>("backend:failed", (ev) =>
          handlers.onFailed?.(ev.payload)
        )
      );
    }

    return () => {
      for (const unlisten of unlisteners) {
        unlisten();
      }
    };
  },
};
