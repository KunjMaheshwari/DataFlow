package com.dayflow.zero.commitments.application;

import com.dayflow.zero.commitments.domain.Commitment;
import com.dayflow.zero.commitments.domain.Commitment.CommitmentOverview;
import com.dayflow.zero.commitments.domain.CommitmentStatus;
import com.dayflow.zero.commitments.domain.CommitmentType;
import com.dayflow.zero.commitments.infrastructure.CommitmentRepository;
import com.dayflow.zero.common.DomainConflictException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.common.events.DomainEntityEvents;
import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.inbox.application.InboxService;
import com.dayflow.zero.tasks.application.TaskService;
import com.dayflow.zero.tasks.domain.TaskPriority;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CommitmentService {

    private static final Logger log = LoggerFactory.getLogger(CommitmentService.class);

    public record CreateCommitmentCommand(
            String title,
            String description,
            CommitmentType commitmentType,
            String priority,
            BigDecimal amount,
            String currency,
            Instant dueAt,
            Instant startsAt,
            Instant endsAt,
            String sourceInboxItemId,
            String associatedTaskId,
            String notes,
            boolean createAssociatedTask,
            String associatedTaskTitle
    ) {}

    public record UpdateCommitmentCommand(
            String title,
            String description,
            CommitmentType commitmentType,
            CommitmentStatus status,
            String priority,
            boolean amountProvided,
            BigDecimal amount,
            String currency,
            boolean dueAtProvided,
            Instant dueAt,
            boolean startsAtProvided,
            Instant startsAt,
            boolean endsAtProvided,
            Instant endsAt,
            boolean associatedTaskIdProvided,
            String associatedTaskId,
            String notes
    ) {}

    private final CommitmentRepository repository;
    private final TaskService taskService;
    private final InboxService inboxService;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    @Autowired
    public CommitmentService(
            CommitmentRepository repository,
            TaskService taskService,
            InboxService inboxService,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.taskService = taskService;
        this.inboxService = inboxService;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
    }

    public CommitmentService(
            CommitmentRepository repository,
            TaskService taskService,
            InboxService inboxService,
            Clock clock) {
        this(repository, taskService, inboxService, clock, event -> {});
    }

    @Transactional
    public Commitment create(CreateCommitmentCommand cmd) {
        String title = Commitment.validateTitle(cmd.title());
        String priority = Commitment.validatePriority(cmd.priority());
        String currency = Commitment.validateCurrency(cmd.amount(), cmd.currency());
        Commitment.validateTimeRange(cmd.startsAt(), cmd.endsAt());

        if (cmd.sourceInboxItemId() != null) {
            inboxService.getItem(cmd.sourceInboxItemId());
        }

        String linkedTaskId = cmd.associatedTaskId();
        if (linkedTaskId != null) {
            taskService.getTaskDetails(linkedTaskId);
        } else if (cmd.createAssociatedTask()) {
            String taskTitle = (cmd.associatedTaskTitle() != null && !cmd.associatedTaskTitle().isBlank())
                    ? cmd.associatedTaskTitle()
                    : "Prepare: " + title;
            linkedTaskId = taskService.createTask(new TaskService.CreateTaskCommand(
                    taskTitle,
                    cmd.description() != null ? cmd.description() : "",
                    TaskPriority.parse(priority),
                    cmd.dueAt(),
                    null,
                    null,
                    null,
                    null,
                    cmd.sourceInboxItemId(),
                    null,
                    null
            )).task().id();
        }

        Instant now = clock.instant();
        String id = TimeAndIdConfiguration.newEntityId();
        Commitment commitment = new Commitment(
                id,
                title,
                cmd.description() != null ? cmd.description() : "",
                cmd.commitmentType() != null ? cmd.commitmentType() : CommitmentType.OTHER,
                CommitmentStatus.UPCOMING,
                CommitmentStatus.UPCOMING.deriveEffective(cmd.dueAt(), now),
                priority,
                cmd.amount(),
                currency,
                cmd.dueAt(),
                cmd.startsAt(),
                cmd.endsAt(),
                cmd.sourceInboxItemId(),
                linkedTaskId,
                cmd.notes() != null ? cmd.notes() : "",
                null,
                null,
                now,
                now
        );
        repository.insert(commitment);
        publishCommitmentSearchUpsert(commitment);
        eventPublisher.publishEvent(new DomainEntityEvents.AutomationTriggerEvent(
                "COMMITMENT_CREATED", "COMMITMENT", commitment.id(),
                java.util.Map.of(
                        "title", commitment.title(),
                        "COMMITMENT_TYPE", commitment.commitmentType().name(),
                        "COMMITMENT_STATUS", commitment.status().name()),
                "created"));
        log.info("Created commitment (id={}, type={})", id, commitment.commitmentType());
        Instant anchor = commitment.dueAt() != null ? commitment.dueAt() : commitment.startsAt();
        if (anchor != null) {
            eventPublisher.publishEvent(new DomainEntityEvents.SourceEntityCreatedEvent(
                    "COMMITMENT", id, commitment.title(), anchor, commitment.commitmentType().name()));
        }
        return getById(id);
    }

    @Transactional(readOnly = true)
    public List<Commitment> listCommitmentsForCalendar(Instant from, Instant to, boolean includeCompleted) {
        return repository.findForCalendarRange(from, to, includeCompleted, clock.instant());
    }

    @Transactional(readOnly = true)
    public Commitment getById(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        return repository.findById(id, clock.instant())
                .orElseThrow(() -> new ResourceNotFoundException("Commitment", id));
    }

    @Transactional(readOnly = true)
    public Pagination.PageResponse<Commitment> list(
            String view,
            CommitmentType type,
            String priority,
            String query,
            Instant fromDate,
            Instant toDate,
            Pagination.PageRequest pageRequest) {
        return repository.list(view, type, priority, query, fromDate, toDate, clock.instant(), pageRequest);
    }

    @Transactional(readOnly = true)
    public CommitmentOverview getOverview() {
        return repository.getOverview(clock.instant());
    }

    @Transactional
    public Commitment update(String id, UpdateCommitmentCommand cmd) {
        Commitment cur = getById(id);
        String nextTitle = cmd.title() != null ? Commitment.validateTitle(cmd.title()) : cur.title();
        String nextDesc = cmd.description() != null ? cmd.description() : cur.description();
        CommitmentType nextType = cmd.commitmentType() != null ? cmd.commitmentType() : cur.commitmentType();
        CommitmentStatus nextStatus = cmd.status() != null ? cmd.status() : cur.status();
        String nextPriority = cmd.priority() != null ? Commitment.validatePriority(cmd.priority()) : cur.priority();

        BigDecimal nextAmount = cmd.amountProvided() ? cmd.amount() : cur.amount();
        String nextCurrency = (cmd.amountProvided() || cmd.currency() != null)
                ? Commitment.validateCurrency(nextAmount, cmd.currency() != null ? cmd.currency() : cur.currency())
                : cur.currency();

        Instant nextDue = cmd.dueAtProvided() ? cmd.dueAt() : cur.dueAt();
        Instant nextStarts = cmd.startsAtProvided() ? cmd.startsAt() : cur.startsAt();
        Instant nextEnds = cmd.endsAtProvided() ? cmd.endsAt() : cur.endsAt();
        Commitment.validateTimeRange(nextStarts, nextEnds);

        String nextTaskId = cmd.associatedTaskIdProvided() ? cmd.associatedTaskId() : cur.associatedTaskId();
        if (nextTaskId != null) {
            taskService.getTaskDetails(nextTaskId);
        }

        Instant now = clock.instant();
        Instant nextCompleted = nextStatus == CommitmentStatus.COMPLETED ? now : cur.completedAt();
        Instant nextArchived = nextStatus == CommitmentStatus.ARCHIVED ? now : cur.archivedAt();

        Commitment updated = new Commitment(
                cur.id(), nextTitle, nextDesc, nextType, nextStatus,
                nextStatus.deriveEffective(nextDue, now), nextPriority,
                nextAmount, nextCurrency, nextDue, nextStarts, nextEnds,
                cur.sourceInboxItemId(), nextTaskId,
                cmd.notes() != null ? cmd.notes() : cur.notes(),
                nextCompleted, nextArchived, cur.createdAt(), now
        );
        repository.update(updated);
        publishCommitmentSearchUpsert(updated);
        return getById(id);
    }

    @Transactional
    public Commitment complete(String id) {
        Commitment cur = getById(id);
        Instant now = clock.instant();
        Commitment completed = new Commitment(
                cur.id(), cur.title(), cur.description(), cur.commitmentType(),
                CommitmentStatus.COMPLETED, CommitmentStatus.EffectiveStatus.COMPLETED,
                cur.priority(), cur.amount(), cur.currency(), cur.dueAt(), cur.startsAt(), cur.endsAt(),
                cur.sourceInboxItemId(), cur.associatedTaskId(), cur.notes(),
                now, cur.archivedAt(), cur.createdAt(), now);
        repository.update(completed);
        publishCommitmentSearchUpsert(completed);
        return getById(id);
    }

    @Transactional
    public Commitment reopen(String id) {
        Commitment cur = getById(id);
        Instant now = clock.instant();
        Commitment reopened = new Commitment(
                cur.id(), cur.title(), cur.description(), cur.commitmentType(),
                CommitmentStatus.UPCOMING, CommitmentStatus.UPCOMING.deriveEffective(cur.dueAt(), now),
                cur.priority(), cur.amount(), cur.currency(), cur.dueAt(), cur.startsAt(), cur.endsAt(),
                cur.sourceInboxItemId(), cur.associatedTaskId(), cur.notes(),
                cur.completedAt(), null, cur.createdAt(), now);
        repository.update(reopened);
        publishCommitmentSearchUpsert(reopened);
        return getById(id);
    }

    @Transactional
    public Commitment archive(String id) {
        Commitment cur = getById(id);
        Instant now = clock.instant();
        Commitment archived = new Commitment(
                cur.id(), cur.title(), cur.description(), cur.commitmentType(),
                CommitmentStatus.ARCHIVED, CommitmentStatus.EffectiveStatus.ARCHIVED,
                cur.priority(), cur.amount(), cur.currency(), cur.dueAt(), cur.startsAt(), cur.endsAt(),
                cur.sourceInboxItemId(), cur.associatedTaskId(), cur.notes(),
                cur.completedAt(), now, cur.createdAt(), now);
        repository.update(archived);
        publishCommitmentSearchUpsert(archived);
        return getById(id);
    }

    @Transactional
    public Commitment restore(String id) {
        return reopen(id);
    }

    @Transactional
    public void delete(String id) {
        getById(id);
        repository.deleteById(id);
        eventPublisher.publishEvent(new DomainEntityEvents.SourceEntityDeletedEvent("COMMITMENT", id));
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexRemoveEvent("COMMITMENT", id));
    }

    private void publishCommitmentSearchUpsert(Commitment c) {
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexUpsertEvent(
                "COMMITMENT", c.id(), c.title(), c.description(),
                c.commitmentType().name() + " " + c.effectiveStatus().name(),
                c.commitmentType().name(), c.effectiveStatus().name(),
                c.dueAt() != null ? c.dueAt().toString().substring(0, 10) : null,
                c.archivedAt() != null, "commitments"));
    }

    /**
     * Explicit, transactional Smart Inbox -> Commitment conversion (optionally creating an associated task).
     * Prevents accidental duplicate conversion from repeated clicks.
     */
    @Transactional
    public Commitment convertInboxItemToCommitment(String inboxItemId, CreateCommitmentCommand cmd) {
        inboxService.getItem(inboxItemId);
        Optional<Commitment> existing = repository.findActiveBySourceInboxItemId(inboxItemId, clock.instant());
        if (existing.isPresent()) {
            throw new DomainConflictException(
                    "Commitment already created from Inbox item",
                    "An active commitment ('" + existing.get().title() + "') was already created from this Inbox item.");
        }
        return create(new CreateCommitmentCommand(
                cmd.title(), cmd.description(), cmd.commitmentType(), cmd.priority(),
                cmd.amount(), cmd.currency(), cmd.dueAt(), cmd.startsAt(), cmd.endsAt(),
                inboxItemId, cmd.associatedTaskId(), cmd.notes(),
                cmd.createAssociatedTask(), cmd.associatedTaskTitle()
        ));
    }
}
