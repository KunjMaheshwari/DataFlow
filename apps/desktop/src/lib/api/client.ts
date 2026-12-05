export interface HealthResponse {
  status: "UP";
  version: string;
  dbSchemaVersion: string;
  uptimeMs: number;
}

export interface DiagnosticsResponse {
  dataDir: string;
  dbPath?: string;
  dbSizeBytes: number;
  vaultSizeBytes: number;
  backupSizeBytes?: number;
  tesseractAvailable: boolean;
  tesseractVersion: string | null;
  ollamaEnabled: boolean;
  ollamaReachable: boolean;
}

export interface LocalProfile {
  id: string;
  displayName: string;
  email: string | null;
  hasAvatar: boolean;
  avatarMimeType: string | null;
  preferredLanguage: string;
  timezone: string;
  createdAt: string;
  updatedAt: string;
}

export interface ProfilePatch {
  displayName?: string;
  email?: string | null;
  preferredLanguage?: string;
  timezone?: string;
}

export type AccentColor = "cobalt" | "emerald" | "violet" | "amber" | "rose" | "slate";
export type DensityMode = "comfortable" | "compact";
export type SettingsCategory =
  | "appearance"
  | "regional"
  | "general"
  | "notifications"
  | "productivity";

export interface AppearanceSettings {
  theme: "light" | "dark" | "system";
  accentColor: AccentColor;
  density: DensityMode;
  sidebarCollapsed: boolean;
}

export interface RegionalSettings {
  timezone: string;
  dateFormat: "YYYY-MM-DD" | "MM/DD/YYYY" | "DD/MM/YYYY" | "MMM D, YYYY";
  timeFormat: "12h" | "24h";
  firstDayOfWeek: "monday" | "sunday" | "saturday";
  language: string;
}

export interface GeneralSettings {
  confirmBeforeDelete: boolean;
  showOnboarding: boolean;
  defaultLandingPage: "home" | "inbox" | "tasks" | "commitments" | "calendar" | "planner";
}

export interface NotificationSettings {
  enabled: boolean;
  soundEnabled: boolean;
  reminderNotifications: boolean;
  upcomingCommitmentNotifications: boolean;
  defaultReminderLeadMinutes: number;
}

export interface ProductivitySettings {
  defaultTaskDurationMinutes: number;
  workingStartTime: string;
  workingEndTime: string;
  workingDays: string[];
  dailyPlanningDurationMinutes: number;
  defaultTaskPriority: "low" | "medium" | "high" | "urgent";
}

export interface ApplicationSettings {
  schemaVersion: number;
  appearance: AppearanceSettings;
  regional: RegionalSettings;
  general: GeneralSettings;
  notifications: NotificationSettings;
  productivity: ProductivitySettings;
}

export interface SettingsCategoryMap {
  appearance: AppearanceSettings;
  regional: RegionalSettings;
  general: GeneralSettings;
  notifications: NotificationSettings;
  productivity: ProductivitySettings;
}

export interface ResetSettingsResponse {
  resetScope: string;
  settings: ApplicationSettings;
}

export interface ApiErrorPayload {
  code: string;
  title: string;
  status: number;
  detail?: string;
  timestamp?: string;
  requestId?: string;
  errors?: Array<{ field: string; message: string }>;
}

export class BackendApiError extends Error {
  readonly code: string;
  readonly status: number;
  readonly fieldErrors?: Array<{ field: string; message: string }>;

  constructor(payload: ApiErrorPayload) {
    super(payload.detail ?? payload.title);
    this.name = "BackendApiError";
    this.code = payload.code;
    this.status = payload.status;
    this.fieldErrors = payload.errors;
  }
}

export interface SystemApiClient {
  getHealth(): Promise<HealthResponse>;
  getDiagnostics(): Promise<DiagnosticsResponse>;
  getProfile?(): Promise<LocalProfile>;
  patchProfile?(patch: ProfilePatch): Promise<LocalProfile>;
  uploadAvatar?(file: File): Promise<LocalProfile>;
  fetchAvatarBlobUrl?(): Promise<string | null>;
  removeAvatar?(): Promise<LocalProfile>;
  getSettings?(): Promise<ApplicationSettings>;
  patchSettingsCategory?<K extends SettingsCategory>(
    category: K,
    patch: Partial<SettingsCategoryMap[K]>
  ): Promise<SettingsCategoryMap[K]>;
  resetSettings?(category?: SettingsCategory): Promise<ResetSettingsResponse>;
}

export const DEFAULT_APPLICATION_SETTINGS: ApplicationSettings = {
  schemaVersion: 1,
  appearance: {
    theme: "system",
    accentColor: "cobalt",
    density: "comfortable",
    sidebarCollapsed: false,
  },
  regional: {
    timezone: "UTC",
    dateFormat: "MMM D, YYYY",
    timeFormat: "12h",
    firstDayOfWeek: "monday",
    language: "en",
  },
  general: {
    confirmBeforeDelete: true,
    showOnboarding: true,
    defaultLandingPage: "home",
  },
  notifications: {
    enabled: true,
    soundEnabled: true,
    reminderNotifications: true,
    upcomingCommitmentNotifications: true,
    defaultReminderLeadMinutes: 15,
  },
  productivity: {
    defaultTaskDurationMinutes: 30,
    workingStartTime: "09:00",
    workingEndTime: "17:00",
    workingDays: ["mon", "tue", "wed", "thu", "fri"],
    dailyPlanningDurationMinutes: 15,
    defaultTaskPriority: "medium",
  },
};

/**
 * Authenticated loopback HTTP/JSON client.
 * Never logs the session token and never places tokens in URL query parameters.
 */
export function createSystemApiClient(baseUrl: string, token: string): SystemApiClient {
  const normalizedBase = baseUrl.replace(/\/+$/, "");

  async function parseError(response: Response): Promise<BackendApiError> {
    let payload: ApiErrorPayload = {
      code: "HTTP_ERROR",
      title: `Request failed with status ${response.status}`,
      status: response.status,
    };
    try {
      payload = (await response.json()) as ApiErrorPayload;
    } catch {
      // Fallback
    }
    return new BackendApiError(payload);
  }

  async function requestJson<T>(path: string, init?: RequestInit): Promise<T> {
    const response = await fetch(`${normalizedBase}${path}`, {
      ...init,
      headers: {
        Accept: "application/json",
        "X-DayFlow-Token": token,
        ...(init?.body && !(init.body instanceof FormData)
          ? { "Content-Type": "application/json" }
          : {}),
        ...(init?.headers ?? {}),
      },
      credentials: "omit",
    });

    if (!response.ok) {
      throw await parseError(response);
    }

    return (await response.json()) as T;
  }

  return {
    getHealth: () => requestJson<HealthResponse>("/api/v1/system/health"),
    getDiagnostics: () => requestJson<DiagnosticsResponse>("/api/v1/system/diagnostics"),
    getProfile: () => requestJson<LocalProfile>("/api/v1/profile"),
    patchProfile: (patch) =>
      requestJson<LocalProfile>("/api/v1/profile", {
        method: "PATCH",
        body: JSON.stringify(patch),
      }),
    uploadAvatar: (file) => {
      const form = new FormData();
      form.append("file", file);
      return requestJson<LocalProfile>("/api/v1/profile/avatar", {
        method: "POST",
        body: form,
      });
    },
    fetchAvatarBlobUrl: async () => {
      const response = await fetch(`${normalizedBase}/api/v1/profile/avatar`, {
        headers: { "X-DayFlow-Token": token },
        credentials: "omit",
      });
      if (response.status === 404) return null;
      if (!response.ok) throw await parseError(response);
      const blob = await response.blob();
      return URL.createObjectURL(blob);
    },
    removeAvatar: () =>
      requestJson<LocalProfile>("/api/v1/profile/avatar", { method: "DELETE" }),
    getSettings: () => requestJson<ApplicationSettings>("/api/v1/settings"),
    patchSettingsCategory: (category, patch) =>
      requestJson(`/api/v1/settings/${category}`, {
        method: "PATCH",
        body: JSON.stringify(patch),
      }),
    resetSettings: (category) =>
      requestJson<ResetSettingsResponse>("/api/v1/settings/reset", {
        method: "POST",
        body: JSON.stringify(category ? { category } : {}),
      }),
  };
}
