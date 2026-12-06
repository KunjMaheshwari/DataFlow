import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import {
  classifyUpdaterError,
  createDefaultUpdaterDriver,
  type UpdateHandle,
  type UpdaterConfigStatus,
  type UpdaterDriver,
  type UpdaterErrorKind,
} from "@/lib/tauri/updater";

export type UpdaterPhase =
  | "idle"
  | "checking"
  | "available"
  | "downloading"
  | "installing"
  | "ready_to_restart"
  | "up_to_date"
  | "unavailable"
  | "error";

export interface UpdaterProgress {
  downloadedBytes: number;
  totalBytes: number | null;
  percent: number | null;
}

export interface AvailableUpdateInfo {
  version: string;
  date?: string;
  notes?: string;
}

export interface UpdaterContextValue {
  phase: UpdaterPhase;
  currentVersion: string;
  configStatus: UpdaterConfigStatus | null;
  availableUpdate: AvailableUpdateInfo | null;
  progress: UpdaterProgress;
  lastCheckedAt: string | null;
  errorKind: UpdaterErrorKind | null;
  errorMessage: string | null;
  checkForUpdates: (options?: { manual?: boolean }) => Promise<void>;
  downloadAndInstall: () => Promise<void>;
  restartToApplyUpdate: () => Promise<void>;
}

const PERIODIC_CHECK_MS = 4 * 60 * 60 * 1000; // 4 hours
const STARTUP_CHECK_DELAY_MS = 5000;

const UpdaterContext = createContext<UpdaterContextValue | null>(null);

const DEFAULT_CONTEXT: UpdaterContextValue = {
  phase: "unavailable",
  currentVersion: "1.0.0",
  configStatus: {
    configured: false,
    currentVersion: "1.0.0",
    endpoint: null,
    reason: "Automatic updates are not configured in this environment.",
  },
  availableUpdate: null,
  progress: { downloadedBytes: 0, totalBytes: null, percent: null },
  lastCheckedAt: null,
  errorKind: null,
  errorMessage: null,
  checkForUpdates: async () => {},
  downloadAndInstall: async () => {},
  restartToApplyUpdate: async () => {},
};

export interface UpdaterProviderProps {
  children: ReactNode;
  driver?: UpdaterDriver;
  disableAutoCheck?: boolean;
  onUpdateAvailable?: (info: AvailableUpdateInfo) => void;
  onUpdateReadyToRestart?: (info: AvailableUpdateInfo) => void;
}

export function UpdaterProvider({
  children,
  driver: injectedDriver,
  disableAutoCheck = false,
  onUpdateAvailable,
  onUpdateReadyToRestart,
}: UpdaterProviderProps) {
  const driverRef = useRef<UpdaterDriver>(injectedDriver ?? createDefaultUpdaterDriver());
  const pendingHandleRef = useRef<UpdateHandle | null>(null);
  const busyRef = useRef(false);

  const [phase, setPhase] = useState<UpdaterPhase>("idle");
  const [configStatus, setConfigStatus] = useState<UpdaterConfigStatus | null>(null);
  const [availableUpdate, setAvailableUpdate] = useState<AvailableUpdateInfo | null>(null);
  const [progress, setProgress] = useState<UpdaterProgress>({
    downloadedBytes: 0,
    totalBytes: null,
    percent: null,
  });
  const [lastCheckedAt, setLastCheckedAt] = useState<string | null>(null);
  const [errorKind, setErrorKind] = useState<UpdaterErrorKind | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const checkForUpdates = useCallback(
    async (options?: { manual?: boolean }) => {
      if (busyRef.current) return;
      const driver = driverRef.current;

      busyRef.current = true;
      setErrorKind(null);
      setErrorMessage(null);

      try {
        const status = await driver.getConfigStatus();
        setConfigStatus(status);

        if (!status.configured) {
          setPhase("unavailable");
          return;
        }

        if (!driver.isOnline()) {
          if (options?.manual) {
            setPhase("error");
            setErrorKind("offline");
            setErrorMessage(
              "You appear to be offline. Connect to the internet to check for updates."
            );
          }
          return;
        }

        setPhase("checking");
        const handle = await driver.checkForUpdate();
        setLastCheckedAt(new Date().toISOString());

        if (handle) {
          pendingHandleRef.current = handle;
          const info: AvailableUpdateInfo = {
            version: handle.version,
            date: handle.date,
            notes: handle.body,
          };
          setAvailableUpdate(info);
          setPhase("available");
          onUpdateAvailable?.(info);
        } else {
          pendingHandleRef.current = null;
          setAvailableUpdate(null);
          setPhase("up_to_date");
        }
      } catch (err) {
        const classified = classifyUpdaterError(err, "check");
        setErrorKind(classified.kind);
        setErrorMessage(classified.message);
        setPhase("error");
      } finally {
        busyRef.current = false;
      }
    },
    [onUpdateAvailable]
  );

  const downloadAndInstall = useCallback(async () => {
    const handle = pendingHandleRef.current;
    if (!handle || busyRef.current) return;

    const driver = driverRef.current;
    if (!driver.isOnline()) {
      setErrorKind("offline");
      setErrorMessage(
        "You appear to be offline. Reconnect to download and install the update."
      );
      setPhase("error");
      return;
    }

    busyRef.current = true;
    setErrorKind(null);
    setErrorMessage(null);
    setPhase("downloading");
    setProgress({ downloadedBytes: 0, totalBytes: null, percent: 0 });

    let downloaded = 0;
    let total: number | null = null;
    let stage: "download" | "install" = "download";

    try {
      await handle.downloadAndInstall((ev) => {
        if (ev.event === "Started") {
          total = ev.contentLength ?? null;
          downloaded = 0;
          setProgress({ downloadedBytes: 0, totalBytes: total, percent: total ? 0 : null });
        } else if (ev.event === "Progress") {
          downloaded += ev.chunkLength ?? 0;
          const percent =
            total && total > 0 ? Math.min(100, Math.round((downloaded / total) * 100)) : null;
          setProgress({ downloadedBytes: downloaded, totalBytes: total, percent });
        } else if (ev.event === "Finished") {
          stage = "install";
          setPhase("installing");
          setProgress({
            downloadedBytes: total ?? downloaded,
            totalBytes: total ?? downloaded,
            percent: 100,
          });
        }
      });

      setPhase("ready_to_restart");
      if (availableUpdate) {
        onUpdateReadyToRestart?.(availableUpdate);
      }
    } catch (err) {
      const classified = classifyUpdaterError(err, stage);
      setErrorKind(classified.kind);
      setErrorMessage(classified.message);
      setPhase("error");
    } finally {
      busyRef.current = false;
    }
  }, [availableUpdate, onUpdateReadyToRestart]);

  const restartToApplyUpdate = useCallback(async () => {
    try {
      await driverRef.current.restartForUpdate();
    } catch (err) {
      const classified = classifyUpdaterError(err, "install");
      setErrorKind(classified.kind);
      setErrorMessage(classified.message);
      setPhase("error");
    }
  }, []);

  // Load initial config status + schedule non-blocking startup & periodic update checks
  useEffect(() => {
    let active = true;
    void driverRef.current
      .getConfigStatus()
      .then((status) => {
        if (!active) return;
        setConfigStatus(status);
        if (!status.configured) {
          setPhase("unavailable");
        }
      })
      .catch(() => {
        if (active) setPhase("unavailable");
      });

    if (disableAutoCheck) {
      return () => {
        active = false;
      };
    }

    const startupTimer = window.setTimeout(() => {
      if (active) {
        void checkForUpdates({ manual: false });
      }
    }, STARTUP_CHECK_DELAY_MS);

    const periodicTimer = window.setInterval(() => {
      if (active) {
        void checkForUpdates({ manual: false });
      }
    }, PERIODIC_CHECK_MS);

    return () => {
      active = false;
      window.clearTimeout(startupTimer);
      window.clearInterval(periodicTimer);
    };
  }, [checkForUpdates, disableAutoCheck]);

  const value = useMemo<UpdaterContextValue>(
    () => ({
      phase,
      currentVersion: configStatus?.currentVersion ?? "1.0.0",
      configStatus,
      availableUpdate,
      progress,
      lastCheckedAt,
      errorKind,
      errorMessage,
      checkForUpdates,
      downloadAndInstall,
      restartToApplyUpdate,
    }),
    [
      phase,
      configStatus,
      availableUpdate,
      progress,
      lastCheckedAt,
      errorKind,
      errorMessage,
      checkForUpdates,
      downloadAndInstall,
      restartToApplyUpdate,
    ]
  );

  return <UpdaterContext.Provider value={value}>{children}</UpdaterContext.Provider>;
}

export function useUpdater(): UpdaterContextValue {
  return useContext(UpdaterContext) ?? DEFAULT_CONTEXT;
}
