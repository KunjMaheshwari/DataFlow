import { invoke } from "@tauri-apps/api/core";

export type NotificationPermissionState = "granted" | "denied" | "default" | "unsupported";

export interface NativeNotificationStatus {
  platform: string;
  nativeAvailable: boolean;
  permission: NotificationPermissionState;
}

export interface NativeNotificationResult {
  delivered: boolean;
  permission: NotificationPermissionState;
  fallbackReason?: string | null;
}

function isTauriRuntime(): boolean {
  return typeof window !== "undefined" && "__TAURI_INTERNALS__" in window;
}

export async function getNativeNotificationStatus(): Promise<NativeNotificationStatus> {
  if (!isTauriRuntime()) {
    return {
      platform: "web",
      nativeAvailable: false,
      permission: "unsupported",
    };
  }
  return invoke<NativeNotificationStatus>("get_notification_status");
}

export async function setNativeNotificationPermission(
  permission: NotificationPermissionState
): Promise<NativeNotificationStatus> {
  if (!isTauriRuntime()) {
    return {
      platform: "web",
      nativeAvailable: false,
      permission,
    };
  }
  return invoke<NativeNotificationStatus>("set_notification_permission", { permission });
}

export async function sendNativeDesktopNotification(
  title: string,
  body: string,
  sound: boolean
): Promise<NativeNotificationResult> {
  if (!isTauriRuntime()) {
    return {
      delivered: false,
      permission: "unsupported",
      fallbackReason: "Not running inside Tauri desktop shell.",
    };
  }
  return invoke<NativeNotificationResult>("send_native_notification", { title, body, sound });
}
