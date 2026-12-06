import { invoke } from "@tauri-apps/api/core";

export interface UpdaterConfigStatus {
  configured: boolean;
  currentVersion: string;
  endpoint: string | null;
  reason: string | null;
}

export interface UpdateDownloadEvent {
  event: "Started" | "Progress" | "Finished";
  contentLength?: number;
  chunkLength?: number;
}

export interface UpdateHandle {
  version: string;
  currentVersion: string;
  date?: string;
  body?: string;
  downloadAndInstall: (onEvent?: (ev: UpdateDownloadEvent) => void) => Promise<void>;
}

export type UpdaterErrorKind =
  | "offline"
  | "invalid_signature"
  | "interrupted_download"
  | "install_failed"
  | "check_failed";

export interface UpdaterDriver {
  isTauriRuntime: () => boolean;
  isOnline: () => boolean;
  getConfigStatus: () => Promise<UpdaterConfigStatus>;
  checkForUpdate: () => Promise<UpdateHandle | null>;
  restartForUpdate: () => Promise<void>;
}

export function classifyUpdaterError(
  err: unknown,
  stage: "check" | "download" | "install"
): { kind: UpdaterErrorKind; message: string } {
  const raw = err instanceof Error ? err.message : String(err ?? "Unknown updater error");
  const lower = raw.toLowerCase();

  if (
    lower.includes("signature") ||
    lower.includes("minisign") ||
    lower.includes("pubkey") ||
    lower.includes("verify") ||
    lower.includes("invalid key")
  ) {
    return {
      kind: "invalid_signature",
      message:
        "Update signature verification failed. Installation was blocked for your security.",
    };
  }

  if (
    lower.includes("offline") ||
    lower.includes("dns") ||
    lower.includes("failed to fetch") ||
    lower.includes("connection refused") ||
    lower.includes("network unreachable") ||
    lower.includes("error sending request")
  ) {
    return {
      kind: "offline",
      message:
        "Unable to reach the update server. You can continue working offline and check again later.",
    };
  }

  if (
    stage === "download" ||
    lower.includes("interrupted") ||
    lower.includes("timed out") ||
    lower.includes("timeout") ||
    lower.includes("unexpected eof") ||
    lower.includes("aborted") ||
    lower.includes("connection reset")
  ) {
    return {
      kind: "interrupted_download",
      message: `Update download was interrupted (${raw}). Your existing installation and data are untouched.`,
    };
  }

  if (stage === "install") {
    return {
      kind: "install_failed",
      message: `Could not install the update (${raw}). Your existing application and local data remain intact.`,
    };
  }

  return {
    kind: "check_failed",
    message: `Update check failed: ${raw}`,
  };
}

export function createDefaultUpdaterDriver(): UpdaterDriver {
  const isTauriRuntime = () =>
    typeof window !== "undefined" &&
    ("__TAURI_INTERNALS__" in window || "__TAURI__" in window);

  return {
    isTauriRuntime,
    isOnline: () => (typeof navigator === "undefined" ? true : navigator.onLine !== false),
    async getConfigStatus() {
      if (!isTauriRuntime()) {
        return {
          configured: false,
          currentVersion: "1.0.0",
          endpoint: null,
          reason:
            "Automatic updates are only available inside the packaged macOS desktop application.",
        };
      }
      return invoke<UpdaterConfigStatus>("get_updater_config_status");
    },
    async checkForUpdate() {
      const { check } = await import("@tauri-apps/plugin-updater");
      const update = await check();
      if (!update) return null;
      return {
        version: update.version,
        currentVersion: update.currentVersion,
        date: update.date,
        body: update.body,
        async downloadAndInstall(onEvent) {
          await update.downloadAndInstall((ev) => {
            if (!onEvent) return;
            if (ev.event === "Started") {
              onEvent({ event: "Started", contentLength: ev.data.contentLength });
            } else if (ev.event === "Progress") {
              onEvent({ event: "Progress", chunkLength: ev.data.chunkLength });
            } else if (ev.event === "Finished") {
              onEvent({ event: "Finished" });
            }
          });
        },
      };
    },
    async restartForUpdate() {
      await invoke("restart_for_update");
    },
  };
}
