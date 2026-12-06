import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useRef,
  useState,
  type ReactNode,
} from "react";
import {
  createSystemApiClient,
  type DiagnosticsResponse,
  type HealthResponse,
  type SystemApiClient,
} from "@/lib/api/client";
import {
  tauriBackendTransport,
  type BackendConnectionInfo,
  type BackendTransport,
} from "@/lib/tauri/backend";

export type RuntimePhase = "starting" | "verifying" | "ready" | "disconnected" | "failed";

export interface BackendRuntimeState {
  phase: RuntimePhase;
  health: HealthResponse | null;
  diagnostics: DiagnosticsResponse | null;
  apiClient: SystemApiClient | null;
  restartAttempt: number;
  errorMessage: string | null;
  refreshDiagnostics: () => Promise<void>;
  restart: () => Promise<void>;
}

const BackendRuntimeContext = createContext<BackendRuntimeState | null>(null);

interface BackendProviderProps {
  children: ReactNode;
  transport?: BackendTransport;
  clientFactory?: (baseUrl: string, token: string) => SystemApiClient;
  pollIntervalMs?: number;
}

export function BackendProvider({
  children,
  transport = tauriBackendTransport,
  clientFactory = createSystemApiClient,
  pollIntervalMs = 400,
}: BackendProviderProps) {
  const [phase, setPhase] = useState<RuntimePhase>("starting");
  const [health, setHealth] = useState<HealthResponse | null>(null);
  const [diagnostics, setDiagnostics] = useState<DiagnosticsResponse | null>(null);
  const [apiClient, setApiClient] = useState<SystemApiClient | null>(null);
  const [restartAttempt, setRestartAttempt] = useState<number>(0);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const mountedRef = useRef(true);

  const verifyConnection = useCallback(
    async (info: BackendConnectionInfo) => {
      if (!info.baseUrl || !info.token) {
        return false;
      }
      if (mountedRef.current) {
        setPhase("verifying");
      }
      try {
        const client = clientFactory(info.baseUrl, info.token);
        const [healthRes, diagRes] = await Promise.all([
          client.getHealth(),
          client.getDiagnostics(),
        ]);
        if (!mountedRef.current) return true;
        if (healthRes.status !== "UP") {
          setPhase("disconnected");
          setErrorMessage("Local backend reported non-UP health status.");
          return false;
        }
        setHealth(healthRes);
        setDiagnostics(diagRes);
        setApiClient(client);
        setErrorMessage(null);
        setRestartAttempt(info.restartCount);
        setPhase("ready");
        return true;
      } catch (err) {
        if (!mountedRef.current) return false;
        setPhase("disconnected");
        setErrorMessage(
          err instanceof Error ? err.message : "Unable to verify local backend health."
        );
        return false;
      }
    },
    [clientFactory]
  );

  const syncFromSupervisor = useCallback(async () => {
    if (!transport.isDesktopRuntime()) {
      if (mountedRef.current) {
        setPhase("failed");
        setErrorMessage(
          "Kunj’s Productivity App must be launched inside the Tauri desktop runtime (no hardcoded backend port)."
        );
      }
      return true;
    }

    try {
      const info = await transport.getConnection();
      if (!mountedRef.current) return true;

      setRestartAttempt(info.restartCount);

      if (info.status === "ready" && info.baseUrl && info.token) {
        return await verifyConnection(info);
      }
      if (info.status === "failed") {
        setPhase("failed");
        setErrorMessage(info.error ?? "Local backend failed to start.");
        return true;
      }
      if (info.status === "crashed" || info.status === "restarting") {
        setPhase("disconnected");
        setErrorMessage("Local backend disconnected. Attempting automatic recovery...");
        return false;
      }
      setPhase("starting");
      return false;
    } catch (err) {
      if (!mountedRef.current) return true;
      setPhase("failed");
      setErrorMessage(
        err instanceof Error ? err.message : "Failed to query Tauri backend supervisor."
      );
      return true;
    }
  }, [transport, verifyConnection]);

  const refreshDiagnostics = useCallback(async () => {
    if (!apiClient) return;
    try {
      const diag = await apiClient.getDiagnostics();
      if (mountedRef.current) {
        setDiagnostics(diag);
      }
    } catch {
      // Preserve last known diagnostics on transient error
    }
  }, [apiClient]);

  const restart = useCallback(async () => {
    if (!transport.isDesktopRuntime()) return;
    setPhase("starting");
    setErrorMessage(null);
    setHealth(null);
    try {
      const info = await transport.restart();
      if (mountedRef.current) {
        await verifyConnection(info);
      }
    } catch (err) {
      if (mountedRef.current) {
        setPhase("failed");
        setErrorMessage(
          err instanceof Error ? err.message : "Manual backend restart failed."
        );
      }
    }
  }, [transport, verifyConnection]);

  useEffect(() => {
    mountedRef.current = true;
    let unlisten: (() => void) | undefined;
    let pollTimer: ReturnType<typeof setInterval> | undefined;

    const init = async () => {
      unlisten = await transport.subscribe({
        onReady: () => {
          void syncFromSupervisor();
        },
        onCrashed: (payload) => {
          if (!mountedRef.current) return;
          setHealth(null);
          setRestartAttempt(payload.attempt);
          setPhase("disconnected");
          setErrorMessage(
            `Local backend stopped unexpectedly. Recovering (attempt ${payload.attempt}/${payload.maxAttempts})...`
          );
        },
        onFailed: (payload) => {
          if (!mountedRef.current) return;
          setHealth(null);
          setPhase("failed");
          setErrorMessage(payload.error);
        },
      });

      const done = await syncFromSupervisor();
      if (!done && mountedRef.current) {
        pollTimer = setInterval(() => {
          void syncFromSupervisor().then((finished) => {
            if (finished && pollTimer) {
              clearInterval(pollTimer);
              pollTimer = undefined;
            }
          });
        }, pollIntervalMs);
      }
    };

    void init();

    return () => {
      mountedRef.current = false;
      if (pollTimer) clearInterval(pollTimer);
      unlisten?.();
    };
  }, [pollIntervalMs, syncFromSupervisor, transport]);

  return (
    <BackendRuntimeContext.Provider
      value={{
        phase,
        health,
        diagnostics,
        apiClient,
        restartAttempt,
        errorMessage,
        refreshDiagnostics,
        restart,
      }}
    >
      {children}
    </BackendRuntimeContext.Provider>
  );
}

export function useBackendRuntime(): BackendRuntimeState {
  const ctx = useContext(BackendRuntimeContext);
  if (!ctx) {
    throw new Error("useBackendRuntime must be used within a BackendProvider");
  }
  return ctx;
}
