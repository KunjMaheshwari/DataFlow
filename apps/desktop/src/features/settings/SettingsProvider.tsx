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
  DEFAULT_APPLICATION_SETTINGS,
  type ApplicationSettings,
  type LocalProfile,
  type ProfilePatch,
  type SettingsCategory,
  type SettingsCategoryMap,
} from "@/lib/api/client";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import { useTheme } from "@/features/theme/ThemeProvider";

export interface SettingsContextValue {
  profile: LocalProfile | null;
  avatarUrl: string | null;
  settings: ApplicationSettings;
  hydrated: boolean;
  loading: boolean;
  saving: boolean;
  error: string | null;
  refresh: () => Promise<void>;
  updateProfile: (patch: ProfilePatch) => Promise<LocalProfile>;
  uploadAvatar: (file: File) => Promise<LocalProfile>;
  removeAvatar: () => Promise<LocalProfile>;
  updateCategory: <K extends SettingsCategory>(
    category: K,
    patch: Partial<SettingsCategoryMap[K]>
  ) => Promise<SettingsCategoryMap[K]>;
  resetSettings: (category?: SettingsCategory) => Promise<ApplicationSettings>;
}

const SettingsContext = createContext<SettingsContextValue | null>(null);

export function SettingsProvider({ children }: { children: ReactNode }) {
  const { phase, apiClient } = useBackendRuntime();
  const { setPreference: setThemePreference } = useTheme();

  const [profile, setProfile] = useState<LocalProfile | null>(null);
  const [avatarUrl, setAvatarUrl] = useState<string | null>(null);
  const [settings, setSettings] = useState<ApplicationSettings>(DEFAULT_APPLICATION_SETTINGS);
  const [hydrated, setHydrated] = useState<boolean>(false);
  const [loading, setLoading] = useState<boolean>(false);
  const [saving, setSaving] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const avatarUrlRef = useRef<string | null>(null);

  const replaceAvatarUrl = useCallback((next: string | null) => {
    if (avatarUrlRef.current && avatarUrlRef.current.startsWith("blob:")) {
      URL.revokeObjectURL(avatarUrlRef.current);
    }
    avatarUrlRef.current = next;
    setAvatarUrl(next);
  }, []);

  // Apply appearance tokens ONLY after hydrating from SQLite or explicit user mutation,
  // preserving the zero-flash localStorage startup cache until the backend responds.
  useEffect(() => {
    if (!hydrated) return;
    const { theme, accentColor, density } = settings.appearance;
    setThemePreference(theme);
    const root = document.documentElement;
    if (accentColor === "cobalt") {
      root.removeAttribute("data-accent");
    } else {
      root.setAttribute("data-accent", accentColor);
    }
    root.setAttribute("data-density", density);
  }, [hydrated, settings.appearance, setThemePreference]);

  const loadAvatarIfPresent = useCallback(
    async (prof: LocalProfile | null) => {
      if (!prof?.hasAvatar || !apiClient?.fetchAvatarBlobUrl) {
        replaceAvatarUrl(null);
        return;
      }
      try {
        const url = await apiClient.fetchAvatarBlobUrl();
        replaceAvatarUrl(url);
      } catch {
        replaceAvatarUrl(null);
      }
    },
    [apiClient, replaceAvatarUrl]
  );

  const refresh = useCallback(async () => {
    if (!apiClient || phase !== "ready") return;
    if (!apiClient.getProfile || !apiClient.getSettings) return;

    setLoading(true);
    setError(null);
    try {
      const [fetchedProfile, fetchedSettings] = await Promise.all([
        apiClient.getProfile(),
        apiClient.getSettings(),
      ]);
      setProfile(fetchedProfile);
      setSettings(fetchedSettings);
      setHydrated(true);
      await loadAvatarIfPresent(fetchedProfile);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load local profile and settings.");
    } finally {
      setLoading(false);
    }
  }, [apiClient, loadAvatarIfPresent, phase]);

  useEffect(() => {
    if (phase === "ready" && apiClient) {
      void refresh();
    }
  }, [apiClient, phase, refresh]);

  useEffect(() => {
    return () => {
      if (avatarUrlRef.current && avatarUrlRef.current.startsWith("blob:")) {
        URL.revokeObjectURL(avatarUrlRef.current);
      }
    };
  }, []);

  const updateProfile = useCallback(
    async (patch: ProfilePatch): Promise<LocalProfile> => {
      if (!apiClient?.patchProfile) {
        throw new Error("Local backend is not ready.");
      }
      setSaving(true);
      setError(null);
      try {
        const updated = await apiClient.patchProfile(patch);
        setProfile(updated);
        return updated;
      } catch (err) {
        const msg = err instanceof Error ? err.message : "Failed to update profile.";
        setError(msg);
        throw err;
      } finally {
        setSaving(false);
      }
    },
    [apiClient]
  );

  const uploadAvatar = useCallback(
    async (file: File): Promise<LocalProfile> => {
      if (!apiClient?.uploadAvatar) {
        throw new Error("Local backend is not ready.");
      }
      setSaving(true);
      setError(null);
      try {
        const updated = await apiClient.uploadAvatar(file);
        setProfile(updated);
        await loadAvatarIfPresent(updated);
        return updated;
      } catch (err) {
        const msg = err instanceof Error ? err.message : "Failed to upload avatar.";
        setError(msg);
        throw err;
      } finally {
        setSaving(false);
      }
    },
    [apiClient, loadAvatarIfPresent]
  );

  const removeAvatar = useCallback(async (): Promise<LocalProfile> => {
    if (!apiClient?.removeAvatar) {
      throw new Error("Local backend is not ready.");
    }
    setSaving(true);
    setError(null);
    try {
      const updated = await apiClient.removeAvatar();
      setProfile(updated);
      replaceAvatarUrl(null);
      return updated;
    } catch (err) {
      const msg = err instanceof Error ? err.message : "Failed to remove avatar.";
      setError(msg);
      throw err;
    } finally {
      setSaving(false);
    }
  }, [apiClient, replaceAvatarUrl]);

  const updateCategory = useCallback(
    async <K extends SettingsCategory>(
      category: K,
      patch: Partial<SettingsCategoryMap[K]>
    ): Promise<SettingsCategoryMap[K]> => {
      if (!apiClient?.patchSettingsCategory) {
        // Fallback for minimal mock clients in legacy tests
        const merged = { ...settings[category], ...patch } as SettingsCategoryMap[K];
        setSettings((prev) => ({ ...prev, [category]: merged }));
        setHydrated(true);
        return merged;
      }
      setSaving(true);
      setError(null);
      try {
        const updated = await apiClient.patchSettingsCategory(category, patch);
        setSettings((prev) => ({ ...prev, [category]: updated }));
        setHydrated(true);
        return updated;
      } catch (err) {
        const msg = err instanceof Error ? err.message : "Failed to save settings.";
        setError(msg);
        throw err;
      } finally {
        setSaving(false);
      }
    },
    [apiClient, settings]
  );

  const resetSettings = useCallback(
    async (category?: SettingsCategory): Promise<ApplicationSettings> => {
      if (!apiClient?.resetSettings) {
        throw new Error("Local backend is not ready.");
      }
      setSaving(true);
      setError(null);
      try {
        const res = await apiClient.resetSettings(category);
        setSettings(res.settings);
        setHydrated(true);
        return res.settings;
      } catch (err) {
        const msg = err instanceof Error ? err.message : "Failed to reset settings.";
        setError(msg);
        throw err;
      } finally {
        setSaving(false);
      }
    },
    [apiClient]
  );

  return (
    <SettingsContext.Provider
      value={{
        profile,
        avatarUrl,
        settings,
        hydrated,
        loading,
        saving,
        error,
        refresh,
        updateProfile,
        uploadAvatar,
        removeAvatar,
        updateCategory,
        resetSettings,
      }}
    >
      {children}
    </SettingsContext.Provider>
  );
}

export function useSettings(): SettingsContextValue {
  const ctx = useContext(SettingsContext);
  if (!ctx) {
    throw new Error("useSettings must be used within a SettingsProvider");
  }
  return ctx;
}
