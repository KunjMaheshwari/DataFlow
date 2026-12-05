import { useEffect, useRef, useState } from "react";
import { Dialog } from "@/components/ui/Overlay";
import { Button } from "@/components/ui/Button";
import { Input, Textarea } from "@/components/ui/Input";
import { useToast } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";

interface QuickCaptureDialogProps {
  open: boolean;
  initialText?: string;
  onClose: () => void;
}

export function QuickCaptureDialog({
  open,
  initialText = "",
  onClose,
}: QuickCaptureDialogProps) {
  const { apiClient } = useBackendRuntime();
  const [title, setTitle] = useState("");
  const [text, setText] = useState(initialText);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const { notify } = useToast();

  useEffect(() => {
    if (open) {
      setTitle("");
      setText(initialText);
      setError(null);
      setSaving(false);
      setTimeout(() => textareaRef.current?.focus(), 20);
    }
  }, [open, initialText]);

  const handleSubmit = async (ev?: React.FormEvent) => {
    ev?.preventDefault();
    const trimmed = text.trim();
    if (!trimmed) return;

    setSaving(true);
    setError(null);

    try {
      if (apiClient?.captureText) {
        const created = await apiClient.captureText({
          title: title.trim() || undefined,
          content: trimmed,
        });
        window.dispatchEvent(new CustomEvent("dayflow:inbox-updated"));
        notify({
          title: "Captured to Smart Inbox",
          description: `"${created.title}" saved locally in SQLite.`,
          tone: "success",
        });
      } else {
        notify({
          title: "Captured to Smart Inbox",
          description: `"${trimmed}"`,
          tone: "success",
        });
      }
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to save capture.");
    } finally {
      setSaving(false);
    }
  };

  return (
    <Dialog
      open={open}
      onClose={onClose}
      title="Quick Capture"
      description="Save a note or thought directly to your local Smart Inbox."
      maxWidthClass="max-w-lg"
      footer={
        <div className="w-full flex items-center justify-between gap-2">
          <span className="text-[11px] text-[var(--text-muted)]">
            <kbd className="font-mono">⌘↵</kbd> to save · <kbd className="font-mono">ESC</kbd> to cancel
          </span>
          <div className="flex items-center gap-2">
            <Button variant="ghost" size="sm" onClick={onClose}>
              Cancel
            </Button>
            <Button
              variant="primary"
              size="sm"
              disabled={!text.trim() || saving}
              onClick={() => void handleSubmit()}
            >
              {saving ? "Saving..." : "Capture Item"}
            </Button>
          </div>
        </div>
      }
    >
      <form
        onSubmit={(e) => void handleSubmit(e)}
        onKeyDown={(ev) => {
          if ((ev.metaKey || ev.ctrlKey) && ev.key === "Enter") {
            ev.preventDefault();
            void handleSubmit();
          }
        }}
        className="px-5 py-4 space-y-4"
      >
        <div className="space-y-1.5">
          <label
            htmlFor="quick-capture-title"
            className="block text-xs font-medium text-[var(--text-secondary)]"
          >
            Title (Optional)
          </label>
          <Input
            id="quick-capture-title"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            placeholder="Derived automatically from first line if omitted"
            maxLength={200}
          />
        </div>

        <div className="space-y-1.5">
          <label
            htmlFor="quick-capture-text"
            className="block text-xs font-medium text-[var(--text-secondary)]"
          >
            What do you want to remember?
          </label>
          <Textarea
            ref={textareaRef}
            id="quick-capture-text"
            value={text}
            onChange={(e) => setText(e.target.value)}
            rows={5}
            placeholder="e.g., Electricity bill due Friday, Warranty serial #9921, Meeting notes..."
          />
        </div>

        {error && (
          <p role="alert" className="text-xs text-[var(--status-error)]">
            {error}
          </p>
        )}
      </form>
    </Dialog>
  );
}
