package com.dayflow.zero.personaladmin.application;

import com.dayflow.zero.common.DomainConflictException;
import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.common.events.DomainEntityEvents;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.BillingFrequency;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.CategoryExpenditure;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.CurrencyTotals;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.FinancialDeadlineItem;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.FinancialObligation;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.FinancialOverview;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.ObligationCategory;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.ObligationDetails;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.ObligationStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.PaymentRecord;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.PaymentRecordStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.RecordPaymentResult;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.Subscription;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionCategory;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionSummary;
import com.dayflow.zero.personaladmin.infrastructure.PersonalAdminRepository;
import com.dayflow.zero.reminders.application.ReminderService;
import com.dayflow.zero.reminders.domain.DeliveryChannel;
import com.dayflow.zero.reminders.domain.ReminderSourceType;
import com.dayflow.zero.reminders.domain.ScheduleKind;
import com.dayflow.zero.system.application.SettingsService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service for Personal Admin & Financial Obligations.
 * Uses exact BigDecimal monetary arithmetic, explicit currency isolation,
 * append-only payment history, deterministic recurrence, and existing Reminder Engine integration.
 */
@Service
public class PersonalAdminService {

    private static final Logger log = LoggerFactory.getLogger(PersonalAdminService.class);
    private static final LocalTime DEFAULT_REMINDER_LOCAL_TIME = LocalTime.of(9, 0);

    public record CreateObligationCommand(
            String name,
            ObligationCategory category,
            String description,
            BigDecimal amount,
            boolean variableAmount,
            String currency,
            LocalDate dueDate,
            BillingFrequency billingFrequency,
            String paymentMethod,
            String provider,
            String notes,
            LocalDate startDate,
            LocalDate endDate,
            List<Integer> reminderDaysBefore,
            boolean remindIfOverdue
    ) {}

    public record UpdateObligationCommand(
            String name,
            ObligationCategory category,
            String description,
            BigDecimal amount,
            Boolean variableAmount,
            String currency,
            LocalDate dueDate,
            BillingFrequency billingFrequency,
            String paymentMethod,
            String provider,
            String notes,
            LocalDate endDate,
            List<Integer> reminderDaysBefore,
            Boolean remindIfOverdue
    ) {}

    public record RecordPaymentCommand(
            BigDecimal amountPaid,
            LocalDate paymentDate,
            String paymentMethod,
            String transactionReference,
            String notes,
            String idempotencyKey
    ) {}

    public record CorrectPaymentCommand(
            BigDecimal correctedAmount,
            LocalDate paymentDate,
            String paymentMethod,
            String transactionReference,
            String notes
    ) {}

    public record CreateSubscriptionCommand(
            String name,
            String provider,
            SubscriptionCategory category,
            BigDecimal amount,
            String currency,
            BillingFrequency billingCycle,
            LocalDate startDate,
            LocalDate nextBillingDate,
            LocalDate renewalDate,
            boolean autoRenewal,
            String paymentMethod,
            String notes
    ) {}

    public record UpdateSubscriptionCommand(
            String name,
            String provider,
            SubscriptionCategory category,
            BigDecimal amount,
            String currency,
            BillingFrequency billingCycle,
            LocalDate nextBillingDate,
            LocalDate renewalDate,
            Boolean autoRenewal,
            String paymentMethod,
            String notes
    ) {}

    private final PersonalAdminRepository repository;
    private final ReminderService reminderService;
    private final SettingsService settingsService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public PersonalAdminService(
            PersonalAdminRepository repository,
            ReminderService reminderService,
            SettingsService settingsService,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.repository = repository;
        this.reminderService = reminderService;
        this.settingsService = settingsService;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    /* ==================== Financial Obligations ==================== */

    @Transactional
    public FinancialObligation createObligation(CreateObligationCommand cmd) {
        String name = PersonalAdminModels.validateName(cmd.name(), "obligation name");
        BigDecimal amount = PersonalAdminModels.validateAmount(cmd.amount(), cmd.variableAmount());
        String currency = PersonalAdminModels.validateCurrency(cmd.currency());
        if (cmd.dueDate() == null) {
            throw new DomainValidationException("Missing due date", "Obligation dueDate is required.");
        }
        LocalDate startDate = cmd.startDate() != null ? cmd.startDate() : cmd.dueDate();
        if (cmd.endDate() != null && cmd.endDate().isBefore(startDate)) {
            throw new DomainValidationException("Invalid date range", "End date must be on or after start date.");
        }
        List<Integer> reminderDays = PersonalAdminModels.validateReminderDays(cmd.reminderDaysBefore());

        Instant now = clock.instant();
        ZoneId zone = resolveUserZone();
        LocalDate today = now.atZone(zone).toLocalDate();
        String id = TimeAndIdConfiguration.newEntityId();
        String groupId = TimeAndIdConfiguration.newEntityId();

        FinancialObligation ob = new FinancialObligation(
                id,
                groupId,
                name,
                cmd.category() != null ? cmd.category() : ObligationCategory.OTHER,
                safeText(cmd.description(), 2000),
                amount,
                cmd.variableAmount(),
                currency,
                cmd.dueDate(),
                cmd.billingFrequency() != null ? cmd.billingFrequency() : BillingFrequency.ONE_TIME,
                ObligationStatus.UNPAID,
                ObligationStatus.UNPAID.deriveEffective(cmd.dueDate(), today),
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                amount,
                safeText(cmd.paymentMethod(), 120),
                safeText(cmd.provider(), 200),
                safeText(cmd.notes(), 2000),
                startDate,
                cmd.endDate(),
                reminderDays,
                cmd.remindIfOverdue(),
                null,
                now,
                now
        );
        repository.insertObligation(ob);
        scheduleObligationReminders(ob, zone);
        log.info("Created financial obligation (id={}, category={}, frequency={})", id, ob.category(), ob.billingFrequency());
        return ob;
    }

    @Transactional(readOnly = true)
    public List<FinancialObligation> listObligations(
            ObligationCategory category,
            ObligationStatus status,
            String currency,
            boolean includeArchived,
            int limit) {
        LocalDate today = clock.instant().atZone(resolveUserZone()).toLocalDate();
        String normCurrency = currency != null && !currency.isBlank()
                ? PersonalAdminModels.validateCurrency(currency) : null;
        return repository.listObligations(category, status, normCurrency, includeArchived, limit, today);
    }

    @Transactional(readOnly = true)
    public List<FinancialObligation> listUpcomingObligations(int days) {
        int bounded = Math.min(Math.max(days, 1), 90);
        LocalDate today = clock.instant().atZone(resolveUserZone()).toLocalDate();
        LocalDate cutoff = today.plusDays(bounded);
        return repository.listObligations(null, null, null, false, 300, today).stream()
                .filter(o -> o.status() == ObligationStatus.UNPAID || o.status() == ObligationStatus.PARTIALLY_PAID)
                .filter(o -> !o.dueDate().isBefore(today) && !o.dueDate().isAfter(cutoff))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<FinancialObligation> listOverdueObligations() {
        LocalDate today = clock.instant().atZone(resolveUserZone()).toLocalDate();
        return repository.listObligations(null, null, null, false, 300, today).stream()
                .filter(o -> o.effectiveStatus() == ObligationStatus.EffectiveStatus.OVERDUE)
                .toList();
    }

    @Transactional(readOnly = true)
    public ObligationDetails getObligationDetails(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        LocalDate today = clock.instant().atZone(resolveUserZone()).toLocalDate();
        FinancialObligation ob = repository.findObligationById(id, today)
                .orElseThrow(() -> new ResourceNotFoundException("Financial obligation", id));
        return new ObligationDetails(ob, repository.listPaymentsForObligation(id));
    }

    @Transactional
    public FinancialObligation updateObligation(String id, UpdateObligationCommand cmd) {
        ZoneId zone = resolveUserZone();
        LocalDate today = clock.instant().atZone(zone).toLocalDate();
        FinancialObligation cur = repository.findObligationById(id, today)
                .orElseThrow(() -> new ResourceNotFoundException("Financial obligation", id));

        boolean variable = cmd.variableAmount() != null ? cmd.variableAmount() : cur.variableAmount();
        BigDecimal nextAmount = cmd.amount() != null
                ? PersonalAdminModels.validateAmount(cmd.amount(), variable)
                : cur.amount();
        String nextCurrency = cmd.currency() != null
                ? PersonalAdminModels.validateCurrency(cmd.currency())
                : cur.currency();
        if (!nextCurrency.equals(cur.currency()) && cur.totalPaid().compareTo(BigDecimal.ZERO) > 0) {
            throw new DomainConflictException(
                    "Cannot change currency after payments recorded",
                    "Currency cannot be changed once payments have been recorded against this obligation.");
        }
        LocalDate nextDue = cmd.dueDate() != null ? cmd.dueDate() : cur.dueDate();
        List<Integer> nextRemDays = cmd.reminderDaysBefore() != null
                ? PersonalAdminModels.validateReminderDays(cmd.reminderDaysBefore())
                : cur.reminderDaysBefore();
        ObligationStatus recomputedStatus = recomputeStatus(cur.status(), nextAmount, cur.totalPaid());

        FinancialObligation updated = new FinancialObligation(
                cur.id(),
                cur.recurrenceGroupId(),
                cmd.name() != null ? PersonalAdminModels.validateName(cmd.name(), "obligation name") : cur.name(),
                cmd.category() != null ? cmd.category() : cur.category(),
                cmd.description() != null ? safeText(cmd.description(), 2000) : cur.description(),
                nextAmount,
                variable,
                nextCurrency,
                nextDue,
                cmd.billingFrequency() != null ? cmd.billingFrequency() : cur.billingFrequency(),
                recomputedStatus,
                recomputedStatus.deriveEffective(nextDue, today),
                cur.totalPaid(),
                nextAmount.subtract(cur.totalPaid()).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP),
                cmd.paymentMethod() != null ? safeText(cmd.paymentMethod(), 120) : cur.paymentMethod(),
                cmd.provider() != null ? safeText(cmd.provider(), 200) : cur.provider(),
                cmd.notes() != null ? safeText(cmd.notes(), 2000) : cur.notes(),
                cur.startDate(),
                cmd.endDate() != null ? cmd.endDate() : cur.endDate(),
                nextRemDays,
                cmd.remindIfOverdue() != null ? cmd.remindIfOverdue() : cur.remindIfOverdue(),
                cur.archivedAt(),
                cur.createdAt(),
                clock.instant()
        );
        repository.updateObligation(updated);
        if (!nextDue.equals(cur.dueDate()) || !nextRemDays.equals(cur.reminderDaysBefore())) {
            cancelObligationReminders(cur.id());
            if (updated.status() != ObligationStatus.PAID && updated.status() != ObligationStatus.CANCELLED) {
                scheduleObligationReminders(updated, zone);
            }
        }
        return updated;
    }

    @Transactional
    public FinancialObligation archiveObligation(String id) {
        LocalDate today = clock.instant().atZone(resolveUserZone()).toLocalDate();
        FinancialObligation cur = repository.findObligationById(id, today)
                .orElseThrow(() -> new ResourceNotFoundException("Financial obligation", id));
        Instant now = clock.instant();
        FinancialObligation archived = new FinancialObligation(
                cur.id(), cur.recurrenceGroupId(), cur.name(), cur.category(), cur.description(),
                cur.amount(), cur.variableAmount(), cur.currency(), cur.dueDate(), cur.billingFrequency(),
                cur.status(), cur.effectiveStatus(), cur.totalPaid(), cur.remainingBalance(),
                cur.paymentMethod(), cur.provider(), cur.notes(), cur.startDate(), cur.endDate(),
                cur.reminderDaysBefore(), cur.remindIfOverdue(), now, cur.createdAt(), now
        );
        repository.updateObligation(archived);
        cancelObligationReminders(id);
        return archived;
    }

    /* ==================== Payment Tracking (Immutable History) ==================== */

    @Transactional
    public RecordPaymentResult recordPayment(String obligationId, RecordPaymentCommand cmd) {
        TimeAndIdConfiguration.requireValidId(obligationId, "obligationId");
        ZoneId zone = resolveUserZone();
        Instant now = clock.instant();
        LocalDate today = now.atZone(zone).toLocalDate();

        FinancialObligation ob = repository.findObligationById(obligationId, today)
                .orElseThrow(() -> new ResourceNotFoundException("Financial obligation", obligationId));
        if (ob.status() == ObligationStatus.CANCELLED) {
            throw new DomainConflictException("Obligation cancelled", "Cannot record payment against a cancelled obligation.");
        }
        if (cmd.idempotencyKey() != null && !cmd.idempotencyKey().isBlank()
                && repository.existsPaymentByIdempotencyKey(obligationId, cmd.idempotencyKey())) {
            throw new DomainConflictException(
                    "Duplicate payment submission",
                    "A payment with this idempotency key has already been recorded for this obligation.");
        }

        BigDecimal amountPaid = PersonalAdminModels.validateAmount(cmd.amountPaid(), false);
        LocalDate paymentDate = cmd.paymentDate() != null ? cmd.paymentDate() : today;

        PaymentRecord payment = new PaymentRecord(
                TimeAndIdConfiguration.newEntityId(),
                obligationId,
                amountPaid,
                ob.currency(),
                paymentDate,
                safeText(cmd.paymentMethod(), 120),
                safeText(cmd.transactionReference(), 120),
                safeText(cmd.notes(), 1000),
                PaymentRecordStatus.RECORDED,
                null,
                cmd.idempotencyKey() != null && !cmd.idempotencyKey().isBlank() ? cmd.idempotencyKey().trim() : null,
                now
        );
        repository.insertPayment(payment);

        BigDecimal newTotalPaid = repository.sumActivePaymentsForObligation(obligationId);
        // For variable-amount obligations with amount == 0, paying any positive amount marks it PAID
        ObligationStatus nextStatus = (ob.variableAmount() && ob.amount().compareTo(BigDecimal.ZERO) == 0)
                ? ObligationStatus.PAID
                : recomputeStatus(ob.status(), ob.amount(), newTotalPaid);
        BigDecimal nextRemaining = ob.amount().subtract(newTotalPaid).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        FinancialObligation updated = new FinancialObligation(
                ob.id(), ob.recurrenceGroupId(), ob.name(), ob.category(), ob.description(),
                ob.amount(), ob.variableAmount(), ob.currency(), ob.dueDate(), ob.billingFrequency(),
                nextStatus, nextStatus.deriveEffective(ob.dueDate(), today),
                newTotalPaid, nextRemaining, ob.paymentMethod(), ob.provider(), ob.notes(),
                ob.startDate(), ob.endDate(), ob.reminderDaysBefore(), ob.remindIfOverdue(),
                ob.archivedAt(), ob.createdAt(), now
        );
        repository.updateObligation(updated);

        FinancialObligation nextRecurrence = null;
        if (nextStatus == ObligationStatus.PAID) {
            cancelObligationReminders(ob.id());
            nextRecurrence = generateNextRecurrenceIfApplicable(updated, zone, today, now);
        }

        log.info("Recorded payment (obligationId={}, status={})", obligationId, nextStatus);
        return new RecordPaymentResult(payment, updated, nextRecurrence);
    }

    /**
     * Auditable payment correction: marks the original payment REVERSED and appends a new
     * CORRECTION record referencing correctsPaymentId, then recomputes obligation balance/status.
     */
    @Transactional
    public ObligationDetails correctPayment(String paymentId, CorrectPaymentCommand cmd) {
        TimeAndIdConfiguration.requireValidId(paymentId, "paymentId");
        PaymentRecord original = repository.findPaymentById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment record", paymentId));
        if (original.recordStatus() == PaymentRecordStatus.REVERSED) {
            throw new DomainConflictException("Payment already reversed", "This payment record has already been reversed.");
        }

        ZoneId zone = resolveUserZone();
        Instant now = clock.instant();
        LocalDate today = now.atZone(zone).toLocalDate();
        FinancialObligation ob = repository.findObligationById(original.obligationId(), today)
                .orElseThrow(() -> new ResourceNotFoundException("Financial obligation", original.obligationId()));

        repository.markPaymentReversed(original.id());
        if (cmd.correctedAmount() != null && cmd.correctedAmount().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal validCorrected = PersonalAdminModels.validateAmount(cmd.correctedAmount(), false);
            PaymentRecord correction = new PaymentRecord(
                    TimeAndIdConfiguration.newEntityId(),
                    ob.id(),
                    validCorrected,
                    ob.currency(),
                    cmd.paymentDate() != null ? cmd.paymentDate() : original.paymentDate(),
                    cmd.paymentMethod() != null ? safeText(cmd.paymentMethod(), 120) : original.paymentMethod(),
                    cmd.transactionReference() != null ? safeText(cmd.transactionReference(), 120) : original.transactionReference(),
                    cmd.notes() != null ? safeText(cmd.notes(), 1000) : "Correction of prior payment",
                    PaymentRecordStatus.CORRECTION,
                    original.id(),
                    null,
                    now
            );
            repository.insertPayment(correction);
        }

        BigDecimal newTotalPaid = repository.sumActivePaymentsForObligation(ob.id());
        ObligationStatus nextStatus = recomputeStatus(ObligationStatus.UNPAID, ob.amount(), newTotalPaid);
        BigDecimal nextRemaining = ob.amount().subtract(newTotalPaid).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        repository.updateObligation(new FinancialObligation(
                ob.id(), ob.recurrenceGroupId(), ob.name(), ob.category(), ob.description(),
                ob.amount(), ob.variableAmount(), ob.currency(), ob.dueDate(), ob.billingFrequency(),
                nextStatus, nextStatus.deriveEffective(ob.dueDate(), today),
                newTotalPaid, nextRemaining, ob.paymentMethod(), ob.provider(), ob.notes(),
                ob.startDate(), ob.endDate(), ob.reminderDaysBefore(), ob.remindIfOverdue(),
                ob.archivedAt(), ob.createdAt(), now
        ));
        return getObligationDetails(ob.id());
    }

    @Transactional(readOnly = true)
    public List<PaymentRecord> listPaymentHistory(String obligationId, int limit) {
        if (obligationId != null && !obligationId.isBlank()) {
            TimeAndIdConfiguration.requireValidId(obligationId, "obligationId");
            return repository.listPaymentsForObligation(obligationId);
        }
        return repository.listRecentPayments(limit);
    }

    @Transactional(readOnly = true)
    public PaymentRecord getPaymentById(String paymentId) {
        TimeAndIdConfiguration.requireValidId(paymentId, "paymentId");
        return repository.findPaymentById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment record", paymentId));
    }

    /* ==================== Subscriptions ==================== */

    @Transactional
    public Subscription createSubscription(CreateSubscriptionCommand cmd) {
        String name = PersonalAdminModels.validateName(cmd.name(), "subscription name");
        BigDecimal amount = PersonalAdminModels.validateAmount(cmd.amount(), false);
        String currency = PersonalAdminModels.validateCurrency(cmd.currency());
        BillingFrequency cycle = cmd.billingCycle() != null ? cmd.billingCycle() : BillingFrequency.MONTHLY;
        if (cycle == BillingFrequency.ONE_TIME) {
            throw new DomainValidationException("Invalid billing cycle", "Subscriptions must have a recurring billing cycle.");
        }
        ZoneId zone = resolveUserZone();
        Instant now = clock.instant();
        LocalDate today = now.atZone(zone).toLocalDate();
        LocalDate startDate = cmd.startDate() != null ? cmd.startDate() : today;
        LocalDate nextBilling = cmd.nextBillingDate() != null ? cmd.nextBillingDate() : cycle.nextDate(startDate);
        LocalDate renewalDate = cmd.renewalDate() != null ? cmd.renewalDate() : nextBilling;

        String id = TimeAndIdConfiguration.newEntityId();
        Subscription sub = new Subscription(
                id,
                name,
                safeText(cmd.provider(), 200),
                cmd.category() != null ? cmd.category() : SubscriptionCategory.SOFTWARE,
                amount,
                currency,
                cycle,
                startDate,
                nextBilling,
                renewalDate,
                cmd.autoRenewal(),
                safeText(cmd.paymentMethod(), 120),
                SubscriptionStatus.ACTIVE,
                null,
                null,
                safeText(cmd.notes(), 2000),
                now,
                false,
                amount.multiply(cycle.monthlyMultiplier()).setScale(2, RoundingMode.HALF_UP),
                amount.multiply(cycle.annualMultiplier()).setScale(2, RoundingMode.HALF_UP),
                now,
                now
        );
        repository.insertSubscription(sub);
        scheduleSubscriptionRenewalReminder(sub, zone);
        log.info("Created subscription (id={}, cycle={})", id, cycle);
        return sub;
    }

    @Transactional(readOnly = true)
    public List<Subscription> listSubscriptions(SubscriptionStatus status, boolean includeArchived, int limit) {
        return repository.listSubscriptions(status, includeArchived, limit, clock.instant());
    }

    @Transactional(readOnly = true)
    public List<Subscription> listUpcomingRenewals(int days) {
        int bounded = Math.min(Math.max(days, 1), 90);
        Instant now = clock.instant();
        LocalDate today = now.atZone(resolveUserZone()).toLocalDate();
        LocalDate cutoff = today.plusDays(bounded);
        return repository.listSubscriptions(SubscriptionStatus.ACTIVE, false, 200, now).stream()
                .filter(s -> !s.nextBillingDate().isBefore(today) && !s.nextBillingDate().isAfter(cutoff))
                .toList();
    }

    @Transactional
    public Subscription updateSubscription(String id, UpdateSubscriptionCommand cmd) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        Instant now = clock.instant();
        ZoneId zone = resolveUserZone();
        Subscription cur = repository.findSubscriptionById(id, now)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription", id));

        BillingFrequency nextCycle = cmd.billingCycle() != null ? cmd.billingCycle() : cur.billingCycle();
        if (nextCycle == BillingFrequency.ONE_TIME) {
            throw new DomainValidationException("Invalid billing cycle", "Subscriptions must have a recurring billing cycle.");
        }
        BigDecimal nextAmount = cmd.amount() != null
                ? PersonalAdminModels.validateAmount(cmd.amount(), false) : cur.amount();
        LocalDate nextBilling = cmd.nextBillingDate() != null ? cmd.nextBillingDate() : cur.nextBillingDate();
        LocalDate nextRenewal = cmd.renewalDate() != null ? cmd.renewalDate() : cur.renewalDate();

        Subscription updated = new Subscription(
                cur.id(),
                cmd.name() != null ? PersonalAdminModels.validateName(cmd.name(), "subscription name") : cur.name(),
                cmd.provider() != null ? safeText(cmd.provider(), 200) : cur.provider(),
                cmd.category() != null ? cmd.category() : cur.category(),
                nextAmount,
                cmd.currency() != null ? PersonalAdminModels.validateCurrency(cmd.currency()) : cur.currency(),
                nextCycle,
                cur.startDate(),
                nextBilling,
                nextRenewal,
                cmd.autoRenewal() != null ? cmd.autoRenewal() : cur.autoRenewal(),
                cmd.paymentMethod() != null ? safeText(cmd.paymentMethod(), 120) : cur.paymentMethod(),
                cur.status(),
                cur.cancelledAt(),
                cur.archivedAt(),
                cmd.notes() != null ? safeText(cmd.notes(), 2000) : cur.notes(),
                now,
                false,
                cur.status() == SubscriptionStatus.ACTIVE
                        ? nextAmount.multiply(nextCycle.monthlyMultiplier()).setScale(2, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                cur.status() == SubscriptionStatus.ACTIVE
                        ? nextAmount.multiply(nextCycle.annualMultiplier()).setScale(2, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                cur.createdAt(),
                now
        );
        repository.updateSubscription(updated);
        if (cur.status() == SubscriptionStatus.ACTIVE && !nextBilling.equals(cur.nextBillingDate())) {
            cancelSubscriptionReminders(cur.id());
            scheduleSubscriptionRenewalReminder(updated, zone);
        }
        return updated;
    }

    @Transactional
    public Subscription cancelSubscription(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        Instant now = clock.instant();
        Subscription cur = repository.findSubscriptionById(id, now)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription", id));
        Subscription cancelled = new Subscription(
                cur.id(), cur.name(), cur.provider(), cur.category(), cur.amount(), cur.currency(),
                cur.billingCycle(), cur.startDate(), cur.nextBillingDate(), cur.renewalDate(),
                false, cur.paymentMethod(), SubscriptionStatus.CANCELLED, now, cur.archivedAt(),
                cur.notes(), now, false,
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                cur.createdAt(), now
        );
        repository.updateSubscription(cancelled);
        cancelSubscriptionReminders(id);
        log.info("Cancelled subscription (id={})", id);
        return cancelled;
    }

    @Transactional
    public Subscription archiveSubscription(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        Instant now = clock.instant();
        Subscription cur = repository.findSubscriptionById(id, now)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription", id));
        Subscription archived = new Subscription(
                cur.id(), cur.name(), cur.provider(), cur.category(), cur.amount(), cur.currency(),
                cur.billingCycle(), cur.startDate(), cur.nextBillingDate(), cur.renewalDate(),
                false, cur.paymentMethod(), SubscriptionStatus.ARCHIVED, cur.cancelledAt(), now,
                cur.notes(), cur.lastReviewedAt(), false,
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                cur.createdAt(), now
        );
        repository.updateSubscription(archived);
        cancelSubscriptionReminders(id);
        return archived;
    }

    /* ==================== Overview & Financial Insights ==================== */

    @Transactional(readOnly = true)
    public FinancialOverview getFinancialOverview() {
        Instant now = clock.instant();
        ZoneId zone = resolveUserZone();
        LocalDate today = now.atZone(zone).toLocalDate();
        LocalDate weekEnd = today.plusDays(7);
        LocalDate monthStart = today.withDayOfMonth(1);
        LocalDate monthEnd = today.withDayOfMonth(today.lengthOfMonth());
        LocalDate renewalCutoff = today.plusDays(30);

        List<FinancialObligation> obligations = repository.listObligations(null, null, null, false, 300, today);
        List<PaymentRecord> monthPayments = repository.listPaymentsInDateRange(monthStart, monthEnd);
        List<Subscription> subscriptions = repository.listSubscriptions(null, false, 200, now);

        long activeCount = 0;
        long dueTodayCount = 0;
        long dueThisWeekCount = 0;
        long overdueCount = 0;
        long partiallyPaidCount = 0;
        long paidCount = 0;

        Map<String, MutableCurrencyTotals> byCurrency = new LinkedHashMap<>();
        Map<String, MutableCategoryExp> byCatCurrency = new LinkedHashMap<>();
        List<FinancialDeadlineItem> deadlines = new ArrayList<>();

        for (FinancialObligation o : obligations) {
            if (o.status() == ObligationStatus.CANCELLED) continue;
            MutableCurrencyTotals ct = byCurrency.computeIfAbsent(o.currency(), MutableCurrencyTotals::new);
            String catKey = o.category().name() + "|" + o.currency();
            MutableCategoryExp ce = byCatCurrency.computeIfAbsent(
                    catKey, k -> new MutableCategoryExp(o.category().name(), o.currency()));
            ce.totalDue = ce.totalDue.add(o.amount());
            ce.totalPaid = ce.totalPaid.add(o.totalPaid());

            if (o.status() == ObligationStatus.PAID) {
                paidCount++;
            } else {
                activeCount++;
                ct.totalOutstanding = ct.totalOutstanding.add(o.remainingBalance());
                if (o.status() == ObligationStatus.PARTIALLY_PAID) partiallyPaidCount++;
                if (o.effectiveStatus() == ObligationStatus.EffectiveStatus.OVERDUE) {
                    overdueCount++;
                    ct.overdueAmount = ct.overdueAmount.add(o.remainingBalance());
                }
                if (o.dueDate().equals(today)) {
                    dueTodayCount++;
                    ct.dueToday = ct.dueToday.add(o.remainingBalance());
                }
                if (!o.dueDate().isBefore(today) && !o.dueDate().isAfter(weekEnd)) {
                    dueThisWeekCount++;
                    ct.dueThisWeek = ct.dueThisWeek.add(o.remainingBalance());
                }
                if (!o.dueDate().isAfter(renewalCutoff)) {
                    deadlines.add(new FinancialDeadlineItem(
                            o.id(), "OBLIGATION", o.name(), o.category().name(),
                            o.dueDate(), o.remainingBalance(), o.currency(), o.effectiveStatus().name()));
                }
            }
        }

        for (PaymentRecord p : monthPayments) {
            MutableCurrencyTotals ct = byCurrency.computeIfAbsent(p.currency(), MutableCurrencyTotals::new);
            ct.paidThisMonth = ct.paidThisMonth.add(p.amountPaid());
        }

        long activeSubs = 0;
        long cancelledSubs = 0;
        long upcomingRenewals = 0;
        long forgottenSubs = 0;
        for (Subscription s : subscriptions) {
            if (s.status() == SubscriptionStatus.ACTIVE) {
                activeSubs++;
                if (s.potentiallyForgotten()) forgottenSubs++;
                MutableCurrencyTotals ct = byCurrency.computeIfAbsent(s.currency(), MutableCurrencyTotals::new);
                ct.estMonthlySubs = ct.estMonthlySubs.add(s.estimatedMonthlyAmount());
                ct.estAnnualSubs = ct.estAnnualSubs.add(s.estimatedAnnualAmount());
                if (!s.nextBillingDate().isBefore(today) && !s.nextBillingDate().isAfter(renewalCutoff)) {
                    upcomingRenewals++;
                    deadlines.add(new FinancialDeadlineItem(
                            s.id(), "SUBSCRIPTION", s.name(), s.category().name(),
                            s.nextBillingDate(), s.amount(), s.currency(), "RENEWAL"));
                }
            } else if (s.status() == SubscriptionStatus.CANCELLED) {
                cancelledSubs++;
            }
        }

        deadlines.sort(Comparator.comparing(FinancialDeadlineItem::date).thenComparing(FinancialDeadlineItem::title));

        long totalEligible = activeCount + paidCount;
        double completionRate = totalEligible == 0
                ? 0.0
                : Math.round(((double) paidCount / totalEligible) * 1000.0) / 10.0;

        Map<String, CurrencyTotals> totalsMap = new LinkedHashMap<>();
        for (var entry : byCurrency.entrySet()) {
            totalsMap.put(entry.getKey(), entry.getValue().toImmutable());
        }
        List<CategoryExpenditure> catList = byCatCurrency.values().stream()
                .map(c -> new CategoryExpenditure(c.category, c.currency, c.totalDue, c.totalPaid))
                .toList();

        return new FinancialOverview(
                today,
                activeCount,
                dueTodayCount,
                dueThisWeekCount,
                overdueCount,
                partiallyPaidCount,
                monthPayments.size(),
                completionRate,
                activeSubs,
                upcomingRenewals,
                cancelledSubs,
                forgottenSubs,
                totalsMap,
                catList,
                deadlines
        );
    }

    @Transactional(readOnly = true)
    public SubscriptionSummary getSubscriptionSummary() {
        Instant now = clock.instant();
        LocalDate today = now.atZone(resolveUserZone()).toLocalDate();
        LocalDate cutoff = today.plusDays(30);
        List<Subscription> subs = repository.listSubscriptions(null, false, 200, now);

        long active = 0;
        long cancelled = 0;
        long upcoming = 0;
        long forgotten = 0;
        Map<String, BigDecimal> monthly = new LinkedHashMap<>();
        Map<String, BigDecimal> annual = new LinkedHashMap<>();

        for (Subscription s : subs) {
            if (s.status() == SubscriptionStatus.ACTIVE) {
                active++;
                if (s.potentiallyForgotten()) forgotten++;
                if (!s.nextBillingDate().isBefore(today) && !s.nextBillingDate().isAfter(cutoff)) {
                    upcoming++;
                }
                monthly.merge(s.currency(), s.estimatedMonthlyAmount(), BigDecimal::add);
                annual.merge(s.currency(), s.estimatedAnnualAmount(), BigDecimal::add);
            } else if (s.status() == SubscriptionStatus.CANCELLED) {
                cancelled++;
            }
        }
        return new SubscriptionSummary(active, cancelled, upcoming, forgotten, monthly, annual);
    }

    /* ==================== Helpers ==================== */

    private FinancialObligation generateNextRecurrenceIfApplicable(
            FinancialObligation paidObligation,
            ZoneId zone,
            LocalDate today,
            Instant now) {
        if (paidObligation.billingFrequency() == BillingFrequency.ONE_TIME) {
            return null;
        }
        LocalDate nextDue = paidObligation.billingFrequency().nextDate(paidObligation.dueDate());
        if (nextDue == null) return null;
        if (paidObligation.endDate() != null && nextDue.isAfter(paidObligation.endDate())) {
            return null;
        }
        if (repository.existsActiveOccurrence(paidObligation.recurrenceGroupId(), nextDue)) {
            return null;
        }
        String nextId = TimeAndIdConfiguration.newEntityId();
        FinancialObligation next = new FinancialObligation(
                nextId,
                paidObligation.recurrenceGroupId(),
                paidObligation.name(),
                paidObligation.category(),
                paidObligation.description(),
                paidObligation.amount(),
                paidObligation.variableAmount(),
                paidObligation.currency(),
                nextDue,
                paidObligation.billingFrequency(),
                ObligationStatus.UNPAID,
                ObligationStatus.UNPAID.deriveEffective(nextDue, today),
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                paidObligation.amount(),
                paidObligation.paymentMethod(),
                paidObligation.provider(),
                paidObligation.notes(),
                paidObligation.startDate(),
                paidObligation.endDate(),
                paidObligation.reminderDaysBefore(),
                paidObligation.remindIfOverdue(),
                null,
                now,
                now
        );
        repository.insertObligation(next);
        scheduleObligationReminders(next, zone);
        log.info("Generated next recurring financial obligation (id={}, dueDate={})", nextId, nextDue);
        return next;
    }

    private void scheduleObligationReminders(FinancialObligation ob, ZoneId zone) {
        Instant now = clock.instant();
        String sourceId = "obligation:" + ob.id();
        for (int daysBefore : ob.reminderDaysBefore()) {
            LocalDate remindDate = ob.dueDate().minusDays(daysBefore);
            Instant scheduledAt = remindDate.atTime(DEFAULT_REMINDER_LOCAL_TIME).atZone(zone).toInstant();
            if (scheduledAt.isAfter(now)) {
                String msg = daysBefore == 0
                        ? ob.name() + " is due today (" + ob.currency() + " " + ob.amount().toPlainString() + ")."
                        : ob.name() + " is due in " + daysBefore + " day(s) (" + ob.currency() + " " + ob.amount().toPlainString() + ").";
                try {
                    reminderService.create(new ReminderService.CreateReminderCommand(
                            "Payment due: " + ob.name(),
                            msg,
                            ReminderSourceType.CUSTOM,
                            sourceId,
                            scheduledAt,
                            zone.getId(),
                            ScheduleKind.DATE_ONLY,
                            DeliveryChannel.BOTH,
                            null,
                            1
                    ));
                } catch (DomainConflictException ignored) {
                    // Duplicate reminder already exists
                }
            }
        }
        if (ob.remindIfOverdue()) {
            Instant overdueAt = ob.dueDate().plusDays(1).atTime(DEFAULT_REMINDER_LOCAL_TIME).atZone(zone).toInstant();
            if (overdueAt.isAfter(now)) {
                try {
                    reminderService.create(new ReminderService.CreateReminderCommand(
                            "Overdue payment: " + ob.name(),
                            ob.name() + " was due on " + ob.dueDate() + " and is still unpaid.",
                            ReminderSourceType.CUSTOM,
                            sourceId,
                            overdueAt,
                            zone.getId(),
                            ScheduleKind.DATE_ONLY,
                            DeliveryChannel.BOTH,
                            null,
                            1
                    ));
                } catch (DomainConflictException ignored) {
                    // Duplicate reminder already exists
                }
            }
        }
    }

    private void scheduleSubscriptionRenewalReminder(Subscription sub, ZoneId zone) {
        Instant now = clock.instant();
        Instant remindAt = sub.nextBillingDate().minusDays(3).atTime(DEFAULT_REMINDER_LOCAL_TIME).atZone(zone).toInstant();
        if (!remindAt.isAfter(now)) return;
        try {
            reminderService.create(new ReminderService.CreateReminderCommand(
                    "Subscription renewal: " + sub.name(),
                    sub.name() + " renews on " + sub.nextBillingDate() + " (" + sub.currency() + " " + sub.amount().toPlainString() + ").",
                    ReminderSourceType.CUSTOM,
                    "subscription:" + sub.id(),
                    remindAt,
                    zone.getId(),
                    ScheduleKind.DATE_ONLY,
                    DeliveryChannel.BOTH,
                    null,
                    1
            ));
        } catch (DomainConflictException ignored) {
            // Already scheduled
        }
    }

    private void cancelObligationReminders(String obligationId) {
        eventPublisher.publishEvent(new DomainEntityEvents.SourceEntityDeletedEvent(
                "CUSTOM", "obligation:" + obligationId));
    }

    private void cancelSubscriptionReminders(String subscriptionId) {
        eventPublisher.publishEvent(new DomainEntityEvents.SourceEntityDeletedEvent(
                "CUSTOM", "subscription:" + subscriptionId));
    }

    private ZoneId resolveUserZone() {
        try {
            return ZoneId.of(settingsService.getAllSettings().regional().timezone());
        } catch (Exception ignored) {
            return ZoneId.of("UTC");
        }
    }

    private static ObligationStatus recomputeStatus(ObligationStatus current, BigDecimal due, BigDecimal paid) {
        if (current == ObligationStatus.CANCELLED) return ObligationStatus.CANCELLED;
        if (paid.compareTo(BigDecimal.ZERO) <= 0) return ObligationStatus.UNPAID;
        if (paid.compareTo(due) >= 0) return ObligationStatus.PAID;
        return ObligationStatus.PARTIALLY_PAID;
    }

    private static String safeText(String raw, int maxLen) {
        if (raw == null) return "";
        String t = raw.trim();
        return t.length() > maxLen ? t.substring(0, maxLen) : t;
    }

    private static final class MutableCurrencyTotals {
        final String currency;
        BigDecimal totalOutstanding = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal dueToday = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal dueThisWeek = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal overdueAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal paidThisMonth = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal estMonthlySubs = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal estAnnualSubs = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        MutableCurrencyTotals(String currency) {
            this.currency = currency;
        }

        CurrencyTotals toImmutable() {
            return new CurrencyTotals(
                    currency, totalOutstanding, dueToday, dueThisWeek,
                    overdueAmount, paidThisMonth, estMonthlySubs, estAnnualSubs);
        }
    }

    private static final class MutableCategoryExp {
        final String category;
        final String currency;
        BigDecimal totalDue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalPaid = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        MutableCategoryExp(String category, String currency) {
            this.category = category;
            this.currency = currency;
        }
    }
}
