package com.dayflow.zero.search.application;

import com.dayflow.zero.calendar.application.CalendarService;
import com.dayflow.zero.calendar.domain.CalendarEvent;
import com.dayflow.zero.commitments.application.CommitmentService;
import com.dayflow.zero.commitments.domain.Commitment;
import com.dayflow.zero.common.events.DomainEntityEvents.SearchIndexUpsertEvent;
import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.documents.application.DocumentService;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentSummary;
import com.dayflow.zero.inbox.application.InboxService;
import com.dayflow.zero.inbox.domain.InboxItem;
import com.dayflow.zero.personaladmin.application.PersonalAdminService;
import com.dayflow.zero.reminders.application.ReminderService;
import com.dayflow.zero.reminders.domain.Reminder;
import com.dayflow.zero.search.domain.SearchModels;
import com.dayflow.zero.search.domain.SearchModels.RecentSearchItem;
import com.dayflow.zero.search.domain.SearchModels.ReindexSummary;
import com.dayflow.zero.search.domain.SearchModels.SearchEntityType;
import com.dayflow.zero.search.domain.SearchModels.SearchResponse;
import com.dayflow.zero.search.domain.SearchModels.SearchResultItem;
import com.dayflow.zero.search.domain.SearchModels.SearchSuggestionsResponse;
import com.dayflow.zero.search.infrastructure.GlobalSearchRepository;
import com.dayflow.zero.tasks.application.TaskService;
import com.dayflow.zero.tasks.domain.Task;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GlobalSearchService {

    private static final Logger log = LoggerFactory.getLogger(GlobalSearchService.class);

    private final GlobalSearchRepository repository;
    private final TaskService taskService;
    private final CommitmentService commitmentService;
    private final CalendarService calendarService;
    private final ReminderService reminderService;
    private final InboxService inboxService;
    private final DocumentService documentService;
    private final PersonalAdminService personalAdminService;
    private final Clock clock;

    public GlobalSearchService(
            GlobalSearchRepository repository,
            TaskService taskService,
            CommitmentService commitmentService,
            CalendarService calendarService,
            ReminderService reminderService,
            InboxService inboxService,
            DocumentService documentService,
            PersonalAdminService personalAdminService,
            Clock clock) {
        this.repository = repository;
        this.taskService = taskService;
        this.commitmentService = commitmentService;
        this.calendarService = calendarService;
        this.reminderService = reminderService;
        this.inboxService = inboxService;
        this.documentService = documentService;
        this.personalAdminService = personalAdminService;
        this.clock = clock;
    }

    @Transactional
    public SearchResponse search(
            String rawQuery,
            String typesCsv,
            String category,
            String status,
            String fromDate,
            String toDate,
            boolean includeArchived,
            String sort,
            Pagination.PageRequest pageRequest) {
        return search(rawQuery, typesCsv, category, status, fromDate, toDate, includeArchived, sort, pageRequest, true);
    }

    @Transactional
    public SearchResponse search(
            String rawQuery,
            String typesCsv,
            String category,
            String status,
            String fromDate,
            String toDate,
            boolean includeArchived,
            String sort,
            Pagination.PageRequest pageRequest,
            boolean recordRecent) {
        long startNs = System.nanoTime();
        String normalized = SearchModels.normalizeQuery(rawQuery);
        Set<SearchEntityType> types = SearchEntityType.parseTypes(typesCsv);

        Pagination.PageResponse<SearchResultItem> page = repository.search(
                normalized, types, category, status, fromDate, toDate, includeArchived, sort, pageRequest);

        if (recordRecent && !normalized.isEmpty() && pageRequest.page() == 0) {
            repository.recordRecentQuery(normalized, clock.instant());
        }

        long latencyMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        return new SearchResponse(normalized, page, latencyMs);
    }

    @Transactional(readOnly = true)
    public List<RecentSearchItem> listRecentQueries() {
        return repository.listRecentQueries();
    }

    @Transactional
    public void clearRecentQueries() {
        repository.clearRecentQueries();
    }

    @Transactional(readOnly = true)
    public SearchSuggestionsResponse getSuggestions() {
        return new SearchSuggestionsResponse(
                repository.listRecentEntities(8),
                repository.listDistinctCategories(12));
    }

    /**
     * Deterministic full reconciliation reading strictly via application-layer service interfaces.
     * Never indexes sensitive identifiers (policyNumber, serialNumber, documentNumber, payment secrets).
     */
    @Transactional
    public ReindexSummary reconcileAll() {
        long startNs = System.nanoTime();
        Instant now = clock.instant();
        repository.clearAll();
        long count = 0;

        Map<String, String> taskCategories = new HashMap<>();
        for (Task.TaskCategory c : taskService.listCategories()) {
            taskCategories.put(c.id(), c.name());
        }
        final int pageSize = 100;
        for (String view : List.of("all", "archived")) {
            int p = 0;
            while (true) {
                var page = taskService.listTasks(view, null, null, null, null, null, "UTC",
                        Pagination.PageRequest.of(p, pageSize, null, "desc"));
                for (Task t : page.items()) {
                    String catName = t.categoryId() != null ? taskCategories.getOrDefault(t.categoryId(), "") : "";
                    repository.upsert(new SearchIndexUpsertEvent(
                            "TASK", t.id(), t.title(), t.description(), catName + " " + t.priority().name(),
                            catName, t.status().name(),
                            t.dueAt() != null ? t.dueAt().toString().substring(0, 10) : null,
                            t.archivedAt() != null, "tasks"), now);
                    count++;
                }
                if (!page.page().hasNext() || page.items().isEmpty()) break;
                p++;
            }
        }

        for (String view : List.of("all", "archived")) {
            int p = 0;
            while (true) {
                var page = commitmentService.list(view, null, null, null, null, null,
                        Pagination.PageRequest.of(p, pageSize, null, "desc"));
                for (Commitment c : page.items()) {
                    repository.upsert(new SearchIndexUpsertEvent(
                            "COMMITMENT", c.id(), c.title(), c.description(),
                            c.commitmentType().name() + " " + c.effectiveStatus().name(),
                            c.commitmentType().name(), c.effectiveStatus().name(),
                            c.dueAt() != null ? c.dueAt().toString().substring(0, 10) : null,
                            c.archivedAt() != null, "commitments"), now);
                    count++;
                }
                if (!page.page().hasNext() || page.items().isEmpty()) break;
                p++;
            }
        }

        for (int offset = 0; ; offset += 200) {
            List<CalendarEvent> events = calendarService.listEventsPage(200, offset);
            for (CalendarEvent e : events) {
                repository.upsert(new SearchIndexUpsertEvent(
                        "CALENDAR_EVENT", e.id(), e.title(),
                        (e.description() + " " + e.location()).trim(),
                        e.category(), e.category(), "SCHEDULED",
                        e.startsAt().toString().substring(0, 10), false, "calendar"), now);
                count++;
            }
            if (events.size() < 200) break;
        }

        for (int offset = 0; ; offset += 200) {
            List<Reminder> reminders = reminderService.listAllPage(200, offset);
            for (Reminder r : reminders) {
                repository.upsert(new SearchIndexUpsertEvent(
                        "REMINDER", r.id(), r.title(), r.message(),
                        r.sourceType().name(), r.sourceType().name(), r.effectiveStatus().name(),
                        r.scheduledAt().toString().substring(0, 10),
                        r.status().isTerminal(), "calendar"), now);
                count++;
            }
            if (reminders.size() < 200) break;
        }

        for (boolean archived : List.of(false, true)) {
            int p = 0;
            while (true) {
                var page = inboxService.listInbox(null, null, null, archived,
                        Pagination.PageRequest.of(p, pageSize, "capturedAt", "desc"));
                for (InboxItem it : page.items()) {
                    repository.upsert(new SearchIndexUpsertEvent(
                            "INBOX_ITEM", it.id(), it.title(), it.extractedText(),
                            it.captureType().name() + " " + it.processingStatus().name(),
                            it.captureType().name(), it.processingStatus().name(),
                            it.capturedAt().toString().substring(0, 10),
                            it.archivedAt() != null, "inbox"), now);
                    count++;
                }
                if (!page.page().hasNext() || page.items().isEmpty()) break;
                p++;
            }
        }

        for (String view : List.of("all", "archived")) {
            int p = 0;
            while (true) {
                var page = documentService.listDocuments(view, null, null, null, null, null,
                        Pagination.PageRequest.of(p, pageSize, "updatedAt", "desc"));
                for (DocumentSummary d : page.items()) {
                    String extracted = "";
                    try {
                        extracted = documentService.getDetails(d.id(), false).extraction().extractedText();
                    } catch (Exception ignored) {
                        // Best-effort
                    }
                    repository.upsert(new SearchIndexUpsertEvent(
                            "DOCUMENT", d.id(), d.displayName(),
                            (d.description() + "\n" + extracted).trim(),
                            String.join(" ", d.tags()) + " " + (d.categoryName() != null ? d.categoryName() : ""),
                            d.categoryName() != null ? d.categoryName() : "",
                            d.fileExtension().toUpperCase(),
                            d.createdAt().toString().substring(0, 10),
                            d.archivedAt() != null, "documents"), now);
                    count++;
                }
                if (!page.page().hasNext() || page.items().isEmpty()) break;
                p++;
            }
        }

        // Personal Admin (strictly excluding sensitive identifiers)
        for (int p = 0; ; p++) {
            var page = personalAdminService.listBills(null, null, null, Pagination.PageRequest.of(p, pageSize, null, "asc"));
            for (var b : page.items()) {
                repository.upsert(new SearchIndexUpsertEvent(
                        "BILL", b.id(), b.title(), b.provider() + " " + b.category(),
                        b.category() + " " + b.billingFrequency().name(),
                        b.category(), b.effectiveStatus().name(), b.dueDate().toString(),
                        false, "personal-admin"), now);
                count++;
            }
            if (!page.page().hasNext() || page.items().isEmpty()) break;
        }
        for (int p = 0; ; p++) {
            var page = personalAdminService.listSubscriptions(null, null, null, Pagination.PageRequest.of(p, pageSize, null, "asc"));
            for (var s : page.items()) {
                repository.upsert(new SearchIndexUpsertEvent(
                        "SUBSCRIPTION", s.id(), s.name(), s.provider() + " " + s.category(),
                        s.category() + " " + s.billingFrequency().name(),
                        s.category(), s.status().name(),
                        s.nextRenewalDate() != null ? s.nextRenewalDate().toString() : null,
                        false, "personal-admin"), now);
                count++;
            }
            if (p + 1 >= page.totalPages() || page.items().isEmpty()) break;
        }
        for (int p = 0; ; p++) {
            var page = personalAdminService.listInsurance(null, null, null, Pagination.PageRequest.of(p, pageSize, null, "asc"));
            for (var pol : page.items()) {
                repository.upsert(new SearchIndexUpsertEvent(
                        "INSURANCE", pol.id(), pol.policyName(), pol.provider() + " " + pol.coverageType().name(),
                        pol.coverageType().name(), pol.coverageType().name(), pol.effectiveStatus().name(),
                        pol.expirationDate().toString(), false, "personal-admin"), now);
                count++;
            }
            if (!page.page().hasNext() || page.items().isEmpty()) break;
        }
        for (int p = 0; ; p++) {
            var page = personalAdminService.listWarranties(null, null, Pagination.PageRequest.of(p, pageSize, null, "asc"));
            for (var w : page.items()) {
                repository.upsert(new SearchIndexUpsertEvent(
                        "WARRANTY", w.id(), w.productName(), (w.brand() + " " + w.model()).trim(),
                        w.brand(), "Warranty", w.effectiveStatus().name(),
                        w.warrantyExpirationDate().toString(), false, "personal-admin"), now);
                count++;
            }
            if (!page.page().hasNext() || page.items().isEmpty()) break;
        }
        for (int p = 0; ; p++) {
            var page = personalAdminService.listExpiringDocuments(null, null, null, Pagination.PageRequest.of(p, pageSize, null, "asc"));
            for (var d : page.items()) {
                repository.upsert(new SearchIndexUpsertEvent(
                        "EXPIRING_DOCUMENT", d.id(), d.documentName(),
                        (d.documentCategory().name() + " " + d.issuingAuthority()).trim(),
                        d.documentCategory().name(), d.documentCategory().name(), d.effectiveStatus().name(),
                        d.expirationDate().toString(), false, "personal-admin"), now);
                count++;
            }
            if (!page.page().hasNext() || page.items().isEmpty()) break;
        }

        long durationMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        log.info("Reconciled global search index (indexedCount={}, durationMs={})", count, durationMs);
        return new ReindexSummary(count, durationMs);
    }
}
