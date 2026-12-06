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
  | "productivity"
  | "ai"
  | "backup";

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

export interface AiSettings {
  enabled: boolean;
  provider: "none" | "ollama";
  ollamaEndpoint: string;
  model: string;
  timeoutSeconds: number;
}

export interface BackupSettings {
  autoBackupEnabled: boolean;
  schedule: "manual" | "daily" | "weekly";
  maxBackups: number;
  retentionDays: number;
  destinationDir: string;
}

export interface ApplicationSettings {
  schemaVersion: number;
  appearance: AppearanceSettings;
  regional: RegionalSettings;
  general: GeneralSettings;
  notifications: NotificationSettings;
  productivity: ProductivitySettings;
  ai?: AiSettings;
  backup?: BackupSettings;
}

export interface SettingsCategoryMap {
  appearance: AppearanceSettings;
  regional: RegionalSettings;
  general: GeneralSettings;
  notifications: NotificationSettings;
  productivity: ProductivitySettings;
  ai: AiSettings;
  backup: BackupSettings;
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
  /* Personal Admin (Phase 9) */
  getPersonalAdminOverview?(timezone?: string): Promise<PersonalAdminOverview>;
  listAdminBills?(params?: {
    status?: string;
    category?: string;
    query?: string;
    page?: number;
    size?: number;
    sort?: string;
    dir?: "asc" | "desc";
  }): Promise<AdminPageResponse<AdminBillItem>>;
  createAdminBill?(payload: CreateAdminBillPayload): Promise<AdminBillItem>;
  updateAdminBill?(id: string, payload: UpdateAdminBillPayload): Promise<AdminBillItem>;
  deleteAdminBill?(id: string): Promise<void>;
  recordAdminBillPayment?(
    billId: string,
    payload: RecordBillPaymentPayload
  ): Promise<RecordBillPaymentResponse>;
  listAdminBillPayments?(billId: string): Promise<BillPaymentItem[]>;
  listAdminSubscriptions?(params?: {
    status?: string;
    category?: string;
    query?: string;
    page?: number;
    size?: number;
    sort?: string;
    dir?: "asc" | "desc";
  }): Promise<AdminSubscriptionListResponse>;
  createAdminSubscription?(payload: CreateAdminSubscriptionPayload): Promise<AdminSubscriptionItem>;
  updateAdminSubscription?(
    id: string,
    payload: UpdateAdminSubscriptionPayload
  ): Promise<AdminSubscriptionItem>;
  deleteAdminSubscription?(id: string): Promise<void>;
  listAdminInsurance?(params?: {
    coverageType?: string;
    status?: string;
    query?: string;
    page?: number;
    size?: number;
    sort?: string;
    dir?: "asc" | "desc";
  }): Promise<AdminPageResponse<AdminInsurancePolicyItem>>;
  createAdminInsurance?(payload: CreateAdminInsurancePayload): Promise<AdminInsurancePolicyItem>;
  updateAdminInsurance?(
    id: string,
    payload: UpdateAdminInsurancePayload
  ): Promise<AdminInsurancePolicyItem>;
  deleteAdminInsurance?(id: string): Promise<void>;
  listAdminWarranties?(params?: {
    status?: string;
    query?: string;
    page?: number;
    size?: number;
    sort?: string;
    dir?: "asc" | "desc";
  }): Promise<AdminPageResponse<AdminWarrantyItem>>;
  createAdminWarranty?(payload: CreateAdminWarrantyPayload): Promise<AdminWarrantyItem>;
  updateAdminWarranty?(id: string, payload: UpdateAdminWarrantyPayload): Promise<AdminWarrantyItem>;
  deleteAdminWarranty?(id: string): Promise<void>;
  listAdminExpiringDocuments?(params?: {
    category?: string;
    status?: string;
    query?: string;
    page?: number;
    size?: number;
    sort?: string;
    dir?: "asc" | "desc";
  }): Promise<AdminPageResponse<AdminExpiringDocumentItem>>;
  createAdminExpiringDocument?(
    payload: CreateAdminExpiringDocumentPayload
  ): Promise<AdminExpiringDocumentItem>;
  updateAdminExpiringDocument?(
    id: string,
    payload: UpdateAdminExpiringDocumentPayload
  ): Promise<AdminExpiringDocumentItem>;
  deleteAdminExpiringDocument?(id: string): Promise<void>;
  /* Documents & Personal Knowledge (Phase 10) */
  listLibraryDocuments?(params?: {
    view?: string;
    folderId?: string;
    categoryId?: string;
    tag?: string;
    fileExtension?: string;
    query?: string;
    page?: number;
    size?: number;
    sort?: string;
    dir?: "asc" | "desc";
  }): Promise<AdminPageResponse<LibraryDocumentSummary>>;
  searchLibraryDocuments?(params: {
    q?: string;
    categoryId?: string;
    folderId?: string;
    fileExtension?: string;
    page?: number;
    size?: number;
  }): Promise<AdminPageResponse<LibraryDocumentSummary>>;
  importLibraryDocument?(
    file: File,
    opts?: {
      displayName?: string;
      description?: string;
      folderId?: string;
      categoryId?: string;
      tags?: string[];
      allowDuplicate?: boolean;
    }
  ): Promise<ImportDocumentOutcome>;
  importLibraryDocumentFromInbox?(
    inboxItemId: string,
    opts?: { folderId?: string; categoryId?: string }
  ): Promise<LibraryDocumentDetails>;
  getLibraryDocumentDetails?(id: string, recordAccess?: boolean): Promise<LibraryDocumentDetails>;
  updateLibraryDocumentMetadata?(
    id: string,
    payload: {
      displayName?: string;
      description?: string;
      folderId?: string | null;
      clearFolder?: boolean;
      categoryId?: string | null;
      clearCategory?: boolean;
      tags?: string[];
    }
  ): Promise<LibraryDocumentDetails>;
  deleteLibraryDocument?(id: string): Promise<void>;
  archiveLibraryDocument?(id: string): Promise<LibraryDocumentDetails>;
  restoreLibraryDocument?(id: string): Promise<LibraryDocumentDetails>;
  starLibraryDocument?(id: string): Promise<LibraryDocumentDetails>;
  unstarLibraryDocument?(id: string): Promise<LibraryDocumentDetails>;
  getLibraryDocumentPreview?(id: string): Promise<LibraryDocumentPreviewMetadata>;
  fetchLibraryDocumentBlobUrl?(id: string, versionId?: string): Promise<string>;
  reprocessLibraryDocumentExtraction?(id: string): Promise<LibraryDocumentDetails>;
  listLibraryDocumentVersions?(id: string): Promise<LibraryDocumentVersion[]>;
  uploadLibraryDocumentVersion?(
    id: string,
    file: File,
    changeNote?: string
  ): Promise<LibraryDocumentDetails>;
  restoreLibraryDocumentVersion?(id: string, versionId: string): Promise<LibraryDocumentDetails>;
  listLibraryDocumentFolders?(includeArchived?: boolean): Promise<LibraryDocumentFolder[]>;
  createLibraryDocumentFolder?(payload: {
    name: string;
    parentFolderId?: string | null;
  }): Promise<LibraryDocumentFolder>;
  updateLibraryDocumentFolder?(
    id: string,
    payload: { name?: string; archived?: boolean }
  ): Promise<LibraryDocumentFolder>;
  moveLibraryDocumentFolder?(
    id: string,
    parentFolderId: string | null
  ): Promise<LibraryDocumentFolder>;
  deleteLibraryDocumentFolder?(id: string): Promise<void>;
  listLibraryDocumentCategories?(): Promise<LibraryDocumentCategory[]>;
  createLibraryDocumentCategory?(name: string): Promise<LibraryDocumentCategory>;
  updateLibraryDocumentCategory?(id: string, name: string): Promise<LibraryDocumentCategory>;
  listLibraryDocumentReferences?(id: string): Promise<LibraryDocumentReference[]>;
  addLibraryDocumentReference?(
    id: string,
    targetType: DocumentReferenceTargetType,
    targetId: string
  ): Promise<LibraryDocumentReference>;
  deleteLibraryDocumentReference?(id: string, referenceId: string): Promise<void>;
  getLibraryStorageOverview?(): Promise<LibraryStorageOverview>;
  /* Global Search (Phase 11) */
  globalSearch?(params?: {
    q?: string;
    types?: string;
    category?: string;
    status?: string;
    from?: string;
    to?: string;
    includeArchived?: boolean;
    page?: number;
    size?: number;
    sort?: "relevance" | "date" | "title" | "updatedAt";
    recordRecent?: boolean;
  }): Promise<GlobalSearchResponse>;
  listRecentSearches?(): Promise<RecentSearchItem[]>;
  clearRecentSearches?(): Promise<void>;
  getSearchSuggestions?(): Promise<SearchSuggestionsResponse>;
  reindexGlobalSearch?(): Promise<{ indexedCount: number; durationMs: number }>;
  /* Optional Local AI (Phase 12) */
  getAiStatus?(): Promise<AiStatusResponse>;
  testAiConnection?(payload?: { ollamaEndpoint?: string; model?: string }): Promise<AiConnectionTestResponse>;
  cancelAiRequest?(requestId: string): Promise<{ requestId: string; cancelled: boolean }>;
  assistInboxItem?(itemId: string, requestId?: string): Promise<InboxAssistResponse>;
  assistDocument?(
    documentId: string,
    payload?: { mode?: "summarize" | "ask" | "extract" | "description"; question?: string; requestId?: string }
  ): Promise<DocumentAssistResponse>;
  askWorkspaceAi?(payload: { question: string; timezone?: string; requestId?: string }): Promise<NaturalLanguageAskResponse>;
  suggestDailyPlan?(payload?: { timezone?: string; requestId?: string }): Promise<PlanningAssistResponse>;
  /* Productivity Analytics (Phase 12) */
  getAnalyticsOverview?(timezone?: string): Promise<AnalyticsOverviewResponse>;
  getDailyAnalytics?(params?: { date?: string; timezone?: string }): Promise<DailyAnalyticsResponse>;
  getWeeklyAnalytics?(params?: { endDate?: string; timezone?: string }): Promise<WeeklyAnalyticsResponse>;
  getMonthlyAnalytics?(params?: { month?: string; timezone?: string }): Promise<MonthlyAnalyticsResponse>;
  getAnalyticsInsights?(timezone?: string): Promise<ProductivityInsightsResponse>;
  /* Local Workflow Automation (Phase 12) */
  getAutomationMetadata?(): Promise<AutomationMetadataResponse>;
  listAutomationRules?(): Promise<AutomationRuleItem[]>;
  createAutomationRule?(payload: SaveAutomationRulePayload): Promise<AutomationRuleItem>;
  updateAutomationRule?(id: string, payload: SaveAutomationRulePayload): Promise<AutomationRuleItem>;
  toggleAutomationRule?(id: string, enabled: boolean): Promise<AutomationRuleItem>;
  deleteAutomationRule?(id: string): Promise<void>;
  testAutomationRule?(
    id: string,
    payload?: { entityType?: string; entityId?: string; sampleAttributes?: Record<string, unknown>; dryRun?: boolean }
  ): Promise<AutomationExecutionItem>;
  listAutomationExecutions?(params?: { ruleId?: string; status?: string; page?: number; size?: number }): Promise<AdminPageResponse<AutomationExecutionItem>>;
  approveAutomationExecution?(id: string): Promise<AutomationExecutionItem>;
  rejectAutomationExecution?(id: string): Promise<AutomationExecutionItem>;
  /* Backup & Recovery (Phase 13) */
  listBackups?(): Promise<BackupRecordItem[]>;
  createBackup?(payload?: { destinationDir?: string; jobId?: string }): Promise<BackupRecordItem>;
  validateBackup?(id: string): Promise<BackupValidationResult>;
  restoreBackup?(id: string, confirmOverwrite: boolean): Promise<BackupRestoreResult>;
  deleteBackup?(id: string): Promise<void>;
  applyBackupRetention?(): Promise<{ deletedCount: number; deletedIds: string[] }>;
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

export interface DashboardPersonalAdminPreviewItem {
  id: string;
  obligationType: string;
  title: string;
  provider: string;
  date: string | null;
  daysRemaining: number;
  status: string;
  amountMinor: number | null;
  currency: string | null;
  minorUnitScale: number | null;
}

export interface DashboardPersonalAdminSnapshot {
  totalActiveObligations: number;
  billsDueSoon: number;
  upcomingSubscriptionRenewals: number;
  insuranceRenewals: number;
  expiringWarranties: number;
  expiringDocuments: number;
  overdueObligations: number;
  upcomingItems: DashboardPersonalAdminPreviewItem[];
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
  personalAdminSnapshot?: DashboardPersonalAdminSnapshot;
  degradedSections: string[];
}

/* Personal Admin (Phase 9) */
export type BillingFrequency =
  | "WEEKLY"
  | "MONTHLY"
  | "QUARTERLY"
  | "HALF_YEARLY"
  | "YEARLY"
  | "CUSTOM";

export interface AdminPageResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface AdminBillItem {
  id: string;
  title: string;
  provider: string;
  category: string;
  amountMinor: number;
  currency: string;
  billingFrequency: BillingFrequency;
  customIntervalDays: number | null;
  billingDate: string | null;
  dueDate: string;
  status: "UPCOMING" | "PAID" | "CANCELLED";
  effectiveStatus: "UPCOMING" | "DUE" | "PAID" | "OVERDUE" | "CANCELLED";
  daysUntilDue: number;
  paymentMethod: string;
  notes: string;
  attachmentId: string | null;
  documentReference: string;
  linkedCommitmentId: string | null;
  linkedReminderId: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface CreateAdminBillPayload {
  title: string;
  provider?: string;
  category?: string;
  amountMinor: number;
  currency?: string;
  billingFrequency?: BillingFrequency;
  customIntervalDays?: number | null;
  billingDate?: string | null;
  dueDate: string;
  paymentMethod?: string;
  notes?: string;
  attachmentId?: string | null;
  documentReference?: string;
}

export interface UpdateAdminBillPayload extends Partial<CreateAdminBillPayload> {
  status?: "UPCOMING" | "PAID" | "CANCELLED";
  clearBillingDate?: boolean;
  clearAttachmentId?: boolean;
}

export interface BillPaymentItem {
  id: string;
  billId: string;
  paymentDate: string;
  amountPaidMinor: number;
  currency: string;
  referenceId: string;
  paymentMethod: string;
  notes: string;
  createdAt: string;
}

export interface RecordBillPaymentPayload {
  paymentDate?: string;
  amountPaidMinor?: number;
  currency?: string;
  referenceId?: string;
  paymentMethod?: string;
  notes?: string;
  advanceToNextCycle?: boolean;
}

export interface RecordBillPaymentResponse {
  payment: BillPaymentItem;
  bill: AdminBillItem;
}

export interface AdminSubscriptionItem {
  id: string;
  name: string;
  provider: string;
  category: string;
  costMinor: number;
  currency: string;
  billingFrequency: BillingFrequency;
  customIntervalDays: number | null;
  monthlyEquivalentMinor: number;
  annualEquivalentMinor: number;
  startDate: string;
  nextRenewalDate: string | null;
  cancellationDate: string | null;
  autoRenew: boolean;
  status: "ACTIVE" | "CANCELLED";
  renewalApproaching: boolean;
  daysUntilRenewal: number | null;
  websiteUrl: string;
  notes: string;
  linkedCommitmentId: string | null;
  linkedReminderId: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface CurrencyCostSummary {
  currency: string;
  minorUnitDigits: number;
  activeCount: number;
  monthlyEquivalentMinor: number;
  annualEquivalentMinor: number;
}

export interface AdminSubscriptionListResponse extends AdminPageResponse<AdminSubscriptionItem> {
  costSummaries: CurrencyCostSummary[];
}

export interface CreateAdminSubscriptionPayload {
  name: string;
  provider?: string;
  category?: string;
  costMinor: number;
  currency?: string;
  billingFrequency?: BillingFrequency;
  customIntervalDays?: number | null;
  startDate?: string;
  nextRenewalDate?: string | null;
  autoRenew?: boolean;
  websiteUrl?: string;
  notes?: string;
}

export interface UpdateAdminSubscriptionPayload extends Partial<CreateAdminSubscriptionPayload> {
  status?: "ACTIVE" | "CANCELLED";
  cancellationDate?: string | null;
  clearNextRenewalDate?: boolean;
  clearCancellationDate?: boolean;
}

export type InsuranceCoverageType = "HEALTH" | "VEHICLE" | "LIFE" | "TRAVEL" | "HOME" | "OTHER";

export interface AdminInsurancePolicyItem {
  id: string;
  policyName: string;
  provider: string;
  policyNumber: string;
  maskedPolicyNumber: string;
  coverageType: InsuranceCoverageType;
  premiumMinor: number;
  currency: string;
  startDate: string;
  expirationDate: string;
  renewalFrequency: BillingFrequency;
  customIntervalDays: number | null;
  status: "ACTIVE" | "CANCELLED";
  effectiveStatus: "ACTIVE" | "EXPIRING_SOON" | "EXPIRED" | "CANCELLED";
  daysUntilExpiration: number;
  notes: string;
  attachmentId: string | null;
  documentReference: string;
  linkedCommitmentId: string | null;
  linkedReminderId: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface CreateAdminInsurancePayload {
  policyName: string;
  provider?: string;
  policyNumber?: string;
  coverageType?: InsuranceCoverageType;
  premiumMinor: number;
  currency?: string;
  startDate: string;
  expirationDate: string;
  renewalFrequency?: BillingFrequency;
  customIntervalDays?: number | null;
  notes?: string;
  attachmentId?: string | null;
  documentReference?: string;
}

export interface UpdateAdminInsurancePayload extends Partial<CreateAdminInsurancePayload> {
  status?: "ACTIVE" | "CANCELLED";
  clearAttachmentId?: boolean;
}

export interface AdminWarrantyItem {
  id: string;
  productName: string;
  brand: string;
  model: string;
  serialNumber: string;
  purchaseDate: string;
  purchasePriceMinor: number | null;
  currency: string | null;
  warrantyStartDate: string;
  warrantyExpirationDate: string;
  warrantyDurationDays: number;
  effectiveStatus: "ACTIVE" | "EXPIRING_SOON" | "EXPIRED" | "CANCELLED";
  daysUntilExpiration: number;
  seller: string;
  attachmentId: string | null;
  receiptReference: string;
  notes: string;
  linkedReminderId: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface CreateAdminWarrantyPayload {
  productName: string;
  brand?: string;
  model?: string;
  serialNumber?: string;
  purchaseDate: string;
  purchasePriceMinor?: number | null;
  currency?: string | null;
  warrantyStartDate: string;
  warrantyExpirationDate: string;
  seller?: string;
  attachmentId?: string | null;
  receiptReference?: string;
  notes?: string;
}

export interface UpdateAdminWarrantyPayload extends Partial<CreateAdminWarrantyPayload> {
  clearPurchasePrice?: boolean;
  clearAttachmentId?: boolean;
}

export type ExpiringDocumentCategory =
  | "DRIVING_LICENCE"
  | "PASSPORT"
  | "VEHICLE_REGISTRATION"
  | "IDENTITY"
  | "CERTIFICATE"
  | "MEMBERSHIP"
  | "OTHER";

export interface AdminExpiringDocumentItem {
  id: string;
  documentName: string;
  documentCategory: ExpiringDocumentCategory;
  issuingAuthority: string;
  documentNumber: string;
  maskedDocumentNumber: string;
  issueDate: string | null;
  expirationDate: string;
  effectiveStatus: "ACTIVE" | "EXPIRING_SOON" | "EXPIRED" | "CANCELLED";
  daysUntilExpiration: number;
  attachmentId: string | null;
  documentReference: string;
  notes: string;
  linkedReminderId: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface CreateAdminExpiringDocumentPayload {
  documentName: string;
  documentCategory?: ExpiringDocumentCategory;
  issuingAuthority?: string;
  documentNumber?: string;
  issueDate?: string | null;
  expirationDate: string;
  attachmentId?: string | null;
  documentReference?: string;
  notes?: string;
}

export interface UpdateAdminExpiringDocumentPayload
  extends Partial<CreateAdminExpiringDocumentPayload> {
  clearIssueDate?: boolean;
  clearAttachmentId?: boolean;
}

export interface ObligationTimelineItem {
  id: string;
  section: "BILL" | "SUBSCRIPTION" | "INSURANCE" | "WARRANTY" | "DOCUMENT";
  title: string;
  subtitle: string;
  targetDate: string;
  daysRemaining: number;
  statusLabel: string;
  overdue: boolean;
  amountMinor: number | null;
  currency: string | null;
}

export interface PersonalAdminOverview {
  defaultCurrency: string;
  timezone: string;
  totalActiveObligations: number;
  billsDueSoon: number;
  overdueBills: number;
  upcomingSubscriptionRenewals: number;
  insuranceRenewalsSoon: number;
  expiringWarranties: number;
  expiringDocuments: number;
  overdueObligations: number;
  subscriptionCostSummaries: CurrencyCostSummary[];
  upcomingTimeline: ObligationTimelineItem[];
}

/* Documents & Personal Knowledge (Phase 10) */
export type DocumentReferenceTargetType =
  | "TASK"
  | "COMMITMENT"
  | "BILL"
  | "SUBSCRIPTION"
  | "INSURANCE"
  | "WARRANTY"
  | "EXPIRING_DOCUMENT"
  | "INBOX_ITEM";

export interface LibraryDocumentFolder {
  id: string;
  name: string;
  parentFolderId: string | null;
  documentCount: number;
  archivedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface LibraryDocumentCategory {
  id: string;
  name: string;
  system: boolean;
  documentCount: number;
  createdAt: string;
  updatedAt: string;
}

export interface LibraryDocumentVersion {
  id: string;
  documentId: string;
  versionNumber: number;
  originalFilename: string;
  storageRef: string;
  mimeType: string;
  fileExtension: string;
  fileSizeBytes: number;
  sha256Checksum: string;
  pageCount: number | null;
  changeNote: string;
  current: boolean;
  createdAt: string;
}

export interface LibraryDocumentExtractionInfo {
  documentId: string;
  versionId: string | null;
  status: "NOT_APPLICABLE" | "COMPLETED" | "NEEDS_OCR" | "FAILED";
  method: "DIRECT_TEXT" | "PDFBOX_TEXT" | "TESSERACT_OCR" | "NONE";
  extractedText: string;
  extractedTextLength: number;
  pageCount: number | null;
  errorCode: string | null;
  errorMessage: string | null;
  extractedAt: string | null;
  updatedAt: string;
}

export interface LibraryDocumentReference {
  id: string;
  documentId: string;
  targetType: DocumentReferenceTargetType;
  targetId: string;
  targetLabel: string;
  createdAt: string;
}

export interface LibraryDocumentAuditEntry {
  id: string;
  documentId: string;
  action: string;
  summary: string;
  createdAt: string;
}

export interface LibraryDocumentSummary {
  id: string;
  displayName: string;
  description: string;
  folderId: string | null;
  folderName: string | null;
  categoryId: string | null;
  categoryName: string | null;
  currentVersionId: string;
  currentVersionNumber: number;
  originalFilename: string;
  mimeType: string;
  fileExtension: string;
  fileSizeBytes: number;
  sha256Checksum: string;
  pageCount: number | null;
  sourceType: "IMPORT" | "INBOX" | "MANUAL";
  sourceInboxItemId: string | null;
  starred: boolean;
  previewable: boolean;
  extractionStatus: "NOT_APPLICABLE" | "COMPLETED" | "NEEDS_OCR" | "FAILED";
  tags: string[];
  referenceCount: number;
  lastAccessedAt: string | null;
  archivedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface LibraryDocumentDetails {
  summary: LibraryDocumentSummary;
  extraction: LibraryDocumentExtractionInfo;
  versions: LibraryDocumentVersion[];
  references: LibraryDocumentReference[];
  auditLog: LibraryDocumentAuditEntry[];
}

export interface ImportDocumentOutcome {
  duplicateDetected: boolean;
  existingDocument: LibraryDocumentSummary | null;
  createdDocument: LibraryDocumentDetails | null;
}

export interface LibraryDocumentPreviewMetadata {
  documentId: string;
  displayName: string;
  mimeType: string;
  fileExtension: string;
  fileSizeBytes: number;
  pageCount: number | null;
  previewable: boolean;
  previewKind: "PDF" | "IMAGE" | "TEXT" | "UNSUPPORTED";
  textContent: string | null;
  extractedText: string;
  importedAt: string;
}

export interface LibraryStorageOverview {
  totalDocuments: number;
  totalVersions: number;
  totalStorageBytes: number;
  activeDocuments: number;
  archivedDocuments: number;
  starredDocuments: number;
  duplicateChecksumGroups: number;
  duplicateExtraBytes: number;
  logicalStorageLocation: string;
  storageScopeNote: string;
  byFileType: Array<{
    fileExtension: string;
    mimeType: string;
    documentCount: number;
    totalBytes: number;
  }>;
  byCategory: Array<{
    categoryId: string;
    categoryName: string;
    documentCount: number;
    totalBytes: number;
  }>;
}

/* Global Search (Phase 11) */
export type GlobalSearchEntityType =
  | "TASK"
  | "COMMITMENT"
  | "CALENDAR_EVENT"
  | "REMINDER"
  | "INBOX_ITEM"
  | "DOCUMENT"
  | "BILL"
  | "SUBSCRIPTION"
  | "INSURANCE"
  | "WARRANTY"
  | "EXPIRING_DOCUMENT";

export interface GlobalSearchResultItem {
  entityId: string;
  entityType: GlobalSearchEntityType;
  title: string;
  snippet: string;
  category: string;
  status: string;
  relevantDate: string | null;
  archived: boolean;
  routeId: string;
  updatedAt: string;
}

export interface GlobalSearchResponse {
  query: string;
  results: AdminPageResponse<GlobalSearchResultItem>;
  latencyMs: number;
}

export interface RecentSearchItem {
  id: string;
  queryText: string;
  lastUsedAt: string;
  useCount: number;
}

export interface SearchSuggestionsResponse {
  recentItems: GlobalSearchResultItem[];
  categories: string[];
}

/* Optional Local AI (Phase 12) */
export interface AiStatusResponse {
  enabled: boolean;
  provider: string;
  available: boolean;
  reachable: boolean;
  endpoint: string;
  selectedModel: string;
  availableModels: string[];
  message: string;
}

export interface AiConnectionTestResponse {
  reachable: boolean;
  modelAvailable: boolean;
  endpoint: string;
  selectedModel: string;
  availableModels: string[];
  latencyMs: number;
  message: string;
}

export interface InboxAssistResponse {
  aiEnabled: boolean;
  available: boolean;
  requestId: string;
  summary: string;
  suggestedClassification: string;
  suggestedCategory: string;
  suggestedCommitmentType: string;
  suggestedTasks: Array<{ title: string; priority: string; dueDate: string }>;
  suggestedDeadlines: Array<{ label: string; date: string }>;
  requiresApproval: boolean;
  disclaimer: string;
  message: string;
}

export interface DocumentAssistResponse {
  aiEnabled: boolean;
  available: boolean;
  requestId: string;
  mode: string;
  summary: string;
  answer: string;
  suggestedDescription: string;
  keyPoints: string[];
  disclaimer: string;
  message: string;
}

export interface NaturalLanguageAskResponse {
  aiEnabled: boolean;
  available: boolean;
  requestId: string;
  question: string;
  answer: string;
  referencedSources: string[];
  disclaimer: string;
  message: string;
}

export interface PlanningAssistResponse {
  aiEnabled: boolean;
  available: boolean;
  requestId: string;
  dailyPriorities: string[];
  taskOrdering: string[];
  scheduleImprovements: string[];
  potentialConflicts: string[];
  durationSuggestions: Array<{ taskTitle: string; suggestedMinutes: number; rationale: string }>;
  requiresApproval: boolean;
  disclaimer: string;
  message: string;
}

/* Productivity Analytics (Phase 12) */
export interface AnalyticsOverviewResponse {
  timezone: string;
  totalTasks: number;
  completedTasks: number;
  pendingTasks: number;
  overdueTasks: number;
  completionPercentage: number;
  activeCommitments: number;
  upcomingObligations: number;
  hasData: boolean;
}

export interface DailyAnalyticsResponse {
  date: string;
  timezone: string;
  tasksCompletedToday: number;
  tasksCreatedToday: number;
  tasksOverdueToday: number;
  commitmentsDueToday: number;
  completionRate: number;
  hasData: boolean;
}

export interface AnalyticsTrendPoint {
  date: string;
  label: string;
  tasksCompleted: number;
  tasksCreated: number;
  overdueTasks: number;
  commitmentsCompleted: number;
}

export interface WeeklyAnalyticsResponse {
  fromDate: string;
  toDate: string;
  timezone: string;
  totalCompleted: number;
  totalCreated: number;
  totalCommitmentsCompleted: number;
  days: AnalyticsTrendPoint[];
  hasData: boolean;
}

export interface MonthlyAnalyticsResponse {
  month: string;
  fromDate: string;
  toDate: string;
  timezone: string;
  tasksCompleted: number;
  tasksCreated: number;
  completionPercentage: number;
  outstandingCommitments: number;
  previousMonthCompleted: number;
  changeVsPreviousMonthPercent: number;
  weeklyTrend: AnalyticsTrendPoint[];
  hasData: boolean;
}

export interface ProductivityInsightsResponse {
  timezone: string;
  sufficientData: boolean;
  mostProductiveDay: string | null;
  mostProductiveDayCount: number;
  averageCompletionHours: number | null;
  frequentlyOverdueCategories: Array<{ categoryName: string; count: number }>;
  workloadDistribution: Array<{ priority: string; count: number }>;
  trendSummary: string;
  emptyStateMessage: string | null;
}

/* Local Workflow Automation (Phase 12) */
export interface AutomationCondition {
  field: string;
  operator: string;
  value: string;
}

export interface AutomationAction {
  type: string;
  params: Record<string, string>;
}

export interface AutomationRuleItem {
  id: string;
  name: string;
  description: string;
  enabled: boolean;
  triggerType: string;
  conditions: AutomationCondition[];
  actions: AutomationAction[];
  requiresApproval: boolean;
  executionCount: number;
  lastExecutedAt: string | null;
  lastStatus: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface SaveAutomationRulePayload {
  name: string;
  description?: string;
  enabled?: boolean;
  triggerType: string;
  conditions?: AutomationCondition[];
  actions: AutomationAction[];
  requiresApproval?: boolean;
}

export interface AutomationExecutionItem {
  id: string;
  ruleId: string;
  ruleName: string;
  triggerType: string;
  triggerEntityType: string;
  triggerEntityId: string;
  idempotencyKey: string | null;
  mode: "AUTOMATIC" | "MANUAL_TEST" | "APPROVAL_CONFIRMED";
  status: "SUCCEEDED" | "PENDING_APPROVAL" | "FAILED" | "SKIPPED" | "REJECTED";
  actionsSummary: string[];
  errorMessage: string | null;
  startedAt: string;
  completedAt: string | null;
}

export interface AutomationMetadataResponse {
  triggers: string[];
  conditionFields: string[];
  conditionOperators: string[];
  actions: string[];
}

/* Backup & Recovery (Phase 13) */
export interface BackupRecordItem {
  id: string;
  fileName: string;
  filePath: string;
  byteSize: number;
  sha256: string;
  triggerType: string;
  status: string;
  errorMessage: string | null;
  createdAt: string;
  fileExists: boolean;
}

export interface BackupValidationResult {
  valid: boolean;
  backupId: string;
  schemaVersion: string;
  appVersion: string;
  verifiedFileCount: number;
  totalBytes: number;
  archiveChecksumOk: boolean;
  dbIntegrityOk: boolean;
  foreignKeysOk: boolean;
  errors: string[];
}

export interface BackupRestoreResult {
  restored: boolean;
  restoredBackupId: string;
  preRestoreSnapshotId: string;
  dbIntegrityOk: boolean;
  foreignKeysOk: boolean;
  reindexedSearchCount: number;
  message: string;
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
  ai: {
    enabled: false,
    provider: "none",
    ollamaEndpoint: "http://127.0.0.1:11434",
    model: "",
    timeoutSeconds: 30,
  },
  backup: {
    autoBackupEnabled: false,
    schedule: "weekly",
    maxBackups: 10,
    retentionDays: 30,
    destinationDir: "",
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
    /* Personal Admin (Phase 9) */
    getPersonalAdminOverview: (timezone) => {
      const qs = timezone ? `?timezone=${encodeURIComponent(timezone)}` : "";
      return requestJson<PersonalAdminOverview>(`/api/v1/personal-admin/overview${qs}`);
    },
    listAdminBills: (params = {}) => {
      const qs = new URLSearchParams();
      for (const [k, v] of Object.entries(params)) {
        if (v !== undefined && v !== "") qs.set(k, String(v));
      }
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<AdminPageResponse<AdminBillItem>>(`/api/v1/personal-admin/bills${s}`);
    },
    createAdminBill: (payload) =>
      requestJson<AdminBillItem>("/api/v1/personal-admin/bills", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    updateAdminBill: (id, payload) =>
      requestJson<AdminBillItem>(`/api/v1/personal-admin/bills/${encodeURIComponent(id)}`, {
        method: "PATCH",
        body: JSON.stringify(payload),
      }),
    deleteAdminBill: async (id) => {
      const resp = await fetch(
        `${normalizedBase}/api/v1/personal-admin/bills/${encodeURIComponent(id)}`,
        { method: "DELETE", headers: { "X-DayFlow-Token": token }, credentials: "omit" }
      );
      if (!resp.ok) throw await parseError(resp);
    },
    recordAdminBillPayment: (billId, payload) =>
      requestJson<RecordBillPaymentResponse>(
        `/api/v1/personal-admin/bills/${encodeURIComponent(billId)}/payments`,
        { method: "POST", body: JSON.stringify(payload) }
      ),
    listAdminBillPayments: (billId) =>
      requestJson<BillPaymentItem[]>(
        `/api/v1/personal-admin/bills/${encodeURIComponent(billId)}/payments`
      ),
    listAdminSubscriptions: (params = {}) => {
      const qs = new URLSearchParams();
      for (const [k, v] of Object.entries(params)) {
        if (v !== undefined && v !== "") qs.set(k, String(v));
      }
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<AdminSubscriptionListResponse>(
        `/api/v1/personal-admin/subscriptions${s}`
      );
    },
    createAdminSubscription: (payload) =>
      requestJson<AdminSubscriptionItem>("/api/v1/personal-admin/subscriptions", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    updateAdminSubscription: (id, payload) =>
      requestJson<AdminSubscriptionItem>(
        `/api/v1/personal-admin/subscriptions/${encodeURIComponent(id)}`,
        { method: "PATCH", body: JSON.stringify(payload) }
      ),
    deleteAdminSubscription: async (id) => {
      const resp = await fetch(
        `${normalizedBase}/api/v1/personal-admin/subscriptions/${encodeURIComponent(id)}`,
        { method: "DELETE", headers: { "X-DayFlow-Token": token }, credentials: "omit" }
      );
      if (!resp.ok) throw await parseError(resp);
    },
    listAdminInsurance: (params = {}) => {
      const qs = new URLSearchParams();
      for (const [k, v] of Object.entries(params)) {
        if (v !== undefined && v !== "") qs.set(k, String(v));
      }
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<AdminPageResponse<AdminInsurancePolicyItem>>(
        `/api/v1/personal-admin/insurance${s}`
      );
    },
    createAdminInsurance: (payload) =>
      requestJson<AdminInsurancePolicyItem>("/api/v1/personal-admin/insurance", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    updateAdminInsurance: (id, payload) =>
      requestJson<AdminInsurancePolicyItem>(
        `/api/v1/personal-admin/insurance/${encodeURIComponent(id)}`,
        { method: "PATCH", body: JSON.stringify(payload) }
      ),
    deleteAdminInsurance: async (id) => {
      const resp = await fetch(
        `${normalizedBase}/api/v1/personal-admin/insurance/${encodeURIComponent(id)}`,
        { method: "DELETE", headers: { "X-DayFlow-Token": token }, credentials: "omit" }
      );
      if (!resp.ok) throw await parseError(resp);
    },
    listAdminWarranties: (params = {}) => {
      const qs = new URLSearchParams();
      for (const [k, v] of Object.entries(params)) {
        if (v !== undefined && v !== "") qs.set(k, String(v));
      }
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<AdminPageResponse<AdminWarrantyItem>>(
        `/api/v1/personal-admin/warranties${s}`
      );
    },
    createAdminWarranty: (payload) =>
      requestJson<AdminWarrantyItem>("/api/v1/personal-admin/warranties", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    updateAdminWarranty: (id, payload) =>
      requestJson<AdminWarrantyItem>(
        `/api/v1/personal-admin/warranties/${encodeURIComponent(id)}`,
        { method: "PATCH", body: JSON.stringify(payload) }
      ),
    deleteAdminWarranty: async (id) => {
      const resp = await fetch(
        `${normalizedBase}/api/v1/personal-admin/warranties/${encodeURIComponent(id)}`,
        { method: "DELETE", headers: { "X-DayFlow-Token": token }, credentials: "omit" }
      );
      if (!resp.ok) throw await parseError(resp);
    },
    listAdminExpiringDocuments: (params = {}) => {
      const qs = new URLSearchParams();
      for (const [k, v] of Object.entries(params)) {
        if (v !== undefined && v !== "") qs.set(k, String(v));
      }
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<AdminPageResponse<AdminExpiringDocumentItem>>(
        `/api/v1/personal-admin/expiring-documents${s}`
      );
    },
    createAdminExpiringDocument: (payload) =>
      requestJson<AdminExpiringDocumentItem>("/api/v1/personal-admin/expiring-documents", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    updateAdminExpiringDocument: (id, payload) =>
      requestJson<AdminExpiringDocumentItem>(
        `/api/v1/personal-admin/expiring-documents/${encodeURIComponent(id)}`,
        { method: "PATCH", body: JSON.stringify(payload) }
      ),
    deleteAdminExpiringDocument: async (id) => {
      const resp = await fetch(
        `${normalizedBase}/api/v1/personal-admin/expiring-documents/${encodeURIComponent(id)}`,
        { method: "DELETE", headers: { "X-DayFlow-Token": token }, credentials: "omit" }
      );
      if (!resp.ok) throw await parseError(resp);
    },
    /* Documents & Personal Knowledge (Phase 10) */
    listLibraryDocuments: (params = {}) => {
      const qs = new URLSearchParams();
      for (const [k, v] of Object.entries(params)) {
        if (v !== undefined && v !== "") qs.set(k, String(v));
      }
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<AdminPageResponse<LibraryDocumentSummary>>(`/api/v1/documents${s}`);
    },
    searchLibraryDocuments: (params) => {
      const qs = new URLSearchParams();
      if (params.q) qs.set("q", params.q);
      if (params.categoryId) qs.set("categoryId", params.categoryId);
      if (params.folderId) qs.set("folderId", params.folderId);
      if (params.fileExtension) qs.set("fileExtension", params.fileExtension);
      if (params.page !== undefined) qs.set("page", String(params.page));
      if (params.size !== undefined) qs.set("size", String(params.size));
      return requestJson<AdminPageResponse<LibraryDocumentSummary>>(
        `/api/v1/documents/search?${qs.toString()}`
      );
    },
    importLibraryDocument: (file, opts = {}) => {
      const form = new FormData();
      form.append("file", file);
      const qs = new URLSearchParams();
      if (opts.displayName) qs.set("displayName", opts.displayName);
      if (opts.description) qs.set("description", opts.description);
      if (opts.folderId) qs.set("folderId", opts.folderId);
      if (opts.categoryId) qs.set("categoryId", opts.categoryId);
      if (opts.allowDuplicate) qs.set("allowDuplicate", "true");
      if (opts.tags) {
        for (const t of opts.tags) qs.append("tags", t);
      }
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<ImportDocumentOutcome>(`/api/v1/documents${s}`, {
        method: "POST",
        body: form,
      });
    },
    importLibraryDocumentFromInbox: (inboxItemId, opts = {}) =>
      requestJson<LibraryDocumentDetails>(
        `/api/v1/documents/import-from-inbox/${encodeURIComponent(inboxItemId)}`,
        { method: "POST", body: JSON.stringify(opts) }
      ),
    getLibraryDocumentDetails: (id, recordAccess = false) =>
      requestJson<LibraryDocumentDetails>(
        `/api/v1/documents/${encodeURIComponent(id)}?recordAccess=${recordAccess}`
      ),
    updateLibraryDocumentMetadata: (id, payload) =>
      requestJson<LibraryDocumentDetails>(`/api/v1/documents/${encodeURIComponent(id)}`, {
        method: "PATCH",
        body: JSON.stringify(payload),
      }),
    deleteLibraryDocument: async (id) => {
      const resp = await fetch(`${normalizedBase}/api/v1/documents/${encodeURIComponent(id)}`, {
        method: "DELETE",
        headers: { "X-DayFlow-Token": token },
        credentials: "omit",
      });
      if (!resp.ok) throw await parseError(resp);
    },
    archiveLibraryDocument: (id) =>
      requestJson<LibraryDocumentDetails>(
        `/api/v1/documents/${encodeURIComponent(id)}/archive`,
        { method: "POST" }
      ),
    restoreLibraryDocument: (id) =>
      requestJson<LibraryDocumentDetails>(
        `/api/v1/documents/${encodeURIComponent(id)}/restore`,
        { method: "POST" }
      ),
    starLibraryDocument: (id) =>
      requestJson<LibraryDocumentDetails>(`/api/v1/documents/${encodeURIComponent(id)}/star`, {
        method: "POST",
      }),
    unstarLibraryDocument: (id) =>
      requestJson<LibraryDocumentDetails>(`/api/v1/documents/${encodeURIComponent(id)}/star`, {
        method: "DELETE",
      }),
    getLibraryDocumentPreview: (id) =>
      requestJson<LibraryDocumentPreviewMetadata>(
        `/api/v1/documents/${encodeURIComponent(id)}/preview`
      ),
    fetchLibraryDocumentBlobUrl: async (id, versionId) => {
      const qs = versionId ? `?versionId=${encodeURIComponent(versionId)}` : "";
      const resp = await fetch(
        `${normalizedBase}/api/v1/documents/${encodeURIComponent(id)}/content${qs}`,
        { headers: { "X-DayFlow-Token": token }, credentials: "omit" }
      );
      if (!resp.ok) throw await parseError(resp);
      const blob = await resp.blob();
      return URL.createObjectURL(blob);
    },
    reprocessLibraryDocumentExtraction: (id) =>
      requestJson<LibraryDocumentDetails>(
        `/api/v1/documents/${encodeURIComponent(id)}/extract`,
        { method: "POST" }
      ),
    listLibraryDocumentVersions: (id) =>
      requestJson<LibraryDocumentVersion[]>(
        `/api/v1/documents/${encodeURIComponent(id)}/versions`
      ),
    uploadLibraryDocumentVersion: (id, file, changeNote) => {
      const form = new FormData();
      form.append("file", file);
      const qs = changeNote ? `?changeNote=${encodeURIComponent(changeNote)}` : "";
      return requestJson<LibraryDocumentDetails>(
        `/api/v1/documents/${encodeURIComponent(id)}/versions${qs}`,
        { method: "POST", body: form }
      );
    },
    restoreLibraryDocumentVersion: (id, versionId) =>
      requestJson<LibraryDocumentDetails>(
        `/api/v1/documents/${encodeURIComponent(id)}/versions/${encodeURIComponent(versionId)}/restore`,
        { method: "POST" }
      ),
    listLibraryDocumentFolders: (includeArchived = false) =>
      requestJson<LibraryDocumentFolder[]>(
        `/api/v1/documents/folders?includeArchived=${includeArchived}`
      ),
    createLibraryDocumentFolder: (payload) =>
      requestJson<LibraryDocumentFolder>("/api/v1/documents/folders", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    updateLibraryDocumentFolder: (id, payload) =>
      requestJson<LibraryDocumentFolder>(
        `/api/v1/documents/folders/${encodeURIComponent(id)}`,
        { method: "PATCH", body: JSON.stringify(payload) }
      ),
    moveLibraryDocumentFolder: (id, parentFolderId) =>
      requestJson<LibraryDocumentFolder>(
        `/api/v1/documents/folders/${encodeURIComponent(id)}/move`,
        { method: "POST", body: JSON.stringify({ parentFolderId }) }
      ),
    deleteLibraryDocumentFolder: async (id) => {
      const resp = await fetch(
        `${normalizedBase}/api/v1/documents/folders/${encodeURIComponent(id)}`,
        { method: "DELETE", headers: { "X-DayFlow-Token": token }, credentials: "omit" }
      );
      if (!resp.ok) throw await parseError(resp);
    },
    listLibraryDocumentCategories: () =>
      requestJson<LibraryDocumentCategory[]>("/api/v1/documents/categories"),
    createLibraryDocumentCategory: (name) =>
      requestJson<LibraryDocumentCategory>("/api/v1/documents/categories", {
        method: "POST",
        body: JSON.stringify({ name }),
      }),
    updateLibraryDocumentCategory: (id, name) =>
      requestJson<LibraryDocumentCategory>(
        `/api/v1/documents/categories/${encodeURIComponent(id)}`,
        { method: "PATCH", body: JSON.stringify({ name }) }
      ),
    listLibraryDocumentReferences: (id) =>
      requestJson<LibraryDocumentReference[]>(
        `/api/v1/documents/${encodeURIComponent(id)}/references`
      ),
    addLibraryDocumentReference: (id, targetType, targetId) =>
      requestJson<LibraryDocumentReference>(
        `/api/v1/documents/${encodeURIComponent(id)}/references`,
        { method: "POST", body: JSON.stringify({ targetType, targetId }) }
      ),
    deleteLibraryDocumentReference: async (id, referenceId) => {
      const resp = await fetch(
        `${normalizedBase}/api/v1/documents/${encodeURIComponent(id)}/references/${encodeURIComponent(referenceId)}`,
        { method: "DELETE", headers: { "X-DayFlow-Token": token }, credentials: "omit" }
      );
      if (!resp.ok) throw await parseError(resp);
    },
    getLibraryStorageOverview: () =>
      requestJson<LibraryStorageOverview>("/api/v1/documents/storage"),
    /* Global Search (Phase 11) */
    globalSearch: (params = {}) => {
      const qs = new URLSearchParams();
      for (const [k, v] of Object.entries(params)) {
        if (v !== undefined && v !== "") qs.set(k, String(v));
      }
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<GlobalSearchResponse>(`/api/v1/search${s}`);
    },
    listRecentSearches: () => requestJson<RecentSearchItem[]>("/api/v1/search/recent"),
    clearRecentSearches: async () => {
      const resp = await fetch(`${normalizedBase}/api/v1/search/recent`, {
        method: "DELETE",
        headers: { "X-DayFlow-Token": token },
        credentials: "omit",
      });
      if (!resp.ok) throw await parseError(resp);
    },
    getSearchSuggestions: () =>
      requestJson<SearchSuggestionsResponse>("/api/v1/search/suggestions"),
    reindexGlobalSearch: () =>
      requestJson<{ indexedCount: number; durationMs: number }>("/api/v1/search/reindex", {
        method: "POST",
      }),
    /* Optional Local AI (Phase 12) */
    getAiStatus: () => requestJson<AiStatusResponse>("/api/v1/ai/status"),
    testAiConnection: (payload = {}) =>
      requestJson<AiConnectionTestResponse>("/api/v1/ai/test-connection", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    cancelAiRequest: (requestId) =>
      requestJson<{ requestId: string; cancelled: boolean }>(
        `/api/v1/ai/cancel/${encodeURIComponent(requestId)}`,
        { method: "POST" }
      ),
    assistInboxItem: (itemId, requestId) =>
      requestJson<InboxAssistResponse>(
        `/api/v1/ai/inbox/${encodeURIComponent(itemId)}/assist${requestId ? `?requestId=${encodeURIComponent(requestId)}` : ""}`,
        { method: "POST" }
      ),
    assistDocument: (documentId, payload = {}) =>
      requestJson<DocumentAssistResponse>(
        `/api/v1/ai/documents/${encodeURIComponent(documentId)}/assist`,
        { method: "POST", body: JSON.stringify(payload) }
      ),
    askWorkspaceAi: (payload) =>
      requestJson<NaturalLanguageAskResponse>("/api/v1/ai/ask", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    suggestDailyPlan: (payload = {}) =>
      requestJson<PlanningAssistResponse>("/api/v1/ai/plan", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    /* Productivity Analytics (Phase 12) */
    getAnalyticsOverview: (timezone) =>
      requestJson<AnalyticsOverviewResponse>(
        `/api/v1/analytics/overview${timezone ? `?timezone=${encodeURIComponent(timezone)}` : ""}`
      ),
    getDailyAnalytics: (params = {}) => {
      const qs = new URLSearchParams();
      if (params.date) qs.set("date", params.date);
      if (params.timezone) qs.set("timezone", params.timezone);
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<DailyAnalyticsResponse>(`/api/v1/analytics/daily${s}`);
    },
    getWeeklyAnalytics: (params = {}) => {
      const qs = new URLSearchParams();
      if (params.endDate) qs.set("endDate", params.endDate);
      if (params.timezone) qs.set("timezone", params.timezone);
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<WeeklyAnalyticsResponse>(`/api/v1/analytics/weekly${s}`);
    },
    getMonthlyAnalytics: (params = {}) => {
      const qs = new URLSearchParams();
      if (params.month) qs.set("month", params.month);
      if (params.timezone) qs.set("timezone", params.timezone);
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<MonthlyAnalyticsResponse>(`/api/v1/analytics/monthly${s}`);
    },
    getAnalyticsInsights: (timezone) =>
      requestJson<ProductivityInsightsResponse>(
        `/api/v1/analytics/insights${timezone ? `?timezone=${encodeURIComponent(timezone)}` : ""}`
      ),
    /* Local Workflow Automation (Phase 12) */
    getAutomationMetadata: () => requestJson<AutomationMetadataResponse>("/api/v1/automations/metadata"),
    listAutomationRules: () => requestJson<AutomationRuleItem[]>("/api/v1/automations/rules"),
    createAutomationRule: (payload) =>
      requestJson<AutomationRuleItem>("/api/v1/automations/rules", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    updateAutomationRule: (id, payload) =>
      requestJson<AutomationRuleItem>(`/api/v1/automations/rules/${encodeURIComponent(id)}`, {
        method: "PATCH",
        body: JSON.stringify(payload),
      }),
    toggleAutomationRule: (id, enabled) =>
      requestJson<AutomationRuleItem>(`/api/v1/automations/rules/${encodeURIComponent(id)}/toggle`, {
        method: "POST",
        body: JSON.stringify({ enabled }),
      }),
    deleteAutomationRule: async (id) => {
      const resp = await fetch(`${normalizedBase}/api/v1/automations/rules/${encodeURIComponent(id)}`, {
        method: "DELETE",
        headers: { "X-DayFlow-Token": token },
        credentials: "omit",
      });
      if (!resp.ok) throw await parseError(resp);
    },
    testAutomationRule: (id, payload = {}) =>
      requestJson<AutomationExecutionItem>(`/api/v1/automations/rules/${encodeURIComponent(id)}/test`, {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    listAutomationExecutions: (params = {}) => {
      const qs = new URLSearchParams();
      if (params.ruleId) qs.set("ruleId", params.ruleId);
      if (params.status) qs.set("status", params.status);
      if (params.page != null) qs.set("page", String(params.page));
      if (params.size != null) qs.set("size", String(params.size));
      const s = qs.toString() ? `?${qs.toString()}` : "";
      return requestJson<AdminPageResponse<AutomationExecutionItem>>(`/api/v1/automations/executions${s}`);
    },
    approveAutomationExecution: (id) =>
      requestJson<AutomationExecutionItem>(`/api/v1/automations/executions/${encodeURIComponent(id)}/approve`, {
        method: "POST",
      }),
    rejectAutomationExecution: (id) =>
      requestJson<AutomationExecutionItem>(`/api/v1/automations/executions/${encodeURIComponent(id)}/reject`, {
        method: "POST",
      }),
    /* Backup & Recovery (Phase 13) */
    listBackups: () => requestJson<BackupRecordItem[]>("/api/v1/backups"),
    createBackup: (payload = {}) =>
      requestJson<BackupRecordItem>("/api/v1/backups", {
        method: "POST",
        body: JSON.stringify(payload),
      }),
    validateBackup: (id) =>
      requestJson<BackupValidationResult>(`/api/v1/backups/${encodeURIComponent(id)}/validate`, {
        method: "POST",
      }),
    restoreBackup: (id, confirmOverwrite) =>
      requestJson<BackupRestoreResult>(`/api/v1/backups/${encodeURIComponent(id)}/restore`, {
        method: "POST",
        body: JSON.stringify({ confirmOverwrite }),
      }),
    deleteBackup: async (id) => {
      const resp = await fetch(`${normalizedBase}/api/v1/backups/${encodeURIComponent(id)}`, {
        method: "DELETE",
        headers: { "X-DayFlow-Token": token },
        credentials: "omit",
      });
      if (!resp.ok) throw await parseError(resp);
    },
    applyBackupRetention: () =>
      requestJson<{ deletedCount: number; deletedIds: string[] }>("/api/v1/backups/retention/cleanup", {
        method: "POST",
      }),
  };
}
