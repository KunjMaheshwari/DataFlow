/**
 * Explicitly labeled mock preview data for Phase 2 UI & Design System verification.
 * No fake persistence is performed; real SQLite-backed modules arrive in Phases 3–14.
 */

export interface MockFocusTask {
  id: string;
  title: string;
  project: string;
  dueTime: string;
  priority: "urgent" | "high" | "medium" | "low";
  completed: boolean;
}

export interface MockCommitment {
  id: string;
  title: string;
  dateLabel: string;
  timeLabel: string;
  category: string;
  status: "Confirmed" | "Upcoming" | "Action Needed";
}

export interface MockActivityDay {
  day: string;
  completed: number;
  planned: number;
}

export const MOCK_OVERVIEW_METRICS = [
  {
    id: "today",
    label: "Today's Tasks",
    value: "6",
    meta: "2 high priority",
    tone: "accent" as const,
  },
  {
    id: "completed",
    label: "Completed",
    value: "4",
    meta: "67% of daily plan",
    tone: "success" as const,
  },
  {
    id: "upcoming",
    label: "Upcoming Commitments",
    value: "5",
    meta: "Next 7 days",
    tone: "info" as const,
  },
  {
    id: "overdue",
    label: "Overdue Items",
    value: "1",
    meta: "Needs triage",
    tone: "warning" as const,
  },
];

export const MOCK_FOCUS_TASKS: MockFocusTask[] = [
  {
    id: "t-1",
    title: "Review quarterly household budget & utility renewals",
    project: "Personal Admin",
    dueTime: "11:30 AM",
    priority: "high",
    completed: false,
  },
  {
    id: "t-2",
    title: "Prepare agenda notes for Tuesday design review",
    project: "Work",
    dueTime: "2:00 PM",
    priority: "urgent",
    completed: false,
  },
  {
    id: "t-3",
    title: "Scan and file dental insurance receipt PDF",
    project: "Documents",
    dueTime: "4:30 PM",
    priority: "medium",
    completed: false,
  },
  {
    id: "t-4",
    title: "Schedule annual car inspection appointment",
    project: "Errands",
    dueTime: "Today",
    priority: "low",
    completed: true,
  },
  {
    id: "t-5",
    title: "Back up local archive to external SSD",
    project: "System",
    dueTime: "6:00 PM",
    priority: "medium",
    completed: true,
  },
];

export const MOCK_UPCOMING_SCHEDULE: MockCommitment[] = [
  {
    id: "c-1",
    title: "Dentist Checkup — Downtown Clinic",
    dateLabel: "Today",
    timeLabel: "3:15 PM",
    category: "Health",
    status: "Confirmed",
  },
  {
    id: "c-2",
    title: "Quarterly Tax Estimate Payment",
    dateLabel: "Tomorrow",
    timeLabel: "9:00 AM",
    category: "Finance",
    status: "Action Needed",
  },
  {
    id: "c-3",
    title: "Weekly Planning & Inbox Zero Review",
    dateLabel: "Sun, Dec 6",
    timeLabel: "5:00 PM",
    category: "Ritual",
    status: "Upcoming",
  },
  {
    id: "c-4",
    title: "Home Fiber Internet Renewal Check",
    dateLabel: "Tue, Dec 8",
    timeLabel: "10:00 AM",
    category: "Admin",
    status: "Upcoming",
  },
];

export const MOCK_WEEKLY_ACTIVITY: MockActivityDay[] = [
  { day: "Mon", completed: 7, planned: 8 },
  { day: "Tue", completed: 5, planned: 6 },
  { day: "Wed", completed: 9, planned: 9 },
  { day: "Thu", completed: 6, planned: 8 },
  { day: "Fri", completed: 8, planned: 9 },
  { day: "Sat", completed: 4, planned: 6 },
  { day: "Sun", completed: 2, planned: 4 },
];
