import { useEffect, useRef, useState } from "react";
import { Trash2, Upload, User } from "lucide-react";
import { Button } from "@/components/ui/Button";
import { Input } from "@/components/ui/Input";
import { Select } from "@/components/ui/Controls";
import { Badge, Card, SectionHeader } from "@/components/ui/Surface";
import { useToast } from "@/components/feedback/Feedback";
import { useSettings } from "@/features/settings/SettingsProvider";

const LANGUAGE_OPTIONS = [
  { value: "en", label: "English" },
  { value: "es", label: "Spanish" },
  { value: "fr", label: "French" },
  { value: "de", label: "German" },
  { value: "ja", label: "Japanese" },
  { value: "hi", label: "Hindi" },
];

const COMMON_TIMEZONES = [
  "UTC",
  "America/New_York",
  "America/Chicago",
  "America/Denver",
  "America/Los_Angeles",
  "Europe/London",
  "Europe/Berlin",
  "Asia/Kolkata",
  "Asia/Singapore",
  "Asia/Tokyo",
  "Australia/Sydney",
];

interface ProfileSectionProps {
  onDirtyChange: (dirty: boolean) => void;
}

export function ProfileSection({ onDirtyChange }: ProfileSectionProps) {
  const { profile, avatarUrl, saving, updateProfile, uploadAvatar, removeAvatar } = useSettings();
  const { notify } = useToast();
  const fileInputRef = useRef<HTMLInputElement>(null);

  const [displayName, setDisplayName] = useState(profile?.displayName ?? "Local User");
  const [email, setEmail] = useState(profile?.email ?? "");
  const [preferredLanguage, setPreferredLanguage] = useState(profile?.preferredLanguage ?? "en");
  const [timezone, setTimezone] = useState(profile?.timezone ?? "UTC");
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    if (profile) {
      setDisplayName(profile.displayName);
      setEmail(profile.email ?? "");
      setPreferredLanguage(profile.preferredLanguage);
      setTimezone(profile.timezone);
      setFormError(null);
    }
  }, [profile]);

  const isDirty =
    profile != null &&
    (displayName.trim() !== profile.displayName ||
      (email.trim() || null) !== (profile.email ?? null) ||
      preferredLanguage !== profile.preferredLanguage ||
      timezone !== profile.timezone);

  useEffect(() => {
    onDirtyChange(isDirty);
    return () => onDirtyChange(false);
  }, [isDirty, onDirtyChange]);

  const handleSave = async (ev: React.FormEvent) => {
    ev.preventDefault();
    if (!displayName.trim()) {
      setFormError("Display name cannot be blank.");
      return;
    }
    setFormError(null);
    try {
      await updateProfile({
        displayName: displayName.trim(),
        email: email.trim() ? email.trim() : null,
        preferredLanguage,
        timezone,
      });
      notify({
        title: "Profile saved",
        description: "Your local profile has been saved to SQLite.",
        tone: "success",
      });
    } catch (err) {
      setFormError(err instanceof Error ? err.message : "Failed to save profile.");
    }
  };

  const handleCancel = () => {
    if (!profile) return;
    setDisplayName(profile.displayName);
    setEmail(profile.email ?? "");
    setPreferredLanguage(profile.preferredLanguage);
    setTimezone(profile.timezone);
    setFormError(null);
  };

  const handleFileChange = async (ev: React.ChangeEvent<HTMLInputElement>) => {
    const file = ev.target.files?.[0];
    ev.target.value = "";
    if (!file) return;
    try {
      await uploadAvatar(file);
      notify({
        title: "Avatar updated",
        description: "Stored locally inside your Kunj’s Productivity App vault.",
        tone: "success",
      });
    } catch (err) {
      notify({
        title: "Avatar upload failed",
        description: err instanceof Error ? err.message : "Please select a PNG, JPEG, or WebP under 2 MB.",
        tone: "error",
      });
    }
  };

  const handleRemoveAvatar = async () => {
    try {
      await removeAvatar();
      notify({
        title: "Avatar removed",
        description: "Local avatar file deleted from your vault.",
        tone: "info",
      });
    } catch (err) {
      notify({
        title: "Could not remove avatar",
        description: err instanceof Error ? err.message : "Unexpected error.",
        tone: "error",
      });
    }
  };

  const timezoneOptions = COMMON_TIMEZONES.includes(timezone)
    ? COMMON_TIMEZONES
    : [timezone, ...COMMON_TIMEZONES];

  return (
    <div className="space-y-5 max-w-2xl">
      <section>
        <SectionHeader
          title="Personal Profile"
          meta="Stored locally on this device — never synced or shared"
        />
        <Card padding="md" className="space-y-5">
          {/* Avatar Row */}
          <div className="flex flex-wrap items-center gap-4 pb-4 border-b border-[var(--border-subtle)]">
            <div className="h-14 w-14 rounded-full bg-[var(--bg-secondary)] border border-[var(--border-default)] overflow-hidden flex items-center justify-center shrink-0">
              {avatarUrl ? (
                <img
                  src={avatarUrl}
                  alt="Profile avatar"
                  className="h-full w-full object-cover"
                />
              ) : (
                <User size={24} className="text-[var(--text-muted)]" />
              )}
            </div>
            <div className="flex-1 min-w-0 space-y-1">
              <div className="flex items-center gap-2">
                <p className="text-[13px] font-medium text-[var(--text-primary)]">
                  Profile Photo
                </p>
                <Badge tone="neutral">PNG / JPEG / WebP · Max 2 MB</Badge>
              </div>
              <p className="text-xs text-[var(--text-muted)]">
                Saved inside your local data vault. Never uploaded anywhere.
              </p>
            </div>
            <div className="flex items-center gap-2">
              <input
                ref={fileInputRef}
                type="file"
                accept="image/png,image/jpeg,image/webp"
                aria-label="Choose avatar image"
                className="hidden"
                onChange={(e) => void handleFileChange(e)}
              />
              <Button
                variant="outline"
                size="sm"
                leadingIcon={<Upload size={13} />}
                disabled={saving}
                onClick={() => fileInputRef.current?.click()}
              >
                Choose Image
              </Button>
              {profile?.hasAvatar && (
                <Button
                  variant="ghost"
                  size="sm"
                  leadingIcon={<Trash2 size={13} />}
                  disabled={saving}
                  onClick={() => void handleRemoveAvatar()}
                >
                  Remove
                </Button>
              )}
            </div>
          </div>

          {/* Profile Fields Form */}
          <form onSubmit={(e) => void handleSave(e)} className="space-y-4">
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div className="space-y-1.5">
                <label
                  htmlFor="profile-display-name"
                  className="block text-xs font-medium text-[var(--text-secondary)]"
                >
                  Display Name
                </label>
                <Input
                  id="profile-display-name"
                  value={displayName}
                  onChange={(e) => setDisplayName(e.target.value)}
                  placeholder="Your name"
                  maxLength={80}
                />
              </div>

              <div className="space-y-1.5">
                <label
                  htmlFor="profile-email"
                  className="block text-xs font-medium text-[var(--text-secondary)]"
                >
                  Optional Email (Local Only)
                </label>
                <Input
                  id="profile-email"
                  type="email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="optional@example.com"
                  maxLength={254}
                />
              </div>

              <div className="space-y-1.5">
                <label
                  htmlFor="profile-language"
                  className="block text-xs font-medium text-[var(--text-secondary)]"
                >
                  Preferred Language
                </label>
                <Select
                  id="profile-language"
                  value={preferredLanguage}
                  onChange={(e) => setPreferredLanguage(e.target.value)}
                  options={LANGUAGE_OPTIONS}
                />
              </div>

              <div className="space-y-1.5">
                <label
                  htmlFor="profile-timezone"
                  className="block text-xs font-medium text-[var(--text-secondary)]"
                >
                  Profile Timezone (IANA)
                </label>
                <Select
                  id="profile-timezone"
                  value={timezone}
                  onChange={(e) => setTimezone(e.target.value)}
                  options={timezoneOptions.map((tz) => ({ value: tz, label: tz }))}
                />
              </div>
            </div>

            {formError && (
              <p role="alert" className="text-xs text-[var(--status-error)]">
                {formError}
              </p>
            )}

            <div className="pt-3 border-t border-[var(--border-subtle)] flex items-center justify-between gap-3">
              <span className="text-[11px] font-mono text-[var(--text-muted)]">
                Profile ID: {profile?.id ?? "—"}
              </span>
              <div className="flex items-center gap-2">
                <Button
                  variant="ghost"
                  size="sm"
                  disabled={!isDirty || saving}
                  onClick={handleCancel}
                >
                  Cancel
                </Button>
                <Button
                  type="submit"
                  variant="primary"
                  size="sm"
                  disabled={!isDirty || saving}
                >
                  {saving ? "Saving..." : "Save Profile"}
                </Button>
              </div>
            </div>
          </form>
        </Card>
      </section>
    </div>
  );
}
