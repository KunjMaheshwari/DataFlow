import { useEffect, useRef, useState } from "react";
import { Calendar } from "lucide-react";
import { Dialog } from "@/components/ui/Overlay";
import { Button } from "@/components/ui/Button";
import { Input, Textarea } from "@/components/ui/Input";
import { RadioGroup } from "@/components/ui/Controls";
import { useToast } from "@/components/feedback/Feedback";

interface QuickCaptureDialogProps {
  open: boolean;
  initialText?: string;
  onClose: () => void;
}

const CAPTURE_TYPES = [
  { value: "task", label: "Task" },
  { value: "commitment", label: "Commitment" },
  { value: "note", label: "Note" },
  { value: "reminder", label: "Reminder" },
];

export function QuickCaptureDialog({
  open,
  initialText = "",
  onClose,
}: QuickCaptureDialogProps) {
  const [text, setText] = useState(initialText);
  const [captureType, setCaptureType] = useState("task");
  const [dueDate, setDueDate] = useState("");
  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const { notify } = useToast();

  useEffect(() => {
    if (open) {
      setText(initialText);
      setCaptureType("task");
      setDueDate("");
      setTimeout(() => textareaRef.current?.focus(), 20);
    }
  }, [open, initialText]);

  const handleSubmit = (ev?: React.FormEvent) => {
    ev?.preventDefault();
    const trimmed = text.trim();
    if (!trimmed) return;

    notify({
      title: `Captured (${captureType} preview)`,
      description: `"${trimmed}" — Smart Inbox persistence arrives in Phase 3.`,
      tone: "success",
    });
    onClose();
  };

  return (
    <Dialog
      open={open}
      onClose={onClose}
      title="Quick Capture"
      description="Capture locally to your inbox. Preview mode (no persistence yet)."
      maxWidthClass="max-w-lg"
      footer={
        <div className="w-full flex items-center justify-between gap-2">
          <span className="text-[11px] text-[var(--text-muted)]">
            <kbd className="font-mono">⌘↵</kbd> to capture · <kbd className="font-mono">ESC</kbd> to cancel
          </span>
          <div className="flex items-center gap-2">
            <Button variant="ghost" size="sm" onClick={onClose}>
              Cancel
            </Button>
            <Button
              variant="primary"
              size="sm"
              disabled={!text.trim()}
              onClick={() => handleSubmit()}
            >
              Capture Item
            </Button>
          </div>
        </div>
      }
    >
      <form
        onSubmit={handleSubmit}
        onKeyDown={(ev) => {
          if ((ev.metaKey || ev.ctrlKey) && ev.key === "Enter") {
            ev.preventDefault();
            handleSubmit();
          }
        }}
        className="px-5 py-4 space-y-4"
      >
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
            placeholder="e.g., Renew passport before July, Pay electricity bill on Friday..."
          />
        </div>

        <div className="space-y-1.5">
          <span className="block text-xs font-medium text-[var(--text-secondary)]">
            Capture Type
          </span>
          <RadioGroup
            name="Capture type"
            value={captureType}
            onChange={setCaptureType}
            options={CAPTURE_TYPES}
            orientation="horizontal"
          />
        </div>

        <div className="space-y-1.5">
          <label
            htmlFor="quick-capture-due"
            className="inline-flex items-center gap-1.5 text-xs font-medium text-[var(--text-secondary)]"
          >
            <Calendar size={13} className="text-[var(--text-muted)]" />
            Optional Due Date (Placeholder)
          </label>
          <Input
            id="quick-capture-due"
            type="date"
            value={dueDate}
            onChange={(e) => setDueDate(e.target.value)}
          />
        </div>
      </form>
    </Dialog>
  );
}
