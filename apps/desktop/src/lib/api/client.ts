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
  missedReminderPolicy?: "deliver_within_grace" | "deliver_all" | "mark_missed";
  missedReminderGraceMinutes?: number;
  genericNotificationText?: boolean;
  autoTaskReminders?: boolean;
  autoCommitmentReminders?: boolean;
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

export type CaptureType = "TEXT" | "PDF" | "PNG" | "JPEG";
export type ProcessingStatus =
  | "RECEIVED"
  | "QUEUED"
  | "PROCESSING"
  | "READY_FOR_REVIEW"
  | "NEEDS_OCR"
  | "FAILED"
  | "ARCHIVED";

export interface InboxItem {
  id: string;
  title: string;
  captureType: CaptureType;
  originalFilename: string | null;
  mimeType: string;
  fileSizeBytes: number;
  sha256Checksum: string | null;
  processingStatus: ProcessingStatus;
  extractedText: string;
  extractedTextLength: number;
  pageCount: number | null;
  extractionMethod: "DIRECT_TEXT" | "PDFBOX_TEXT" | "TESSERACT_OCR" | "NONE" | null;
  extractionErrorCode: string | null;
  extractionErrorMessage: string | null;
  capturedAt: string;
  processingStartedAt: string | null;
  processingCompletedAt: string | null;
  reviewedAt: string | null;
  archivedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface InboxOverview {
  total: number;
  awaitingReview: number;
  processing: number;
  processed: number;
  needsOcr: number;
  failed: number;
  archived: number;
}

export interface InboxDiagnostics {
  ocrEnabled: boolean;
  ocrAvailable: boolean;
  ocrVersion: string | null;
  ocrLanguage: string;
  installedOcrLanguages: string[];
  maxUploadBytes: number;
  maxPdfPages: number;
  maxTextLength: number;
  supportedCaptureTypes: string[];
}

export interface PageMetadata {
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  hasNext: boolean;
  hasPrevious: boolean;
}

export interface InboxPageResponse {
  items: InboxItem[];
  page: PageMetadata;
}

export interface FileCaptureResponse {
  duplicate: boolean;
  item: InboxItem;
}

export interface InboxListParams {
  status?: ProcessingStatus;
  captureType?: CaptureType;
  q?: string;
  includeArchived?: boolean;
  page?: number;
  size?: number;
  sortBy?: "capturedAt" | "title" | "fileSizeBytes";
  direction?: "asc" | "desc";
}

export type TaskStatus = "TODO" | "IN_PROGRESS" | "BLOCKED" | "COMPLETED" | "CANCELLED";
export type TaskPriority = "LOW" | "MEDIUM" | "HIGH" | "URGENT";
export type RecurrenceFrequency = "DAILY" | "WEEKLY" | "MONTHLY" | "YEARLY";

export interface TaskItem {
  id: string;
  title: string;
  description: string;
  status: TaskStatus;
  priority: TaskPriority;
  dueAt: string | null;
  startAt: string | null;
  estimatedDurationMinutes: number | null;
  actualDurationMinutes: number | null;
  categoryId: string | null;
  parentTaskId: string | null;
  sourceInboxItemId: string | null;
  position: number;
  completedAt: string | null;
  archivedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface TaskCategory {
  id: string;
  name: string;
  description: string;
  createdAt: string;
  updatedAt: string;
}

export interface TaskTag {
  id: string;
  name: string;
  createdAt: string;
  updatedAt: string;
}

export interface RecurringRule {
  id: string;
  taskId: string;
  frequency: RecurrenceFrequency;
  intervalValue: number;
  timezone: string;
  nextOccurrenceAt: string | null;
  active: boolean;
}

export interface TaskDetails {
  task: TaskItem;
  tags: TaskTag[];
  subtaskProgress: { completed: number; total: number };
  subtasks: TaskItem[];
  prerequisites: Array<{ id: string; title: string; status: TaskStatus }>;
  recurrence: RecurringRule | null;
}

export interface TaskOverview {
  allActive: number;
  today: number;
  upcoming: number;
  overdue: number;
  inProgress: number;
  blocked: number;
  completed: number;
  archived: number;
}

export interface TaskPageResponse {
  items: TaskItem[];
  page: PageMetadata;
}

export type CommitmentType =
  | "BILL_PAYMENT"
  | "SUBSCRIPTION"
  | "INSURANCE"
  | "RENEWAL"
  | "APPOINTMENT"
  | "INTERVIEW"
  | "FOLLOW_UP"
  | "DOCUMENT_EXPIRY"
  | "WARRANTY"
  | "ASSIGNMENT"
  | "OTHER";

export type EffectiveCommitmentStatus =
  | "UPCOMING"
  | "DUE"
  | "OVERDUE"
  | "COMPLETED"
  | "CANCELLED"
  | "ARCHIVED";

export interface CommitmentItem {
  id: string;
  title: string;
  description: string;
  commitmentType: CommitmentType;
  status: "UPCOMING" | "COMPLETED" | "CANCELLED" | "ARCHIVED";
  effectiveStatus: EffectiveCommitmentStatus;
  priority: TaskPriority;
  amount: number | null;
  currency: string | null;
  dueAt: string | null;
  startsAt: string | null;
  endsAt: string | null;
  sourceInboxItemId: string | null;
  associatedTaskId: string | null;
  notes: string;
  completedAt: string | null;
  archivedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface CommitmentOverview {
  total: number;
  upcoming: number;
  dueSoon: number;
  overdue: number;
  completed: number;
  archived: number;
}

export interface CommitmentPageResponse {
  items: CommitmentItem[];
  page: PageMetadata;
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
  captureText?(payload: { title?: string; content: string }): Promise<InboxItem>;
  captureFile?(file: File): Promise<FileCaptureResponse>;
  listInbox?(params?: InboxListParams): Promise<InboxPageResponse>;
  getInboxOverview?(): Promise<InboxOverview>;
  getInboxDiagnostics?(): Promise<InboxDiagnostics>;
  getInboxItem?(id: string): Promise<InboxItem>;
  fetchInboxContentBlobUrl?(id: string): Promise<string>;
  updateInboxItem?(id: string, patch: { title?: string; extractedText?: string }): Promise<InboxItem>;
  retryInboxItem?(id: string): Promise<InboxItem>;
  reviewInboxItem?(id: string): Promise<InboxItem>;
  archiveInboxItem?(id: string): Promise<InboxItem>;
  deleteInboxItem?(id: string): Promise<void>;
  /* Tasks */
  listTasks?(params?: Record<string, string | number | undefined>): Promise<TaskPageResponse>;
  getTaskOverview?(timezone?: string): Promise<TaskOverview>;
  getTaskDetails?(id: string): Promise<TaskDetails>;
  createTask?(payload: Record<string, unknown>): Promise<TaskDetails>;
  updateTask?(id: string, payload: Record<string, unknown>): Promise<TaskDetails>;
  completeTask?(id: string): Promise<{ completedTask: TaskItem; nextOccurrence: TaskItem | null }>;
  reopenTask?(id: string): Promise<TaskDetails>;
  archiveTask?(id: string): Promise<TaskDetails>;
  restoreTask?(id: string): Promise<TaskDetails>;
  deleteTask?(id: string): Promise<void>;
  createSubtask?(taskId: string, payload: Record<string, unknown>): Promise<TaskDetails>;
  deleteSubtask?(taskId: string, subtaskId: string): Promise<void>;
  addTaskDependency?(taskId: string, dependsOnTaskId: string): Promise<TaskDetails>;
  removeTaskDependency?(taskId: string, dependencyId: string): Promise<TaskDetails>;
  listTaskCategories?(): Promise<TaskCategory[]>;
  createTaskCategory?(name: string, description?: string): Promise<TaskCategory>;
  listTaskTags?(): Promise<TaskTag[]>;
  createTaskTag?(name: string): Promise<TaskTag>;
  convertInboxToTask?(inboxId: string, payload: Record<string, unknown>): Promise<TaskDetails>;
  /* Commitments */
  listCommitments?(params?: Record<string, string | number | undefined>): Promise<CommitmentPageResponse>;
  getCommitmentOverview?(): Promise<CommitmentOverview>;
  getCommitment?(id: string): Promise<CommitmentItem>;
  createCommitment?(payload: Record<string, unknown>): Promise<CommitmentItem>;
  updateCommitment?(id: string, payload: Record<string, unknown>): Promise<CommitmentItem>;
  completeCommitment?(id: string): Promise<CommitmentItem>;
  reopenCommitment?(id: string): Promise<CommitmentItem>;
  archiveCommitment?(id: string): Promise<CommitmentItem>;
  restoreCommitment?(id: string): Promise<CommitmentItem>;
  deleteCommitment?(id: string): Promise<void>;
  convertInboxToCommitment?(inboxId: string, payload: Record<string, unknown>): Promise<CommitmentItem>;
  /* Calendar */
  getCalendar?(params: {
    from: string;
    to: string;
    timezone?: string;
    category?: CalendarEventCategory[];
    priority?: string;
    includeCompleted?: boolean;
    q?: string;
    limit?: number;
  }): Promise<UnifiedCalendarResponse>;
  listCalendarEvents?(params?: { from?: string; to?: string; limit?: number }): Promise<CalendarEventItem[]>;
  getCalendarEvent?(id: string): Promise<CalendarEventItem>;
  createCalendarEvent?(payload: Record<string, unknown>): Promise<CalendarEventItem>;
  updateCalendarEvent?(id: string, payload: Record<string, unknown>): Promise<CalendarEventItem>;
  deleteCalendarEvent?(id: string): Promise<void>;
  /* Reminders & Notification Center */
  listReminders?(params?: {
    status?: string;
    sourceType?: string;
    sourceEntityId?: string;
    includeTerminal?: boolean;
    limit?: number;
  }): Promise<ReminderItem[]>;
  getReminder?(id: string): Promise<ReminderItem>;
  createReminder?(payload: Record<string, unknown>): Promise<ReminderItem>;
  updateReminder?(id: string, payload: Record<string, unknown>): Promise<ReminderItem>;
  snoozeReminder?(id: string, payload: { snoozeUntil?: string; snoozeMinutes?: number }): Promise<ReminderItem>;
  dismissReminder?(id: string): Promise<ReminderItem>;
  cancelReminder?(id: string): Promise<ReminderItem>;
  getReminderDiagnostics?(): Promise<ReminderDiagnostics>;
  reportNotificationPermission?(payload: {
    nativeAvailable: boolean;
    permissionState: string;
  }): Promise<ReminderDiagnostics>;
  runReminderSchedulerNow?(): Promise<{ deliveredCount: number; diagnostics: ReminderDiagnostics }>;
  listNotifications?(params?: {
    status?: string;
    includeDismissed?: boolean;
    pendingNativeOnly?: boolean;
    limit?: number;
  }): Promise<AppNotificationItem[]>;
  markNotificationRead?(id: string): Promise<AppNotificationItem>;
  dismissNotification?(id: string): Promise<AppNotificationItem>;
  markNotificationNativeDelivered?(id: string): Promise<void>;
  /* Dashboard */
  getDashboardOverview?(timezone?: string): Promise<DashboardOverview>;
  getDashboardProductivity?(params?: {
    from?: string;
    to?: string;
    period?: "7d" | "14d" | "30d";
    timezone?: string;
  }): Promise<DashboardProductivityMetrics>;
  getDashboardToday?(timezone?: string): Promise<TodayDashboardView>;
  getDashboardUpcoming?(days?: number, timezone?: string): Promise<UpcomingDashboardView>;
  /* Personal Admin & Financial Obligations */
  getFinancialOverview?(): Promise<FinancialOverview>;
  getSubscriptionSummary?(): Promise<SubscriptionSummary>;
  listObligations?(params?: {
    category?: string;
    status?: string;
    currency?: string;
    includeArchived?: boolean;
    limit?: number;
  }): Promise<FinancialObligationItem[]>;
  getObligationDetails?(id: string): Promise<ObligationDetails>;
  createObligation?(payload: Record<string, unknown>): Promise<FinancialObligationItem>;
  updateObligation?(id: string, payload: Record<string, unknown>): Promise<FinancialObligationItem>;
  archiveObligation?(id: string): Promise<FinancialObligationItem>;
  recordPayment?(obligationId: string, payload: Record<string, unknown>): Promise<RecordPaymentResult>;
  listPaymentHistory?(obligationId?: string, limit?: number): Promise<PaymentRecordItem[]>;
  correctPayment?(paymentId: string, payload: Record<string, unknown>): Promise<ObligationDetails>;
  listSubscriptions?(params?: { status?: string; includeArchived?: boolean }): Promise<SubscriptionItem[]>;
  createSubscription?(payload: Record<string, unknown>): Promise<SubscriptionItem>;
  updateSubscription?(id: string, payload: Record<string, unknown>): Promise<SubscriptionItem>;
  cancelSubscription?(id: string): Promise<SubscriptionItem>;
  archiveSubscription?(id: string): Promise<SubscriptionItem>;
}

export type ObligationCategory =
  | "UTILITIES"
  | "HOUSING"
  | "TELECOM"
  | "CREDIT_CARD"
  | "LOAN_EMI"
  | "INSURANCE"
  | "MAINTENANCE"
  | "EDUCATION"
  | "TAX"
  | "HEALTHCARE"
  | "OTHER";

export type BillingFrequency =
  | "ONE_TIME"
  | "WEEKLY"
  | "MONTHLY"
  | "QUARTERLY"
  | "HALF_YEARLY"
  | "YEARLY";

export type ObligationEffectiveStatus =
  | "UNPAID"
  | "PARTIALLY_PAID"
  | "PAID"
  | "OVERDUE"
  | "CANCELLED";

export interface FinancialObligationItem {
  id: string;
  recurrenceGroupId: string;
  name: string;
  category: ObligationCategory;
  description: string;
  amount: number;
  variableAmount: boolean;
  currency: string;
  dueDate: string;
  billingFrequency: BillingFrequency;
  status: string;
  effectiveStatus: ObligationEffectiveStatus;
  totalPaid: number;
  remainingBalance: number;
  paymentMethod: string;
  provider: string;
  notes: string;
  startDate: string;
  endDate: string | null;
  reminderDaysBefore: number[];
  remindIfOverdue: boolean;
  archivedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface PaymentRecordItem {
  id: string;
  obligationId: string;
  amountPaid: number;
  currency: string;
  paymentDate: string;
  paymentMethod: string;
  transactionReference: string;
  notes: string;
  recordStatus: "RECORDED" | "REVERSED" | "CORRECTION";
  correctsPaymentId: string | null;
  idempotencyKey: string | null;
  createdAt: string;
}

export interface ObligationDetails {
  obligation: FinancialObligationItem;
  payments: PaymentRecordItem[];
}

export interface RecordPaymentResult {
  payment: PaymentRecordItem;
  updatedObligation: FinancialObligationItem;
  nextRecurrenceObligation: FinancialObligationItem | null;
}

export interface SubscriptionItem {
  id: string;
  name: string;
  provider: string;
  category: string;
  amount: number;
  currency: string;
  billingCycle: BillingFrequency;
  startDate: string;
  nextBillingDate: string;
  renewalDate: string;
  autoRenewal: boolean;
  paymentMethod: string;
  status: "ACTIVE" | "CANCELLED" | "ARCHIVED";
  cancelledAt: string | null;
  archivedAt: string | null;
  notes: string;
  lastReviewedAt: string | null;
  potentiallyForgotten: boolean;
  estimatedMonthlyAmount: number;
  estimatedAnnualAmount: number;
  createdAt: string;
  updatedAt: string;
}

export interface CurrencyTotals {
  currency: string;
  totalOutstanding: number;
  dueToday: number;
  dueThisWeek: number;
  overdueAmount: number;
  paidThisMonth: number;
  estimatedMonthlySubscriptions: number;
  estimatedAnnualSubscriptions: number;
}

export interface FinancialOverview {
  asOfDate: string;
  activeObligationsCount: number;
  dueTodayCount: number;
  dueThisWeekCount: number;
  overdueCount: number;
  partiallyPaidCount: number;
  paidThisMonthCount: number;
  paymentCompletionRatePercent: number;
  activeSubscriptionsCount: number;
  upcomingRenewalsCount: number;
  cancelledSubscriptionsCount: number;
  potentiallyForgottenSubscriptionsCount: number;
  totalsByCurrency: Record<string, CurrencyTotals>;
  categoryBreakdown: Array<{
    category: string;
    currency: string;
    totalDue: number;
    totalPaid: number;
  }>;
  upcomingDeadlines: Array<{
    id: string;
    itemType: "OBLIGATION" | "SUBSCRIPTION";
    title: string;
    category: string;
    date: string;
    amount: number;
    currency: string;
    status: string;
  }>;
}

export interface SubscriptionSummary {
  activeCount: number;
  cancelledCount: number;
  upcomingRenewalsNext30Days: number;
  potentiallyForgottenCount: number;
  estimatedMonthlyByCurrency: Record<string, number>;
  estimatedAnnualByCurrency: Record<string, number>;
}

export interface DashboardDailySummary {
  tasksDueToday: number;
  tasksCompletedToday: number;
  activePendingTasks: number;
  overdueTasks: number;
  upcomingCommitmentsCount: number;
  overdueCommitmentsCount: number;
  dueRemindersCount: number;
}

export interface DashboardFocusItem {
  id: string;
  sourceType: "TASK" | "COMMITMENT";
  title: string;
  priority: string;
  status: string;
  dueAt: string | null;
  overdue: boolean;
  categoryLabel: string;
  completed: boolean;
}

export interface DashboardScheduleItem {
  id: string;
  sourceType: string;
  sourceEntityId: string;
  category: string;
  title: string;
  startsAt: string;
  endsAt: string;
  allDay: boolean;
  dateOnly: boolean;
  completed: boolean;
  priority: string | null;
  location: string;
}

export interface DashboardInboxSnapshot {
  awaitingReviewCount: number;
  processingCount: number;
  needsOcrCount: number;
  failedCount: number;
  recentItems: Array<{
    id: string;
    title: string;
    captureType: string;
    processingStatus: string;
    capturedAt: string;
  }>;
}

export interface DashboardUpcomingCommitment {
  id: string;
  title: string;
  commitmentType: string;
  status: string;
  effectiveStatus: string;
  priority: string;
  dueAt: string | null;
  daysRemaining: number | null;
  amount: number | null;
  currency: string | null;
}

export interface DashboardReminderSnapshot {
  upcomingCount: number;
  dueCount: number;
  failedCount: number;
  unreadNotificationCount: number;
  items: Array<{
    id: string;
    title: string;
    sourceType: string;
    sourceEntityId: string | null;
    status: string;
    effectiveStatus: string;
    scheduledAt: string;
    snoozedUntil: string | null;
  }>;
}

export interface DashboardDailyCompletionPoint {
  date: string;
  dayLabel: string;
  completedCount: number;
}

export interface DashboardProductivityMetrics {
  period: string;
  fromDate: string;
  toDate: string;
  timezone: string;
  completedToday: number;
  completedInPeriod: number;
  pendingTasks: number;
  overdueTasks: number;
  commitmentsDueSoon: number;
  completionRatePercent: number;
  dailyTrend: DashboardDailyCompletionPoint[];
}

export interface DashboardOverview {
  greeting: string;
  profileDisplayName: string;
  timezone: string;
  currentDate: string;
  weekday: string;
  dailySummary: DashboardDailySummary;
  focusItems: DashboardFocusItem[];
  upcomingSchedule: DashboardScheduleItem[];
  inboxSnapshot: DashboardInboxSnapshot;
  upcomingCommitments: DashboardUpcomingCommitment[];
  reminderSnapshot: DashboardReminderSnapshot;
  productivity: DashboardProductivityMetrics;
  degradedSections: string[];
}

export interface TodayDashboardView {
  currentDate: string;
  timezone: string;
  dailySummary: DashboardDailySummary;
  focusItems: DashboardFocusItem[];
  todaySchedule: DashboardScheduleItem[];
}

export interface UpcomingDashboardView {
  from: string;
  to: string;
  timezone: string;
  scheduleEntries: DashboardScheduleItem[];
  upcomingCommitments: DashboardUpcomingCommitment[];
}

export type CalendarEventCategory =
  | "TASK"
  | "TASK_DEADLINE"
  | "COMMITMENT"
  | "APPOINTMENT"
  | "INTERVIEW"
  | "REMINDER"
  | "PERSONAL_EVENT";

export interface CalendarEventItem {
  id: string;
  title: string;
  description: string;
  startsAt: string;
  endsAt: string;
  allDay: boolean;
  timezone: string;
  location: string;
  category: string;
  color: string;
  createdAt: string;
  updatedAt: string;
}

export interface CalendarEntryItem {
  id: string;
  sourceType: string;
  sourceEntityId: string;
  category: CalendarEventCategory;
  title: string;
  description: string;
  startsAt: string;
  endsAt: string;
  allDay: boolean;
  dateOnly: boolean;
  completed: boolean;
  status: string;
  priority: string | null;
  location: string;
  color: string;
  amount: number | null;
  currency: string | null;
}

export interface UnifiedCalendarResponse {
  from: string;
  to: string;
  timezone: string;
  totalEntries: number;
  entries: CalendarEntryItem[];
}

export type ReminderSourceType = "TASK" | "TASK_DEADLINE" | "COMMITMENT" | "CALENDAR_EVENT" | "CUSTOM";
export type ReminderStatus =
  | "SCHEDULED"
  | "PROCESSING"
  | "DELIVERED"
  | "DISMISSED"
  | "SNOOZED"
  | "FAILED"
  | "CANCELLED";
export type ReminderEffectiveStatus = ReminderStatus | "DUE";

export interface ReminderItem {
  id: string;
  title: string;
  message: string;
  sourceType: ReminderSourceType;
  sourceEntityId: string | null;
  scheduledAt: string;
  timezone: string;
  scheduleKind: "FIXED_INSTANT" | "WALL_CLOCK" | "DATE_ONLY";
  status: ReminderStatus;
  effectiveStatus: ReminderEffectiveStatus;
  deliveryChannel: "IN_APP" | "NATIVE_DESKTOP" | "BOTH";
  repeatFrequency: RecurrenceFrequency | null;
  repeatInterval: number;
  repeatActive: boolean;
  attempts: number;
  maxAttempts: number;
  lastAttemptAt: string | null;
  lastError: string | null;
  deliveredAt: string | null;
  dismissedAt: string | null;
  snoozedUntil: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface AppNotificationItem {
  id: string;
  reminderId: string | null;
  title: string;
  body: string;
  sourceType: ReminderSourceType;
  sourceEntityId: string | null;
  status: "UNREAD" | "READ" | "DISMISSED";
  nativeDelivered: boolean;
  deliveredAt: string;
  readAt: string | null;
  dismissedAt: string | null;
  createdAt: string;
}

export interface ReminderDiagnostics {
  schedulerStatus: string;
  pendingCount: number;
  dueCount: number;
  failedCount: number;
  unreadNotificationCount: number;
  lastSchedulerRunAt: string | null;
  nativeAdapterName: string;
  nativeNotificationAvailable: boolean;
  notificationPermissionState: string;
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
    missedReminderPolicy: "deliver_within_grace",
    missedReminderGraceMinutes: 60,
    genericNotificationText: false,
    autoTaskReminders: false,
    autoCommitmentReminders: false,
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
    captureText: (payload) =>
      requestJson<InboxItem>("/api/v1/inbox/text", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    captureFile: (file) => {
      const form = new FormData();
      form.append("file", file);
      return requestJson<FileCaptureResponse>("/api/v1/inbox/files", {
        method: "POST",
        body: form,
      });
    },
    listInbox: (params = {}) => {
      const qs = new URLSearchParams();
      if (params.status) qs.set("status", params.status);
      if (params.captureType) qs.set("captureType", params.captureType);
      if (params.q) qs.set("q", params.q);
      if (params.includeArchived) qs.set("includeArchived", "true");
      if (params.page != null) qs.set("page", String(params.page));
      if (params.size != null) qs.set("size", String(params.size));
      if (params.sortBy) qs.set("sortBy", params.sortBy);
      if (params.direction) qs.set("direction", params.direction);
      const suffix = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<InboxPageResponse>(`/api/v1/inbox${suffix}`);
    },
    getInboxOverview: () => requestJson<InboxOverview>("/api/v1/inbox/overview"),
    getInboxDiagnostics: () => requestJson<InboxDiagnostics>("/api/v1/inbox/diagnostics"),
    getInboxItem: (id) => requestJson<InboxItem>(`/api/v1/inbox/${encodeURIComponent(id)}`),
    fetchInboxContentBlobUrl: async (id) => {
      const response = await fetch(
        `${normalizedBase}/api/v1/inbox/${encodeURIComponent(id)}/content`,
        {
          headers: { "X-DayFlow-Token": token },
          credentials: "omit",
        }
      );
      if (!response.ok) throw await parseError(response);
      const blob = await response.blob();
      return URL.createObjectURL(blob);
    },
    updateInboxItem: (id, patch) =>
      requestJson<InboxItem>(`/api/v1/inbox/${encodeURIComponent(id)}`, {
        method: "PATCH",
        body: JSON.stringify(patch),
      }),
    retryInboxItem: (id) =>
      requestJson<InboxItem>(`/api/v1/inbox/${encodeURIComponent(id)}/retry`, {
        method: "POST",
      }),
    reviewInboxItem: (id) =>
      requestJson<InboxItem>(`/api/v1/inbox/${encodeURIComponent(id)}/review`, {
        method: "POST",
      }),
    archiveInboxItem: (id) =>
      requestJson<InboxItem>(`/api/v1/inbox/${encodeURIComponent(id)}/archive`, {
        method: "POST",
      }),
    deleteInboxItem: async (id) => {
      const response = await fetch(
        `${normalizedBase}/api/v1/inbox/${encodeURIComponent(id)}`,
        {
          method: "DELETE",
          headers: { "X-DayFlow-Token": token },
          credentials: "omit",
        }
      );
      if (!response.ok) throw await parseError(response);
    },
    /* Tasks */
    listTasks: (params = {}) => {
      const qs = new URLSearchParams();
      for (const [k, v] of Object.entries(params)) {
        if (v !== undefined && v !== "") qs.set(k, String(v));
      }
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<TaskPageResponse>(`/api/v1/tasks${s}`);
    },
    getTaskOverview: (timezone = "UTC") =>
      requestJson<TaskOverview>(`/api/v1/tasks/overview?timezone=${encodeURIComponent(timezone)}`),
    getTaskDetails: (id) => requestJson<TaskDetails>(`/api/v1/tasks/${encodeURIComponent(id)}`),
    createTask: (payload) =>
      requestJson<TaskDetails>("/api/v1/tasks", { method: "POST", body: JSON.stringify(payload) }),
    updateTask: (id, payload) =>
      requestJson<TaskDetails>(`/api/v1/tasks/${encodeURIComponent(id)}`, {
        method: "PATCH",
        body: JSON.stringify(payload),
      }),
    completeTask: (id) =>
      requestJson(`/api/v1/tasks/${encodeURIComponent(id)}/complete`, { method: "POST" }),
    reopenTask: (id) =>
      requestJson<TaskDetails>(`/api/v1/tasks/${encodeURIComponent(id)}/reopen`, { method: "POST" }),
    archiveTask: (id) =>
      requestJson<TaskDetails>(`/api/v1/tasks/${encodeURIComponent(id)}/archive`, { method: "POST" }),
    restoreTask: (id) =>
      requestJson<TaskDetails>(`/api/v1/tasks/${encodeURIComponent(id)}/restore`, { method: "POST" }),
    deleteTask: async (id) => {
      const resp = await fetch(`${normalizedBase}/api/v1/tasks/${encodeURIComponent(id)}`, {
        method: "DELETE",
        headers: { "X-DayFlow-Token": token },
        credentials: "omit",
      });
      if (!resp.ok) throw await parseError(resp);
    },
    createSubtask: (taskId, payload) =>
      requestJson<TaskDetails>(`/api/v1/tasks/${encodeURIComponent(taskId)}/subtasks`, {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    deleteSubtask: async (taskId, subtaskId) => {
      const resp = await fetch(
        `${normalizedBase}/api/v1/tasks/${encodeURIComponent(taskId)}/subtasks/${encodeURIComponent(subtaskId)}`,
        { method: "DELETE", headers: { "X-DayFlow-Token": token }, credentials: "omit" }
      );
      if (!resp.ok) throw await parseError(resp);
    },
    addTaskDependency: (taskId, dependsOnTaskId) =>
      requestJson<TaskDetails>(`/api/v1/tasks/${encodeURIComponent(taskId)}/dependencies`, {
        method: "POST",
        body: JSON.stringify({ dependsOnTaskId }),
      }),
    removeTaskDependency: (taskId, dependencyId) =>
      requestJson<TaskDetails>(
        `/api/v1/tasks/${encodeURIComponent(taskId)}/dependencies/${encodeURIComponent(dependencyId)}`,
        { method: "DELETE" }
      ),
    listTaskCategories: () => requestJson<TaskCategory[]>("/api/v1/task-categories"),
    createTaskCategory: (name, description = "") =>
      requestJson<TaskCategory>("/api/v1/task-categories", {
        method: "POST",
        body: JSON.stringify({ name, description }),
      }),
    listTaskTags: () => requestJson<TaskTag[]>("/api/v1/task-tags"),
    createTaskTag: (name) =>
      requestJson<TaskTag>("/api/v1/task-tags", { method: "POST", body: JSON.stringify({ name }) }),
    convertInboxToTask: (inboxId, payload) =>
      requestJson<TaskDetails>(`/api/v1/inbox/${encodeURIComponent(inboxId)}/convert/task`, {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    /* Commitments */
    listCommitments: (params = {}) => {
      const qs = new URLSearchParams();
      for (const [k, v] of Object.entries(params)) {
        if (v !== undefined && v !== "") qs.set(k, String(v));
      }
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<CommitmentPageResponse>(`/api/v1/commitments${s}`);
    },
    getCommitmentOverview: () => requestJson<CommitmentOverview>("/api/v1/commitments/overview"),
    getCommitment: (id) => requestJson<CommitmentItem>(`/api/v1/commitments/${encodeURIComponent(id)}`),
    createCommitment: (payload) =>
      requestJson<CommitmentItem>("/api/v1/commitments", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    updateCommitment: (id, payload) =>
      requestJson<CommitmentItem>(`/api/v1/commitments/${encodeURIComponent(id)}`, {
        method: "PATCH",
        body: JSON.stringify(payload),
      }),
    completeCommitment: (id) =>
      requestJson<CommitmentItem>(`/api/v1/commitments/${encodeURIComponent(id)}/complete`, {
        method: "POST",
      }),
    reopenCommitment: (id) =>
      requestJson<CommitmentItem>(`/api/v1/commitments/${encodeURIComponent(id)}/reopen`, {
        method: "POST",
      }),
    archiveCommitment: (id) =>
      requestJson<CommitmentItem>(`/api/v1/commitments/${encodeURIComponent(id)}/archive`, {
        method: "POST",
      }),
    restoreCommitment: (id) =>
      requestJson<CommitmentItem>(`/api/v1/commitments/${encodeURIComponent(id)}/restore`, {
        method: "POST",
      }),
    deleteCommitment: async (id) => {
      const resp = await fetch(`${normalizedBase}/api/v1/commitments/${encodeURIComponent(id)}`, {
        method: "DELETE",
        headers: { "X-DayFlow-Token": token },
        credentials: "omit",
      });
      if (!resp.ok) throw await parseError(resp);
    },
    convertInboxToCommitment: (inboxId, payload) =>
      requestJson<CommitmentItem>(`/api/v1/inbox/${encodeURIComponent(inboxId)}/convert/commitment`, {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    /* Calendar */
    getCalendar: (params) => {
      const qs = new URLSearchParams();
      qs.set("from", params.from);
      qs.set("to", params.to);
      if (params.timezone) qs.set("timezone", params.timezone);
      if (params.category && params.category.length > 0) {
        for (const c of params.category) qs.append("category", c);
      }
      if (params.priority) qs.set("priority", params.priority);
      if (params.includeCompleted !== undefined) {
        qs.set("includeCompleted", String(params.includeCompleted));
      }
      if (params.q) qs.set("q", params.q);
      if (params.limit !== undefined) qs.set("limit", String(params.limit));
      return requestJson<UnifiedCalendarResponse>(`/api/v1/calendar?${qs.toString()}`);
    },
    listCalendarEvents: (params = {}) => {
      const qs = new URLSearchParams();
      if (params.from) qs.set("from", params.from);
      if (params.to) qs.set("to", params.to);
      if (params.limit !== undefined) qs.set("limit", String(params.limit));
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<CalendarEventItem[]>(`/api/v1/calendar/events${s}`);
    },
    getCalendarEvent: (id) =>
      requestJson<CalendarEventItem>(`/api/v1/calendar/events/${encodeURIComponent(id)}`),
    createCalendarEvent: (payload) =>
      requestJson<CalendarEventItem>("/api/v1/calendar/events", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    updateCalendarEvent: (id, payload) =>
      requestJson<CalendarEventItem>(`/api/v1/calendar/events/${encodeURIComponent(id)}`, {
        method: "PATCH",
        body: JSON.stringify(payload),
      }),
    deleteCalendarEvent: async (id) => {
      const resp = await fetch(`${normalizedBase}/api/v1/calendar/events/${encodeURIComponent(id)}`, {
        method: "DELETE",
        headers: { "X-DayFlow-Token": token },
        credentials: "omit",
      });
      if (!resp.ok) throw await parseError(resp);
    },
    /* Reminders & Notification Center */
    listReminders: (params = {}) => {
      const qs = new URLSearchParams();
      if (params.status) qs.set("status", params.status);
      if (params.sourceType) qs.set("sourceType", params.sourceType);
      if (params.sourceEntityId) qs.set("sourceEntityId", params.sourceEntityId);
      if (params.includeTerminal !== undefined) {
        qs.set("includeTerminal", String(params.includeTerminal));
      }
      if (params.limit !== undefined) qs.set("limit", String(params.limit));
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<ReminderItem[]>(`/api/v1/reminders${s}`);
    },
    getReminder: (id) => requestJson<ReminderItem>(`/api/v1/reminders/${encodeURIComponent(id)}`),
    createReminder: (payload) =>
      requestJson<ReminderItem>("/api/v1/reminders", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    updateReminder: (id, payload) =>
      requestJson<ReminderItem>(`/api/v1/reminders/${encodeURIComponent(id)}`, {
        method: "PATCH",
        body: JSON.stringify(payload),
      }),
    snoozeReminder: (id, payload) =>
      requestJson<ReminderItem>(`/api/v1/reminders/${encodeURIComponent(id)}/snooze`, {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    dismissReminder: (id) =>
      requestJson<ReminderItem>(`/api/v1/reminders/${encodeURIComponent(id)}/dismiss`, {
        method: "POST",
      }),
    cancelReminder: (id) =>
      requestJson<ReminderItem>(`/api/v1/reminders/${encodeURIComponent(id)}/cancel`, {
        method: "POST",
      }),
    getReminderDiagnostics: () => requestJson<ReminderDiagnostics>("/api/v1/reminders/diagnostics"),
    reportNotificationPermission: (payload) =>
      requestJson<ReminderDiagnostics>("/api/v1/reminders/diagnostics/permission", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    runReminderSchedulerNow: () =>
      requestJson<{ deliveredCount: number; diagnostics: ReminderDiagnostics }>(
        "/api/v1/reminders/diagnostics/run-now",
        { method: "POST" }
      ),
    listNotifications: (params = {}) => {
      const qs = new URLSearchParams();
      if (params.status) qs.set("status", params.status);
      if (params.includeDismissed !== undefined) {
        qs.set("includeDismissed", String(params.includeDismissed));
      }
      if (params.pendingNativeOnly !== undefined) {
        qs.set("pendingNativeOnly", String(params.pendingNativeOnly));
      }
      if (params.limit !== undefined) qs.set("limit", String(params.limit));
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<AppNotificationItem[]>(`/api/v1/notifications${s}`);
    },
    markNotificationRead: (id) =>
      requestJson<AppNotificationItem>(`/api/v1/notifications/${encodeURIComponent(id)}/read`, {
        method: "POST",
      }),
    dismissNotification: (id) =>
      requestJson<AppNotificationItem>(`/api/v1/notifications/${encodeURIComponent(id)}/dismiss`, {
        method: "POST",
      }),
    markNotificationNativeDelivered: async (id) => {
      const resp = await fetch(
        `${normalizedBase}/api/v1/notifications/${encodeURIComponent(id)}/native-delivered`,
        { method: "POST", headers: { "X-DayFlow-Token": token }, credentials: "omit" }
      );
      if (!resp.ok) throw await parseError(resp);
    },
    /* Dashboard */
    getDashboardOverview: (timezone) => {
      const qs = timezone ? `?timezone=${encodeURIComponent(timezone)}` : "";
      return requestJson<DashboardOverview>(`/api/v1/dashboard/overview${qs}`);
    },
    getDashboardProductivity: (params = {}) => {
      const qs = new URLSearchParams();
      if (params.from) qs.set("from", params.from);
      if (params.to) qs.set("to", params.to);
      if (params.period) qs.set("period", params.period);
      if (params.timezone) qs.set("timezone", params.timezone);
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<DashboardProductivityMetrics>(`/api/v1/dashboard/productivity${s}`);
    },
    getDashboardToday: (timezone) => {
      const qs = timezone ? `?timezone=${encodeURIComponent(timezone)}` : "";
      return requestJson<TodayDashboardView>(`/api/v1/dashboard/today${qs}`);
    },
    getDashboardUpcoming: (days = 7, timezone) => {
      const qs = new URLSearchParams({ days: String(days) });
      if (timezone) qs.set("timezone", timezone);
      return requestJson<UpcomingDashboardView>(`/api/v1/dashboard/upcoming?${qs.toString()}`);
    },
    /* Personal Admin */
    getFinancialOverview: () => requestJson<FinancialOverview>("/api/v1/personal-admin/overview"),
    getSubscriptionSummary: () =>
      requestJson<SubscriptionSummary>("/api/v1/personal-admin/subscriptions/summary"),
    listObligations: (params = {}) => {
      const qs = new URLSearchParams();
      if (params.category) qs.set("category", params.category);
      if (params.status) qs.set("status", params.status);
      if (params.currency) qs.set("currency", params.currency);
      if (params.includeArchived !== undefined) qs.set("includeArchived", String(params.includeArchived));
      if (params.limit !== undefined) qs.set("limit", String(params.limit));
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<FinancialObligationItem[]>(`/api/v1/personal-admin/obligations${s}`);
    },
    getObligationDetails: (id) =>
      requestJson<ObligationDetails>(`/api/v1/personal-admin/obligations/${encodeURIComponent(id)}`),
    createObligation: (payload) =>
      requestJson<FinancialObligationItem>("/api/v1/personal-admin/obligations", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    updateObligation: (id, payload) =>
      requestJson<FinancialObligationItem>(
        `/api/v1/personal-admin/obligations/${encodeURIComponent(id)}`,
        { method: "PATCH", body: JSON.stringify(payload) }
      ),
    archiveObligation: (id) =>
      requestJson<FinancialObligationItem>(
        `/api/v1/personal-admin/obligations/${encodeURIComponent(id)}/archive`,
        { method: "POST" }
      ),
    recordPayment: (obligationId, payload) =>
      requestJson<RecordPaymentResult>(
        `/api/v1/personal-admin/obligations/${encodeURIComponent(obligationId)}/payments`,
        { method: "POST", body: JSON.stringify(payload) }
      ),
    listPaymentHistory: (obligationId, limit = 100) => {
      const qs = new URLSearchParams({ limit: String(limit) });
      if (obligationId) qs.set("obligationId", obligationId);
      return requestJson<PaymentRecordItem[]>(`/api/v1/personal-admin/payments?${qs.toString()}`);
    },
    correctPayment: (paymentId, payload) =>
      requestJson<ObligationDetails>(
        `/api/v1/personal-admin/payments/${encodeURIComponent(paymentId)}/correct`,
        { method: "POST", body: JSON.stringify(payload) }
      ),
    listSubscriptions: (params = {}) => {
      const qs = new URLSearchParams();
      if (params.status) qs.set("status", params.status);
      if (params.includeArchived !== undefined) qs.set("includeArchived", String(params.includeArchived));
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<SubscriptionItem[]>(`/api/v1/personal-admin/subscriptions${s}`);
    },
    createSubscription: (payload) =>
      requestJson<SubscriptionItem>("/api/v1/personal-admin/subscriptions", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    updateSubscription: (id, payload) =>
      requestJson<SubscriptionItem>(
        `/api/v1/personal-admin/subscriptions/${encodeURIComponent(id)}`,
        { method: "PATCH", body: JSON.stringify(payload) }
      ),
    cancelSubscription: (id) =>
      requestJson<SubscriptionItem>(
        `/api/v1/personal-admin/subscriptions/${encodeURIComponent(id)}/cancel`,
        { method: "POST" }
      ),
    archiveSubscription: (id) =>
      requestJson<SubscriptionItem>(
        `/api/v1/personal-admin/subscriptions/${encodeURIComponent(id)}/archive`,
        { method: "POST" }
      ),
  };
}
