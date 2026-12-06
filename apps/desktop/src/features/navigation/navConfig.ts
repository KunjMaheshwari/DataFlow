import {
  BarChart3,
  Briefcase,
  Calendar,
  CalendarClock,
  CheckSquare,
  FileText,
  Home,
  Inbox,
  LayoutList,
  Settings,
  Workflow,
  type LucideIcon,
} from "lucide-react";

export type NavRouteId =
  | "home"
  | "inbox"
  | "tasks"
  | "commitments"
  | "calendar"
  | "planner"
  | "automations"
  | "documents"
  | "personal-admin"
  | "analytics"
  | "settings";

export interface NavDestination {
  id: NavRouteId;
  label: string;
  group: "workspace" | "planning" | "library" | "system";
  groupLabel: string;
  icon: LucideIcon;
  description: string;
  roadmapPhase: string;
  badge?: string;
}

export const NAV_DESTINATIONS: NavDestination[] = [
  {
    id: "home",
    label: "Home",
    group: "workspace",
    groupLabel: "Workspace",
    icon: Home,
    description: "Daily focus, upcoming commitments, and local activity overview.",
    roadmapPhase: "Phase 2",
  },
  {
    id: "inbox",
    label: "Inbox",
    group: "workspace",
    groupLabel: "Workspace",
    icon: Inbox,
    description: "Capture thoughts, links, and files offline, then triage them into action.",
    roadmapPhase: "Phase 5",
  },
  {
    id: "tasks",
    label: "Tasks",
    group: "workspace",
    groupLabel: "Workspace",
    icon: CheckSquare,
    description: "Actionable projects, checklists, priorities, and completion logbook.",
    roadmapPhase: "Phase 4",
  },
  {
    id: "commitments",
    label: "Commitments",
    group: "workspace",
    groupLabel: "Workspace",
    icon: CalendarClock,
    description: "Recurring obligations, deadlines, and local desktop reminders.",
    roadmapPhase: "Phase 5–6",
  },
  {
    id: "calendar",
    label: "Calendar",
    group: "planning",
    groupLabel: "Planning",
    icon: Calendar,
    description: "Time-blocked daily, weekly, and monthly commitment schedule.",
    roadmapPhase: "Phase 14",
  },
  {
    id: "planner",
    label: "Planner",
    group: "planning",
    groupLabel: "Planning",
    icon: LayoutList,
    description: "Guided daily planning and weekly review rituals.",
    roadmapPhase: "Phase 14",
  },
  {
    id: "automations",
    label: "Automations",
    group: "planning",
    groupLabel: "Planning",
    icon: Workflow,
    description: "Deterministic local workflow rules with approval gates and execution logs.",
    roadmapPhase: "Phase 12",
  },
  {
    id: "documents",
    label: "Documents",
    group: "library",
    groupLabel: "Library",
    icon: FileText,
    description: "Local content-addressed PDF vault with offline PDFBox extraction and OCR.",
    roadmapPhase: "Phase 9–10",
  },
  {
    id: "personal-admin",
    label: "Personal Admin",
    group: "library",
    groupLabel: "Library",
    icon: Briefcase,
    description: "Bills, renewals, household checklists, and reference records stored locally.",
    roadmapPhase: "Phase 7",
  },
  {
    id: "analytics",
    label: "Analytics",
    group: "library",
    groupLabel: "Library",
    icon: BarChart3,
    description: "Private local-only completion trends and focus insights.",
    roadmapPhase: "Phase 14",
  },
  {
    id: "settings",
    label: "Settings",
    group: "system",
    groupLabel: "System",
    icon: Settings,
    description: "Appearance, local engine diagnostics, storage, and preferences.",
    roadmapPhase: "Phase 1–2",
  },
];

export function getDestination(id: NavRouteId): NavDestination {
  return NAV_DESTINATIONS.find((d) => d.id === id) ?? NAV_DESTINATIONS[0];
}
