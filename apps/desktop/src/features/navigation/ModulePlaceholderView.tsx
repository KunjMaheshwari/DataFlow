import { Plus } from "lucide-react";
import { Button } from "@/components/ui/Button";
import { Badge, PageHeader } from "@/components/ui/Surface";
import { EmptyState } from "@/components/feedback/Feedback";
import { getDestination, type NavRouteId } from "@/features/navigation/navConfig";

interface ModulePlaceholderViewProps {
  routeId: NavRouteId;
  onOpenQuickCapture: () => void;
}

export function ModulePlaceholderView({
  routeId,
  onOpenQuickCapture,
}: ModulePlaceholderViewProps) {
  const destination = getDestination(routeId);
  const Icon = destination.icon;

  return (
    <div className="space-y-6">
      <PageHeader
        title={destination.label}
        description={destination.description}
        badge={<Badge tone="accent">Scheduled · {destination.roadmapPhase}</Badge>}
        actions={
          <Button
            variant="outline"
            size="sm"
            leadingIcon={<Plus size={14} />}
            onClick={onOpenQuickCapture}
          >
            Quick Capture
          </Button>
        }
      />

      <EmptyState
        icon={<Icon size={20} />}
        title={`${destination.label} module is planned for ${destination.roadmapPhase}`}
        description="Phase 2 establishes the DayFlow Zero design system and desktop shell. Local SQLite persistence and workflows for this module will be implemented in its dedicated phase."
        action={
          <Button variant="primary" size="sm" onClick={onOpenQuickCapture}>
            Try Quick Capture Preview
          </Button>
        }
      />
    </div>
  );
}
