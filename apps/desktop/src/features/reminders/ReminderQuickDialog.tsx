import { useState } from "react";
import { Dialog } from "@/components/ui/Overlay";
import { Button } from "@/components/ui/Button";
import { Input, Textarea } from "@/components/ui/Input";
import { Select } from "@/components/ui/Controls";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import { useSettings } from "@/features/settings/SettingsProvider";
import { useToast } from "@/components/feedback/Feedback";
import type { RecurrenceFrequency, ReminderItem, ReminderSourceType } from "@/lib/api/client";

interface ReminderQuickDialogProps {
  open: boolean;
  onClose: () => void;
  onCreated?: (reminder: ReminderItem) => void;
  defaultTitle?: string;
  defaultMessage?: string;
  sourceType?: ReminderSourceType;
  sourceEntityId?: string | null;
  anchorIso?: string | null;
}

const LEAD_PRESETS: Array<{ label: string; minutes: number }> = [
  { label: "At event time", minutes: 0 },
  { label: "5 minutes before", minutes: 5 },
  { label: "15 minutes before", minutes: 15 },
  { label: "30 minutes before", minutes: 30 },
  { label: "1 hour before", minutes: 60 },
  { label: "1 day before", minutes: 1440 },
];

function toLocalDateTimeInput(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function ReminderQuickDialog({
  open,
  onClose,
  onCreated,
  defaultTitle = "",
  defaultMessage = "",
  sourceType = "CUSTOM",
  sourceEntityId = null,
  anchorIso = null,
}: ReminderQuickDialogProps) {
  const { apiClient: client } = useBackendRuntime();
  const { settings } = useSettings();
  const { notify } = useToast();

  const defaultTime = anchorIso
    ? toLocalDateTimeInput(
        new Date(
          new Date(anchorIso).getTime() - settings.notifications.defaultReminderLeadMinutes * 60_000
        ).toISOString()
      )
    : toLocalDateTimeInput(new Date(Date.now() + 15 * 60_000).toISOString());

  const [title, setTitle] = useState(defaultTitle);
  const [message, setMessage] = useState(defaultMessage);
  const [presetMode, setPresetMode] = useState<"preset" | "custom">(anchorIso ? "preset" : "custom");
  const [leadMinutes, setLeadMinutes] = useState<number>(settings.notifications.defaultReminderLeadMinutes);
  const [customDateTime, setCustomDateTime] = useState(defaultTime);
  const [repeatFrequency, setRepeatFrequency] = useState<"" | RecurrenceFrequency>("");
  const [repeatInterval, setRepeatInterval] = useState(1);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async () => {
    if (!client?.createReminder) return;
    if (!title.trim()) {
      setError("Reminder title is required.");
      return;
    }

    let scheduledIso: string;
    if (presetMode === "preset" && anchorIso) {
      const anchorMs = new Date(anchorIso).getTime();
      scheduledIso = new Date(anchorMs - leadMinutes * 60_000).toISOString();
    } else {
      const parsed = new Date(customDateTime);
      if (Number.isNaN(parsed.getTime())) {
        setError("Please select a valid reminder date and time.");
        return;
      }
      scheduledIso = parsed.toISOString();
    }

    setSubmitting(true);
    setError(null);
    try {
      const created = await client.createReminder({
        title: title.trim(),
        message: message.trim(),
        sourceType,
        sourceEntityId,
        scheduledAt: scheduledIso,
        timezone: settings.regional.timezone,
        scheduleKind: repeatFrequency ? "WALL_CLOCK" : "FIXED_INSTANT",
        deliveryChannel: "BOTH",
        repeatFrequency: repeatFrequency || null,
        repeatInterval: repeatFrequency ? repeatInterval : 1,
      });
      notify({ title: "Reminder scheduled", description: created.title, tone: "success" });
      onCreated?.(created);
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not schedule reminder.");
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Dialog
      open={open}
      onClose={onClose}
      title="Schedule Reminder"
      description="Persisted locally in SQLite and delivered offline."
      footer={
        <>
          <Button variant="ghost" size="sm" onClick={onClose}>
            Cancel
          </Button>
          <Button variant="primary" size="sm" disabled={submitting} onClick={() => void handleSubmit()}>
            Save Reminder
          </Button>
        </>
      }
    >
      <div className="space-y-3">
        {error && (
          <p className="text-xs text-[var(--danger)] bg-[var(--danger-subtle)] px-3 py-2 rounded-[var(--radius-md)]">
            {error}
          </p>
        )}
        <div className="space-y-1">
          <label htmlFor="rem-title" className="block text-xs font-medium text-[var(--text-secondary)]">
            Title
          </label>
          <Input
            id="rem-title"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            placeholder="e.g., Interview tomorrow at 10 AM"
          />
        </div>
        <div className="space-y-1">
          <label htmlFor="rem-msg" className="block text-xs font-medium text-[var(--text-secondary)]">
            Message (Optional)
          </label>
          <Textarea
            id="rem-msg"
            rows={2}
            value={message}
            onChange={(e) => setMessage(e.target.value)}
            placeholder="Additional context for the reminder..."
          />
        </div>

        {anchorIso && (
          <div className="flex items-center gap-2">
            <Button
              variant={presetMode === "preset" ? "secondary" : "ghost"}
              size="xs"
              onClick={() => setPresetMode("preset")}
            >
              Relative Lead Time
            </Button>
            <Button
              variant={presetMode === "custom" ? "secondary" : "ghost"}
              size="xs"
              onClick={() => setPresetMode("custom")}
            >
              Custom Date & Time
            </Button>
          </div>
        )}

        {presetMode === "preset" && anchorIso ? (
          <div className="space-y-1">
            <label htmlFor="rem-lead" className="block text-xs font-medium text-[var(--text-secondary)]">
              Remind me
            </label>
            <Select
              id="rem-lead"
              value={String(leadMinutes)}
              onChange={(e) => setLeadMinutes(Number(e.target.value))}
              options={LEAD_PRESETS.map((p) => ({ value: String(p.minutes), label: p.label }))}
            />
          </div>
        ) : (
          <div className="space-y-1">
            <label htmlFor="rem-dt" className="block text-xs font-medium text-[var(--text-secondary)]">
              Date & Time
            </label>
            <Input
              id="rem-dt"
              type="datetime-local"
              value={customDateTime}
              onChange={(e) => setCustomDateTime(e.target.value)}
            />
          </div>
        )}

        <div className="grid grid-cols-2 gap-3 pt-1">
          <div className="space-y-1">
            <label htmlFor="rem-freq" className="block text-xs font-medium text-[var(--text-secondary)]">
              Repeat (Optional)
            </label>
            <Select
              id="rem-freq"
              value={repeatFrequency}
              onChange={(e) => setRepeatFrequency(e.target.value as "" | RecurrenceFrequency)}
              options={[
                { value: "", label: "Does not repeat" },
                { value: "DAILY", label: "Daily" },
                { value: "WEEKLY", label: "Weekly" },
                { value: "MONTHLY", label: "Monthly" },
                { value: "YEARLY", label: "Yearly" },
              ]}
            />
          </div>
          {repeatFrequency && (
            <div className="space-y-1">
              <label htmlFor="rem-interval" className="block text-xs font-medium text-[var(--text-secondary)]">
                Every N intervals
              </label>
              <Input
                id="rem-interval"
                type="number"
                min={1}
                max={365}
                value={String(repeatInterval)}
                onChange={(e) => setRepeatInterval(Math.max(1, Number(e.target.value) || 1))}
              />
            </div>
          )}
        </div>
      </div>
    </Dialog>
  );
}
