package com.dayflow.zero.personaladmin.application;

import com.dayflow.zero.commitments.application.CommitmentService;
import com.dayflow.zero.commitments.domain.CommitmentStatus;
import com.dayflow.zero.commitments.domain.CommitmentType;
import com.dayflow.zero.common.DomainConflictException;
import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.common.events.DomainEntityEvents;
import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.personaladmin.domain.BillingFrequency;
import com.dayflow.zero.personaladmin.domain.CurrencyRules;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminBill;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminExpiringDocument;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminInsurancePolicy;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminSubscription;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminWarranty;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.BillEffectiveStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.BillPaymentRecord;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.BillStoredStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.CurrencyCostSummary;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.DocumentCategory;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.ExpiryEffectiveStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.InsuranceCoverageType;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.ObligationTimelineItem;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.PersonalAdminOverview;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.PolicyStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.RecordPaymentResult;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionListResponse;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionStatus;
import com.dayflow.zero.personaladmin.infrastructure.PersonalAdminRepository;
import com.dayflow.zero.reminders.application.ReminderService;
import com.dayflow.zero.reminders.domain.DeliveryChannel;
import com.dayflow.zero.reminders.domain.Reminder;
import com.dayflow.zero.reminders.domain.ReminderSourceType;
import com.dayflow.zero.reminders.domain.ScheduleKind;
import com.dayflow.zero.system.application.SettingsService;
import com.dayflow.zero.system.domain.ApplicationSettings;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PersonalAdminService {

    private static final Logger log = LoggerFactory.getLogger(PersonalAdminService.class);
    private static final Pattern POSSIBLE_CARD_NUMBER = Pattern.compile("(?:\\d[ -]*?){13,19}");
    private static final int TIMELINE_LIMIT = 20;

    public record CreateBillCommand(
            String title,
            String provider,
            String category,
            Long amountMinor,
            String currency,
            String billingFrequency,
            Integer customIntervalDays,
            LocalDate billingDate,
            LocalDate dueDate,
            String paymentMethod,
            String notes,
            String attachmentId,
            String documentReference
    ) {}

    public record UpdateBillCommand(
            String title,
            String provider,
            String category,
            Long amountMinor,
            String currency,
            String billingFrequency,
            Integer customIntervalDays,
            boolean billingDateProvided,
            LocalDate billingDate,
            LocalDate dueDate,
            String status,
            String paymentMethod,
            String notes,
            boolean attachmentIdProvided,
            String attachmentId,
            String documentReference
    ) {}

    public record RecordPaymentCommand(
            LocalDate paymentDate,
            Long amountPaidMinor,
            String currency,
            String referenceId,
            String paymentMethod,
            String notes,
            Boolean advanceToNextCycle
    ) {}

    public record CreateSubscriptionCommand(
            String name,
            String provider,
            String category,
            Long costMinor,
            String currency,
            String billingFrequency,
            Integer customIntervalDays,
            LocalDate startDate,
            LocalDate nextRenewalDate,
            Boolean autoRenew,
            String websiteUrl,
            String notes
    ) {}

    public record UpdateSubscriptionCommand(
            String name,
            String provider,
            String category,
            Long costMinor,
            String currency,
            String billingFrequency,
            Integer customIntervalDays,
            LocalDate startDate,
            boolean nextRenewalDateProvided,
            LocalDate nextRenewalDate,
            boolean cancellationDateProvided,
            LocalDate cancellationDate,
            Boolean autoRenew,
            String status,
            String websiteUrl,
            String notes
    ) {}

    public record CreateInsuranceCommand(
            String policyName,
            String provider,
            String policyNumber,
            String coverageType,
            Long premiumMinor,
            String currency,
            LocalDate startDate,
            LocalDate expirationDate,
            String renewalFrequency,
            Integer customIntervalDays,
            String notes,
            String attachmentId,
            String documentReference
    ) {}

    public record UpdateInsuranceCommand(
            String policyName,
            String provider,
            String policyNumber,
            String coverageType,
            Long premiumMinor,
            String currency,
            LocalDate startDate,
            LocalDate expirationDate,
            String renewalFrequency,
            Integer customIntervalDays,
            String status,
            String notes,
            boolean attachmentIdProvided,
            String attachmentId,
            String documentReference
    ) {}

    public record CreateWarrantyCommand(
            String productName,
            String brand,
            String model,
            String serialNumber,
            LocalDate purchaseDate,
            Long purchasePriceMinor,
            String currency,
            LocalDate warrantyStartDate,
            LocalDate warrantyExpirationDate,
            String seller,
            String attachmentId,
            String receiptReference,
            String notes
    ) {}

    public record UpdateWarrantyCommand(
            String productName,
            String brand,
            String model,
            String serialNumber,
            LocalDate purchaseDate,
            boolean purchasePriceProvided,
            Long purchasePriceMinor,
            String currency,
            LocalDate warrantyStartDate,
            LocalDate warrantyExpirationDate,
            String seller,
            boolean attachmentIdProvided,
            String attachmentId,
            String receiptReference,
            String notes
    ) {}

    public record CreateExpiringDocumentCommand(
            String documentName,
            String documentCategory,
            String issuingAuthority,
            String documentNumber,
            LocalDate issueDate,
            LocalDate expirationDate,
            String attachmentId,
            String documentReference,
            String notes
    ) {}

    public record UpdateExpiringDocumentCommand(
            String documentName,
            String documentCategory,
            String issuingAuthority,
            String documentNumber,
            boolean issueDateProvided,
            LocalDate issueDate,
            LocalDate expirationDate,
            boolean attachmentIdProvided,
            String attachmentId,
            String documentReference,
            String notes
    ) {}

    private final PersonalAdminRepository repository;
    private final CommitmentService commitmentService;
    private final ReminderService reminderService;
    private final SettingsService settingsService;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    public PersonalAdminService(
            PersonalAdminRepository repository,
            CommitmentService commitmentService,
            ReminderService reminderService,
            SettingsService settingsService,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.commitmentService = commitmentService;
        this.reminderService = reminderService;
        this.settingsService = settingsService;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
    }

    // ==================== OVERVIEW ====================

    @Transactional(readOnly = true)
    public PersonalAdminOverview getOverview(String requestedTimezone) {
        ZoneId zone = resolveZone(requestedTimezone);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();

        List<AdminBill> activeBills = repository.findAllActiveBills(today);
        List<AdminSubscription> activeSubs = repository.findAllActiveSubscriptions(today);
        List<AdminInsurancePolicy> activePolicies = repository.findAllActiveInsurance(today);
        List<AdminWarranty> warranties = repository.findAllWarranties(today);
        List<AdminExpiringDocument> documents = repository.findAllExpiringDocuments(today);

        long billsDueSoon = 0;
        long overdueBills = 0;
        List<ObligationTimelineItem> timeline = new ArrayList<>();

        for (AdminBill b : activeBills) {
            if (b.effectiveStatus() == BillEffectiveStatus.OVERDUE) {
                overdueBills++;
            } else if (b.effectiveStatus() == BillEffectiveStatus.DUE) {
                billsDueSoon++;
            }
            if (b.daysUntilDue() <= 30) {
                timeline.add(new ObligationTimelineItem(
                        b.id(), "BILL", b.title(), b.provider(),
                        b.dueDate(), b.daysUntilDue(), b.effectiveStatus().name(),
                        b.effectiveStatus() == BillEffectiveStatus.OVERDUE,
                        b.amountMinor(), b.currency()));
            }
        }

        long upcomingSubRenewals = 0;
        for (AdminSubscription s : activeSubs) {
            if (s.renewalApproaching()) {
                upcomingSubRenewals++;
            }
            if (s.nextRenewalDate() != null && s.daysUntilRenewal() != null && s.daysUntilRenewal() <= 30) {
                boolean isOverdue = s.daysUntilRenewal() < 0;
                String st = isOverdue ? "OVERDUE" : (s.renewalApproaching() ? "RENEWAL_APPROACHING" : "ACTIVE");
                timeline.add(new ObligationTimelineItem(
                        s.id(), "SUBSCRIPTION", s.name(), s.provider(),
                        s.nextRenewalDate(), s.daysUntilRenewal(), st, isOverdue,
                        s.costMinor(), s.currency()));
            }
        }

        long insuranceRenewals = 0;
        long overdueInsurance = 0;
        for (AdminInsurancePolicy p : activePolicies) {
            if (p.effectiveStatus() == ExpiryEffectiveStatus.EXPIRED) {
                overdueInsurance++;
            } else if (p.effectiveStatus() == ExpiryEffectiveStatus.EXPIRING_SOON) {
                insuranceRenewals++;
            }
            if (p.daysUntilExpiration() <= 60) {
                timeline.add(new ObligationTimelineItem(
                        p.id(), "INSURANCE", p.policyName(), p.provider(),
                        p.expirationDate(), p.daysUntilExpiration(), p.effectiveStatus().name(),
                        p.effectiveStatus() == ExpiryEffectiveStatus.EXPIRED,
                        p.premiumMinor(), p.currency()));
            }
        }

        long activeWarranties = 0;
        long expiringWarranties = 0;
        for (AdminWarranty w : warranties) {
            if (w.effectiveStatus() != ExpiryEffectiveStatus.EXPIRED) {
                activeWarranties++;
            }
            if (w.effectiveStatus() == ExpiryEffectiveStatus.EXPIRING_SOON) {
                expiringWarranties++;
            }
            if (w.daysUntilExpiration() >= -7 && w.daysUntilExpiration() <= 60) {
                timeline.add(new ObligationTimelineItem(
                        w.id(), "WARRANTY", w.productName(), w.brand(),
                        w.warrantyExpirationDate(), w.daysUntilExpiration(), w.effectiveStatus().name(),
                        w.effectiveStatus() == ExpiryEffectiveStatus.EXPIRED,
                        w.purchasePriceMinor(), w.currency()));
            }
        }

        long activeDocuments = 0;
        long expiringDocs = 0;
        long expiredDocs = 0;
        for (AdminExpiringDocument d : documents) {
            if (d.effectiveStatus() == ExpiryEffectiveStatus.EXPIRED) {
                expiredDocs++;
            } else {
                activeDocuments++;
                if (d.effectiveStatus() == ExpiryEffectiveStatus.EXPIRING_SOON) {
                    expiringDocs++;
                }
            }
            if (d.daysUntilExpiration() <= 60) {
                // Never include documentNumber in timeline/dashboard summaries
                timeline.add(new ObligationTimelineItem(
                        d.id(), "DOCUMENT", d.documentName(), d.issuingAuthority(),
                        d.expirationDate(), d.daysUntilExpiration(), d.effectiveStatus().name(),
                        d.effectiveStatus() == ExpiryEffectiveStatus.EXPIRED,
                        null, null));
            }
        }

        timeline.sort(Comparator.comparing(ObligationTimelineItem::targetDate));
        if (timeline.size() > TIMELINE_LIMIT) {
            timeline = timeline.subList(0, TIMELINE_LIMIT);
        }

        long totalActive = activeBills.size() + activeSubs.size() + activePolicies.size() + activeWarranties + activeDocuments;
        long overdueObligations = overdueBills + overdueInsurance + expiredDocs;

        return new PersonalAdminOverview(
                resolveDefaultCurrency(),
                zone.getId(),
                totalActive,
                billsDueSoon,
                overdueBills,
                upcomingSubRenewals,
                insuranceRenewals,
                expiringWarranties,
                expiringDocs,
                overdueObligations,
                computeCurrencySummaries(activeSubs),
                timeline
        );
    }

    // ==================== BILLS ====================

    @Transactional
    public AdminBill createBill(CreateBillCommand cmd) {
        String title = PersonalAdminModels.requireNonBlank(cmd.title(), "title", 200);
        String provider = PersonalAdminModels.sanitizeOptional(cmd.provider(), 160);
        String category = PersonalAdminModels.sanitizeOptional(cmd.category(), 64);
        if (category.isEmpty()) category = "UTILITIES";
        if (cmd.amountMinor() == null) {
            throw new DomainValidationException("Missing bill amount", "Field 'amountMinor' is required.");
        }
        long amountMinor = PersonalAdminModels.validateNonNegativeAmount(cmd.amountMinor(), "amountMinor");
        String currency = CurrencyRules.validateRequiredCurrency(cmd.currency(), resolveDefaultCurrency());
        BillingFrequency freq = BillingFrequency.parse(cmd.billingFrequency());
        Integer customDays = freq.validateCustomInterval(cmd.customIntervalDays());
        if (cmd.dueDate() == null) {
            throw new DomainValidationException("Missing due date", "Field 'dueDate' is required.");
        }
        if (cmd.billingDate() != null) {
            PersonalAdminModels.validateDateOrder(cmd.billingDate(), cmd.dueDate(), "billingDate", "dueDate");
        }
        String paymentMethod = validatePaymentMethodText(cmd.paymentMethod());
        String notes = PersonalAdminModels.sanitizeOptional(cmd.notes(), 2000);
        String attachmentId = validateAttachmentId(cmd.attachmentId());
        String docRef = PersonalAdminModels.sanitizeOptional(cmd.documentReference(), 255);

        ZoneId zone = resolveZone(null);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();
        Instant now = clock.instant();
        String id = TimeAndIdConfiguration.newEntityId();

        String commitmentId = syncCommitment(
                null, "Bill: " + title, provider.isEmpty() ? "Personal Admin bill" : "Provider: " + provider,
                CommitmentType.BILL_PAYMENT, CurrencyRules.toMajorUnits(amountMinor, currency), currency,
                dateToMorningInstant(cmd.dueDate(), zone), CommitmentStatus.UPCOMING);
        String reminderId = syncReminder(
                null, "Bill due: " + title,
                "Due on " + cmd.dueDate() + (provider.isEmpty() ? "" : " (" + provider + ")"),
                ReminderSourceType.COMMITMENT, commitmentId,
                computeReminderInstant(cmd.dueDate(), zone, 1), zone.getId(), true);

        AdminBill bill = new AdminBill(
                id, title, provider, category, amountMinor, currency, freq, customDays,
                cmd.billingDate(), cmd.dueDate(), BillStoredStatus.UPCOMING,
                PersonalAdminModels.deriveBillStatus(BillStoredStatus.UPCOMING, cmd.dueDate(), today),
                ChronoUnit.DAYS.between(today, cmd.dueDate()),
                paymentMethod, notes, attachmentId, docRef, commitmentId, reminderId,
                null, now, now);
        repository.insertBill(bill);
        publishBillSearchUpsert(bill);
        log.info("Created admin bill (id={}, frequency={}, currency={})", id, freq, currency);
        return repository.findBillById(id, today).orElseThrow();
    }

    @Transactional(readOnly = true)
    public Pagination.PageResponse<AdminBill> listBills(
            String status, String category, String query, Pagination.PageRequest pageRequest) {
        LocalDate today = clock.instant().atZone(resolveZone(null)).toLocalDate();
        return repository.listBills(status, category, query, today, pageRequest);
    }

    @Transactional(readOnly = true)
    public AdminBill getBill(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        LocalDate today = clock.instant().atZone(resolveZone(null)).toLocalDate();
        return repository.findBillById(id, today)
                .orElseThrow(() -> new ResourceNotFoundException("Bill", id));
    }

    @Transactional
    public AdminBill updateBill(String id, UpdateBillCommand cmd) {
        AdminBill cur = getBill(id);
        ZoneId zone = resolveZone(null);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();

        String title = cmd.title() != null ? PersonalAdminModels.requireNonBlank(cmd.title(), "title", 200) : cur.title();
        String provider = cmd.provider() != null ? PersonalAdminModels.sanitizeOptional(cmd.provider(), 160) : cur.provider();
        String category = cmd.category() != null ? PersonalAdminModels.sanitizeOptional(cmd.category(), 64) : cur.category();
        if (category.isEmpty()) category = "UTILITIES";
        long amountMinor = cmd.amountMinor() != null
                ? PersonalAdminModels.validateNonNegativeAmount(cmd.amountMinor(), "amountMinor")
                : cur.amountMinor();
        String currency = cmd.currency() != null ? CurrencyRules.validateRequiredCurrency(cmd.currency(), cur.currency()) : cur.currency();
        BillingFrequency freq = cmd.billingFrequency() != null ? BillingFrequency.parse(cmd.billingFrequency()) : cur.billingFrequency();
        Integer customDays = freq.validateCustomInterval(cmd.customIntervalDays() != null ? cmd.customIntervalDays() : cur.customIntervalDays());
        LocalDate billingDate = cmd.billingDateProvided() ? cmd.billingDate() : cur.billingDate();
        LocalDate dueDate = cmd.dueDate() != null ? cmd.dueDate() : cur.dueDate();
        if (billingDate != null) {
            PersonalAdminModels.validateDateOrder(billingDate, dueDate, "billingDate", "dueDate");
        }
        BillStoredStatus nextStatus = cmd.status() != null ? BillStoredStatus.parse(cmd.status()) : cur.status();
        String paymentMethod = cmd.paymentMethod() != null ? validatePaymentMethodText(cmd.paymentMethod()) : cur.paymentMethod();
        String notes = cmd.notes() != null ? PersonalAdminModels.sanitizeOptional(cmd.notes(), 2000) : cur.notes();
        String attachmentId = cmd.attachmentIdProvided() ? validateAttachmentId(cmd.attachmentId()) : cur.attachmentId();
        String docRef = cmd.documentReference() != null ? PersonalAdminModels.sanitizeOptional(cmd.documentReference(), 255) : cur.documentReference();

        CommitmentStatus commStatus = switch (nextStatus) {
            case UPCOMING -> CommitmentStatus.UPCOMING;
            case PAID -> CommitmentStatus.COMPLETED;
            case CANCELLED -> CommitmentStatus.CANCELLED;
        };
        String commitmentId = syncCommitment(
                cur.linkedCommitmentId(), "Bill: " + title,
                provider.isEmpty() ? "Personal Admin bill" : "Provider: " + provider,
                CommitmentType.BILL_PAYMENT, CurrencyRules.toMajorUnits(amountMinor, currency), currency,
                dateToMorningInstant(dueDate, zone), commStatus);
        String reminderId = syncReminder(
                cur.linkedReminderId(), "Bill due: " + title,
                "Due on " + dueDate + (provider.isEmpty() ? "" : " (" + provider + ")"),
                ReminderSourceType.COMMITMENT, commitmentId,
                computeReminderInstant(dueDate, zone, 1), zone.getId(), nextStatus == BillStoredStatus.UPCOMING);

        Instant now = clock.instant();
        AdminBill updated = new AdminBill(
                cur.id(), title, provider, category, amountMinor, currency, freq, customDays,
                billingDate, dueDate, nextStatus,
                PersonalAdminModels.deriveBillStatus(nextStatus, dueDate, today),
                ChronoUnit.DAYS.between(today, dueDate),
                paymentMethod, notes, attachmentId, docRef, commitmentId, reminderId,
                cur.archivedAt(), cur.createdAt(), now);
        repository.updateBill(updated);
        publishBillSearchUpsert(updated);
        log.info("Updated admin bill (id={}, status={})", id, nextStatus);
        return repository.findBillById(id, today).orElseThrow();
    }

    @Transactional
    public void deleteBill(String id) {
        AdminBill cur = getBill(id);
        Instant now = clock.instant();
        cancelReminderQuietly(cur.linkedReminderId());
        cancelCommitmentQuietly(cur.linkedCommitmentId());
        repository.updateBill(new AdminBill(
                cur.id(), cur.title(), cur.provider(), cur.category(), cur.amountMinor(), cur.currency(),
                cur.billingFrequency(), cur.customIntervalDays(), cur.billingDate(), cur.dueDate(),
                BillStoredStatus.CANCELLED, BillEffectiveStatus.CANCELLED, cur.daysUntilDue(),
                cur.paymentMethod(), cur.notes(), cur.attachmentId(), cur.documentReference(),
                cur.linkedCommitmentId(), cur.linkedReminderId(), now, cur.createdAt(), now));
        log.info("Archived admin bill (id={})", id);
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexRemoveEvent("BILL", id));
    }

    @Transactional
    public RecordPaymentResult recordBillPayment(String billId, RecordPaymentCommand cmd) {
        AdminBill cur = getBill(billId);
        if (cur.status() == BillStoredStatus.CANCELLED) {
            throw new DomainConflictException("Bill is cancelled", "Cannot record a payment for a cancelled bill.");
        }
        ZoneId zone = resolveZone(null);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();
        LocalDate payDate = cmd.paymentDate() != null ? cmd.paymentDate() : today;
        long paidMinor = cmd.amountPaidMinor() != null
                ? PersonalAdminModels.validateNonNegativeAmount(cmd.amountPaidMinor(), "amountPaidMinor")
                : cur.amountMinor();
        String currency = CurrencyRules.validateRequiredCurrency(cmd.currency(), cur.currency());
        String refId = PersonalAdminModels.sanitizeOptional(cmd.referenceId(), 120);
        String method = cmd.paymentMethod() != null ? validatePaymentMethodText(cmd.paymentMethod()) : cur.paymentMethod();
        String notes = PersonalAdminModels.sanitizeOptional(cmd.notes(), 1000);
        boolean advance = cmd.advanceToNextCycle() == null || cmd.advanceToNextCycle();

        Instant now = clock.instant();
        BillPaymentRecord payment = new BillPaymentRecord(
                TimeAndIdConfiguration.newEntityId(),
                cur.id(), payDate, paidMinor, currency, refId, method, notes, now);
        repository.insertBillPayment(payment);

        LocalDate nextDueDate = cur.dueDate();
        BillStoredStatus nextStatus = BillStoredStatus.PAID;
        CommitmentStatus commStatus = CommitmentStatus.COMPLETED;
        boolean reminderActive = false;

        if (advance) {
            nextDueDate = cur.billingFrequency().nextDate(cur.dueDate(), cur.customIntervalDays(), zone.getId());
            nextStatus = BillStoredStatus.UPCOMING;
            commStatus = CommitmentStatus.UPCOMING;
            reminderActive = true;
        }

        String commitmentId = syncCommitment(
                cur.linkedCommitmentId(), "Bill: " + cur.title(),
                cur.provider().isEmpty() ? "Personal Admin bill" : "Provider: " + cur.provider(),
                CommitmentType.BILL_PAYMENT, CurrencyRules.toMajorUnits(cur.amountMinor(), cur.currency()),
                cur.currency(), dateToMorningInstant(nextDueDate, zone), commStatus);
        String reminderId = syncReminder(
                cur.linkedReminderId(), "Bill due: " + cur.title(),
                "Due on " + nextDueDate + (cur.provider().isEmpty() ? "" : " (" + cur.provider() + ")"),
                ReminderSourceType.COMMITMENT, commitmentId,
                computeReminderInstant(nextDueDate, zone, 1), zone.getId(), reminderActive);

        AdminBill updated = new AdminBill(
                cur.id(), cur.title(), cur.provider(), cur.category(), cur.amountMinor(), cur.currency(),
                cur.billingFrequency(), cur.customIntervalDays(), cur.billingDate(), nextDueDate,
                nextStatus, PersonalAdminModels.deriveBillStatus(nextStatus, nextDueDate, today),
                ChronoUnit.DAYS.between(today, nextDueDate),
                cur.paymentMethod(), cur.notes(), cur.attachmentId(), cur.documentReference(),
                commitmentId, reminderId, cur.archivedAt(), cur.createdAt(), now);
        repository.updateBill(updated);
        publishBillSearchUpsert(updated);

        log.info("Recorded manual bill payment (billId={}, paymentId={}, advanceToNextCycle={})",
                cur.id(), payment.id(), advance);
        return new RecordPaymentResult(payment, repository.findBillById(cur.id(), today).orElseThrow());
    }

    @Transactional(readOnly = true)
    public List<BillPaymentRecord> listBillPayments(String billId) {
        getBill(billId);
        return repository.listBillPayments(billId);
    }

    // ==================== SUBSCRIPTIONS ====================

    @Transactional
    public AdminSubscription createSubscription(CreateSubscriptionCommand cmd) {
        String name = PersonalAdminModels.requireNonBlank(cmd.name(), "name", 200);
        String provider = PersonalAdminModels.sanitizeOptional(cmd.provider(), 160);
        String category = PersonalAdminModels.sanitizeOptional(cmd.category(), 64);
        if (category.isEmpty()) category = "SOFTWARE";
        if (cmd.costMinor() == null) {
            throw new DomainValidationException("Missing cost", "Field 'costMinor' is required.");
        }
        long costMinor = PersonalAdminModels.validateNonNegativeAmount(cmd.costMinor(), "costMinor");
        String currency = CurrencyRules.validateRequiredCurrency(cmd.currency(), resolveDefaultCurrency());
        BillingFrequency freq = BillingFrequency.parse(cmd.billingFrequency());
        Integer customDays = freq.validateCustomInterval(cmd.customIntervalDays());

        ZoneId zone = resolveZone(null);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();
        LocalDate startDate = cmd.startDate() != null ? cmd.startDate() : today;
        LocalDate nextRenewal = cmd.nextRenewalDate() != null
                ? cmd.nextRenewalDate()
                : freq.nextDate(startDate, customDays, zone.getId());
        PersonalAdminModels.validateDateOrder(startDate, nextRenewal, "startDate", "nextRenewalDate");

        boolean autoRenew = cmd.autoRenew() == null || cmd.autoRenew();
        String websiteUrl = PersonalAdminModels.validateWebsiteUrl(cmd.websiteUrl());
        String notes = PersonalAdminModels.sanitizeOptional(cmd.notes(), 2000);

        Instant now = clock.instant();
        String id = TimeAndIdConfiguration.newEntityId();

        String commitmentId = syncCommitment(
                null, "Subscription renewal: " + name,
                provider.isEmpty() ? "Recurring subscription" : "Provider: " + provider,
                CommitmentType.SUBSCRIPTION, CurrencyRules.toMajorUnits(costMinor, currency), currency,
                dateToMorningInstant(nextRenewal, zone), CommitmentStatus.UPCOMING);
        String reminderId = syncReminder(
                null, "Subscription renewing: " + name,
                "Renews on " + nextRenewal + (provider.isEmpty() ? "" : " (" + provider + ")"),
                ReminderSourceType.COMMITMENT, commitmentId,
                computeReminderInstant(nextRenewal, zone, 3), zone.getId(), true);

        AdminSubscription sub = new AdminSubscription(
                id, name, provider, category, costMinor, currency, freq, customDays,
                freq.monthlyEquivalentMinor(costMinor, customDays),
                freq.annualEquivalentMinor(costMinor, customDays),
                startDate, nextRenewal, null, autoRenew, SubscriptionStatus.ACTIVE,
                false, ChronoUnit.DAYS.between(today, nextRenewal),
                websiteUrl, notes, commitmentId, reminderId, null, now, now);
        repository.insertSubscription(sub);
        publishSubscriptionSearchUpsert(sub);
        log.info("Created admin subscription (id={}, frequency={}, currency={})", id, freq, currency);
        return repository.findSubscriptionById(id, today).orElseThrow();
    }

    @Transactional(readOnly = true)
    public SubscriptionListResponse listSubscriptions(
            String status, String category, String query, Pagination.PageRequest pageRequest) {
        LocalDate today = clock.instant().atZone(resolveZone(null)).toLocalDate();
        Pagination.PageResponse<AdminSubscription> page = repository.listSubscriptions(status, category, query, today, pageRequest);
        List<AdminSubscription> allActive = repository.findAllActiveSubscriptions(today);
        return new SubscriptionListResponse(
                page.items(), page.page().page(), page.page().size(),
                page.page().totalElements(), page.page().totalPages(),
                computeCurrencySummaries(allActive));
    }

    @Transactional(readOnly = true)
    public AdminSubscription getSubscription(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        LocalDate today = clock.instant().atZone(resolveZone(null)).toLocalDate();
        return repository.findSubscriptionById(id, today)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription", id));
    }

    @Transactional
    public AdminSubscription updateSubscription(String id, UpdateSubscriptionCommand cmd) {
        AdminSubscription cur = getSubscription(id);
        ZoneId zone = resolveZone(null);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();

        String name = cmd.name() != null ? PersonalAdminModels.requireNonBlank(cmd.name(), "name", 200) : cur.name();
        String provider = cmd.provider() != null ? PersonalAdminModels.sanitizeOptional(cmd.provider(), 160) : cur.provider();
        String category = cmd.category() != null ? PersonalAdminModels.sanitizeOptional(cmd.category(), 64) : cur.category();
        if (category.isEmpty()) category = "SOFTWARE";
        long costMinor = cmd.costMinor() != null
                ? PersonalAdminModels.validateNonNegativeAmount(cmd.costMinor(), "costMinor")
                : cur.costMinor();
        String currency = cmd.currency() != null ? CurrencyRules.validateRequiredCurrency(cmd.currency(), cur.currency()) : cur.currency();
        BillingFrequency freq = cmd.billingFrequency() != null ? BillingFrequency.parse(cmd.billingFrequency()) : cur.billingFrequency();
        Integer customDays = freq.validateCustomInterval(cmd.customIntervalDays() != null ? cmd.customIntervalDays() : cur.customIntervalDays());
        LocalDate startDate = cmd.startDate() != null ? cmd.startDate() : cur.startDate();
        LocalDate nextRenewal = cmd.nextRenewalDateProvided() ? cmd.nextRenewalDate() : cur.nextRenewalDate();
        SubscriptionStatus nextStatus = cmd.status() != null ? SubscriptionStatus.parse(cmd.status()) : cur.status();
        LocalDate cancellationDate = cmd.cancellationDateProvided() ? cmd.cancellationDate() : cur.cancellationDate();
        if (nextStatus == SubscriptionStatus.CANCELLED && cancellationDate == null) {
            cancellationDate = today;
        }
        if (nextStatus == SubscriptionStatus.ACTIVE) {
            cancellationDate = null;
            if (nextRenewal == null) {
                nextRenewal = freq.nextDate(startDate, customDays, zone.getId());
            }
        }
        if (nextRenewal != null) {
            PersonalAdminModels.validateDateOrder(startDate, nextRenewal, "startDate", "nextRenewalDate");
        }
        boolean autoRenew = cmd.autoRenew() != null ? cmd.autoRenew() : cur.autoRenew();
        String websiteUrl = cmd.websiteUrl() != null ? PersonalAdminModels.validateWebsiteUrl(cmd.websiteUrl()) : cur.websiteUrl();
        String notes = cmd.notes() != null ? PersonalAdminModels.sanitizeOptional(cmd.notes(), 2000) : cur.notes();

        boolean active = nextStatus == SubscriptionStatus.ACTIVE && nextRenewal != null;
        String commitmentId = syncCommitment(
                cur.linkedCommitmentId(), "Subscription renewal: " + name,
                provider.isEmpty() ? "Recurring subscription" : "Provider: " + provider,
                CommitmentType.SUBSCRIPTION, CurrencyRules.toMajorUnits(costMinor, currency), currency,
                nextRenewal != null ? dateToMorningInstant(nextRenewal, zone) : null,
                active ? CommitmentStatus.UPCOMING : CommitmentStatus.CANCELLED);
        String reminderId = syncReminder(
                cur.linkedReminderId(), "Subscription renewing: " + name,
                nextRenewal != null ? "Renews on " + nextRenewal : "Subscription cancelled",
                ReminderSourceType.COMMITMENT, commitmentId,
                nextRenewal != null ? computeReminderInstant(nextRenewal, zone, 3) : null,
                zone.getId(), active);

        Instant now = clock.instant();
        AdminSubscription updated = new AdminSubscription(
                cur.id(), name, provider, category, costMinor, currency, freq, customDays,
                freq.monthlyEquivalentMinor(costMinor, customDays),
                freq.annualEquivalentMinor(costMinor, customDays),
                startDate, nextRenewal, cancellationDate, autoRenew, nextStatus,
                false, nextRenewal != null ? ChronoUnit.DAYS.between(today, nextRenewal) : null,
                websiteUrl, notes, commitmentId, reminderId, cur.archivedAt(), cur.createdAt(), now);
        repository.updateSubscription(updated);
        publishSubscriptionSearchUpsert(updated);
        log.info("Updated admin subscription (id={}, status={})", id, nextStatus);
        return repository.findSubscriptionById(id, today).orElseThrow();
    }

    @Transactional
    public void deleteSubscription(String id) {
        AdminSubscription cur = getSubscription(id);
        Instant now = clock.instant();
        cancelReminderQuietly(cur.linkedReminderId());
        cancelCommitmentQuietly(cur.linkedCommitmentId());
        repository.updateSubscription(new AdminSubscription(
                cur.id(), cur.name(), cur.provider(), cur.category(), cur.costMinor(), cur.currency(),
                cur.billingFrequency(), cur.customIntervalDays(),
                cur.monthlyEquivalentMinor(), cur.annualEquivalentMinor(),
                cur.startDate(), cur.nextRenewalDate(), cur.cancellationDate(), false,
                SubscriptionStatus.CANCELLED, false, cur.daysUntilRenewal(),
                cur.websiteUrl(), cur.notes(), cur.linkedCommitmentId(), cur.linkedReminderId(),
                now, cur.createdAt(), now));
        log.info("Archived admin subscription (id={})", id);
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexRemoveEvent("SUBSCRIPTION", id));
    }

    // ==================== INSURANCE ====================

    @Transactional
    public AdminInsurancePolicy createInsurance(CreateInsuranceCommand cmd) {
        String policyName = PersonalAdminModels.requireNonBlank(cmd.policyName(), "policyName", 200);
        String provider = PersonalAdminModels.sanitizeOptional(cmd.provider(), 160);
        String policyNumber = PersonalAdminModels.sanitizeOptional(cmd.policyNumber(), 80);
        InsuranceCoverageType coverage = InsuranceCoverageType.parse(cmd.coverageType());
        if (cmd.premiumMinor() == null) {
            throw new DomainValidationException("Missing premium", "Field 'premiumMinor' is required.");
        }
        long premiumMinor = PersonalAdminModels.validateNonNegativeAmount(cmd.premiumMinor(), "premiumMinor");
        String currency = CurrencyRules.validateRequiredCurrency(cmd.currency(), resolveDefaultCurrency());
        if (cmd.startDate() == null || cmd.expirationDate() == null) {
            throw new DomainValidationException("Missing policy dates", "Fields 'startDate' and 'expirationDate' are required.");
        }
        PersonalAdminModels.validateDateOrder(cmd.startDate(), cmd.expirationDate(), "startDate", "expirationDate");
        BillingFrequency freq = cmd.renewalFrequency() != null ? BillingFrequency.parse(cmd.renewalFrequency()) : BillingFrequency.YEARLY;
        Integer customDays = freq.validateCustomInterval(cmd.customIntervalDays());
        String notes = PersonalAdminModels.sanitizeOptional(cmd.notes(), 2000);
        String attachmentId = validateAttachmentId(cmd.attachmentId());
        String docRef = PersonalAdminModels.sanitizeOptional(cmd.documentReference(), 255);

        ZoneId zone = resolveZone(null);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();
        Instant now = clock.instant();
        String id = TimeAndIdConfiguration.newEntityId();

        // Never place policyNumber into commitment or reminder text
        String commitmentId = syncCommitment(
                null, "Insurance renewal: " + policyName,
                coverage.name() + " policy" + (provider.isEmpty() ? "" : " (" + provider + ")"),
                CommitmentType.INSURANCE, CurrencyRules.toMajorUnits(premiumMinor, currency), currency,
                dateToMorningInstant(cmd.expirationDate(), zone), CommitmentStatus.UPCOMING);
        String reminderId = syncReminder(
                null, "Insurance expiring: " + policyName,
                "Policy expires on " + cmd.expirationDate(),
                ReminderSourceType.COMMITMENT, commitmentId,
                computeReminderInstant(cmd.expirationDate(), zone, 14), zone.getId(), true);

        AdminInsurancePolicy policy = new AdminInsurancePolicy(
                id, policyName, provider, policyNumber, PersonalAdminModels.maskSensitiveIdentifier(policyNumber),
                coverage, premiumMinor, currency, cmd.startDate(), cmd.expirationDate(), freq, customDays,
                PolicyStatus.ACTIVE,
                PersonalAdminModels.deriveExpiryStatus(cmd.expirationDate(), today, false),
                ChronoUnit.DAYS.between(today, cmd.expirationDate()),
                notes, attachmentId, docRef, commitmentId, reminderId, null, now, now);
        repository.insertInsurance(policy);
        publishInsuranceSearchUpsert(policy);
        log.info("Created admin insurance policy (id={}, coverageType={})", id, coverage);
        return repository.findInsuranceById(id, today).orElseThrow();
    }

    @Transactional(readOnly = true)
    public Pagination.PageResponse<AdminInsurancePolicy> listInsurance(
            String coverageType, String status, String query, Pagination.PageRequest pageRequest) {
        LocalDate today = clock.instant().atZone(resolveZone(null)).toLocalDate();
        return repository.listInsurance(coverageType, status, query, today, pageRequest);
    }

    @Transactional(readOnly = true)
    public AdminInsurancePolicy getInsurance(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        LocalDate today = clock.instant().atZone(resolveZone(null)).toLocalDate();
        return repository.findInsuranceById(id, today)
                .orElseThrow(() -> new ResourceNotFoundException("InsurancePolicy", id));
    }

    @Transactional
    public AdminInsurancePolicy updateInsurance(String id, UpdateInsuranceCommand cmd) {
        AdminInsurancePolicy cur = getInsurance(id);
        ZoneId zone = resolveZone(null);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();

        String policyName = cmd.policyName() != null ? PersonalAdminModels.requireNonBlank(cmd.policyName(), "policyName", 200) : cur.policyName();
        String provider = cmd.provider() != null ? PersonalAdminModels.sanitizeOptional(cmd.provider(), 160) : cur.provider();
        String policyNumber = cmd.policyNumber() != null ? PersonalAdminModels.sanitizeOptional(cmd.policyNumber(), 80) : cur.policyNumber();
        InsuranceCoverageType coverage = cmd.coverageType() != null ? InsuranceCoverageType.parse(cmd.coverageType()) : cur.coverageType();
        long premiumMinor = cmd.premiumMinor() != null
                ? PersonalAdminModels.validateNonNegativeAmount(cmd.premiumMinor(), "premiumMinor")
                : cur.premiumMinor();
        String currency = cmd.currency() != null ? CurrencyRules.validateRequiredCurrency(cmd.currency(), cur.currency()) : cur.currency();
        LocalDate startDate = cmd.startDate() != null ? cmd.startDate() : cur.startDate();
        LocalDate expDate = cmd.expirationDate() != null ? cmd.expirationDate() : cur.expirationDate();
        PersonalAdminModels.validateDateOrder(startDate, expDate, "startDate", "expirationDate");
        BillingFrequency freq = cmd.renewalFrequency() != null ? BillingFrequency.parse(cmd.renewalFrequency()) : cur.renewalFrequency();
        Integer customDays = freq.validateCustomInterval(cmd.customIntervalDays() != null ? cmd.customIntervalDays() : cur.customIntervalDays());
        PolicyStatus nextStatus = cmd.status() != null ? PolicyStatus.parse(cmd.status()) : cur.status();
        String notes = cmd.notes() != null ? PersonalAdminModels.sanitizeOptional(cmd.notes(), 2000) : cur.notes();
        String attachmentId = cmd.attachmentIdProvided() ? validateAttachmentId(cmd.attachmentId()) : cur.attachmentId();
        String docRef = cmd.documentReference() != null ? PersonalAdminModels.sanitizeOptional(cmd.documentReference(), 255) : cur.documentReference();

        boolean active = nextStatus == PolicyStatus.ACTIVE;
        String commitmentId = syncCommitment(
                cur.linkedCommitmentId(), "Insurance renewal: " + policyName,
                coverage.name() + " policy" + (provider.isEmpty() ? "" : " (" + provider + ")"),
                CommitmentType.INSURANCE, CurrencyRules.toMajorUnits(premiumMinor, currency), currency,
                dateToMorningInstant(expDate, zone), active ? CommitmentStatus.UPCOMING : CommitmentStatus.CANCELLED);
        String reminderId = syncReminder(
                cur.linkedReminderId(), "Insurance expiring: " + policyName,
                "Policy expires on " + expDate,
                ReminderSourceType.COMMITMENT, commitmentId,
                computeReminderInstant(expDate, zone, 14), zone.getId(), active);

        Instant now = clock.instant();
        AdminInsurancePolicy updated = new AdminInsurancePolicy(
                cur.id(), policyName, provider, policyNumber, PersonalAdminModels.maskSensitiveIdentifier(policyNumber),
                coverage, premiumMinor, currency, startDate, expDate, freq, customDays, nextStatus,
                PersonalAdminModels.deriveExpiryStatus(expDate, today, !active),
                ChronoUnit.DAYS.between(today, expDate),
                notes, attachmentId, docRef, commitmentId, reminderId, cur.archivedAt(), cur.createdAt(), now);
        repository.updateInsurance(updated);
        publishInsuranceSearchUpsert(updated);
        log.info("Updated admin insurance policy (id={}, status={})", id, nextStatus);
        return repository.findInsuranceById(id, today).orElseThrow();
    }

    @Transactional
    public void deleteInsurance(String id) {
        AdminInsurancePolicy cur = getInsurance(id);
        Instant now = clock.instant();
        cancelReminderQuietly(cur.linkedReminderId());
        cancelCommitmentQuietly(cur.linkedCommitmentId());
        repository.updateInsurance(new AdminInsurancePolicy(
                cur.id(), cur.policyName(), cur.provider(), cur.policyNumber(), cur.maskedPolicyNumber(),
                cur.coverageType(), cur.premiumMinor(), cur.currency(), cur.startDate(), cur.expirationDate(),
                cur.renewalFrequency(), cur.customIntervalDays(), PolicyStatus.CANCELLED,
                ExpiryEffectiveStatus.CANCELLED, cur.daysUntilExpiration(),
                cur.notes(), cur.attachmentId(), cur.documentReference(),
                cur.linkedCommitmentId(), cur.linkedReminderId(), now, cur.createdAt(), now));
        log.info("Archived admin insurance policy (id={})", id);
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexRemoveEvent("INSURANCE", id));
    }

    // ==================== WARRANTIES ====================

    @Transactional
    public AdminWarranty createWarranty(CreateWarrantyCommand cmd) {
        String productName = PersonalAdminModels.requireNonBlank(cmd.productName(), "productName", 200);
        String brand = PersonalAdminModels.sanitizeOptional(cmd.brand(), 120);
        String model = PersonalAdminModels.sanitizeOptional(cmd.model(), 120);
        String serial = PersonalAdminModels.sanitizeOptional(cmd.serialNumber(), 120);
        if (cmd.purchaseDate() == null || cmd.warrantyStartDate() == null || cmd.warrantyExpirationDate() == null) {
            throw new DomainValidationException(
                    "Missing warranty dates",
                    "Fields 'purchaseDate', 'warrantyStartDate', and 'warrantyExpirationDate' are required.");
        }
        PersonalAdminModels.validateDateOrder(cmd.warrantyStartDate(), cmd.warrantyExpirationDate(),
                "warrantyStartDate", "warrantyExpirationDate");
        Long priceMinor = null;
        String currency = null;
        if (cmd.purchasePriceMinor() != null) {
            priceMinor = PersonalAdminModels.validateNonNegativeAmount(cmd.purchasePriceMinor(), "purchasePriceMinor");
            currency = CurrencyRules.validateRequiredCurrency(cmd.currency(), resolveDefaultCurrency());
        } else if (cmd.currency() != null && !cmd.currency().isBlank()) {
            currency = CurrencyRules.validateRequiredCurrency(cmd.currency(), resolveDefaultCurrency());
        }
        String seller = PersonalAdminModels.sanitizeOptional(cmd.seller(), 160);
        String attachmentId = validateAttachmentId(cmd.attachmentId());
        String receiptRef = PersonalAdminModels.sanitizeOptional(cmd.receiptReference(), 255);
        String notes = PersonalAdminModels.sanitizeOptional(cmd.notes(), 2000);

        ZoneId zone = resolveZone(null);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();
        Instant now = clock.instant();
        String id = TimeAndIdConfiguration.newEntityId();

        boolean active = !cmd.warrantyExpirationDate().isBefore(today);
        String reminderId = syncReminder(
                null, "Warranty expiring: " + productName,
                "Warranty expires on " + cmd.warrantyExpirationDate(),
                ReminderSourceType.CUSTOM, null,
                computeReminderInstant(cmd.warrantyExpirationDate(), zone, 14), zone.getId(), active);

        AdminWarranty warranty = new AdminWarranty(
                id, productName, brand, model, serial, cmd.purchaseDate(), priceMinor, currency,
                cmd.warrantyStartDate(), cmd.warrantyExpirationDate(),
                AdminWarranty.computeDurationDays(cmd.warrantyStartDate(), cmd.warrantyExpirationDate()),
                PersonalAdminModels.deriveExpiryStatus(cmd.warrantyExpirationDate(), today, false),
                ChronoUnit.DAYS.between(today, cmd.warrantyExpirationDate()),
                seller, attachmentId, receiptRef, notes, reminderId, null, now, now);
        repository.insertWarranty(warranty);
        publishWarrantySearchUpsert(warranty);
        log.info("Created admin warranty (id={})", id);
        return repository.findWarrantyById(id, today).orElseThrow();
    }

    @Transactional(readOnly = true)
    public Pagination.PageResponse<AdminWarranty> listWarranties(
            String status, String query, Pagination.PageRequest pageRequest) {
        LocalDate today = clock.instant().atZone(resolveZone(null)).toLocalDate();
        return repository.listWarranties(status, query, today, pageRequest);
    }

    @Transactional(readOnly = true)
    public AdminWarranty getWarranty(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        LocalDate today = clock.instant().atZone(resolveZone(null)).toLocalDate();
        return repository.findWarrantyById(id, today)
                .orElseThrow(() -> new ResourceNotFoundException("Warranty", id));
    }

    @Transactional
    public AdminWarranty updateWarranty(String id, UpdateWarrantyCommand cmd) {
        AdminWarranty cur = getWarranty(id);
        ZoneId zone = resolveZone(null);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();

        String productName = cmd.productName() != null ? PersonalAdminModels.requireNonBlank(cmd.productName(), "productName", 200) : cur.productName();
        String brand = cmd.brand() != null ? PersonalAdminModels.sanitizeOptional(cmd.brand(), 120) : cur.brand();
        String model = cmd.model() != null ? PersonalAdminModels.sanitizeOptional(cmd.model(), 120) : cur.model();
        String serial = cmd.serialNumber() != null ? PersonalAdminModels.sanitizeOptional(cmd.serialNumber(), 120) : cur.serialNumber();
        LocalDate purchaseDate = cmd.purchaseDate() != null ? cmd.purchaseDate() : cur.purchaseDate();
        Long priceMinor = cmd.purchasePriceProvided()
                ? (cmd.purchasePriceMinor() != null ? PersonalAdminModels.validateNonNegativeAmount(cmd.purchasePriceMinor(), "purchasePriceMinor") : null)
                : cur.purchasePriceMinor();
        String currency = cmd.currency() != null
                ? CurrencyRules.validateRequiredCurrency(cmd.currency(), resolveDefaultCurrency())
                : (priceMinor != null && cur.currency() == null ? resolveDefaultCurrency() : cur.currency());
        LocalDate start = cmd.warrantyStartDate() != null ? cmd.warrantyStartDate() : cur.warrantyStartDate();
        LocalDate exp = cmd.warrantyExpirationDate() != null ? cmd.warrantyExpirationDate() : cur.warrantyExpirationDate();
        PersonalAdminModels.validateDateOrder(start, exp, "warrantyStartDate", "warrantyExpirationDate");
        String seller = cmd.seller() != null ? PersonalAdminModels.sanitizeOptional(cmd.seller(), 160) : cur.seller();
        String attachmentId = cmd.attachmentIdProvided() ? validateAttachmentId(cmd.attachmentId()) : cur.attachmentId();
        String receiptRef = cmd.receiptReference() != null ? PersonalAdminModels.sanitizeOptional(cmd.receiptReference(), 255) : cur.receiptReference();
        String notes = cmd.notes() != null ? PersonalAdminModels.sanitizeOptional(cmd.notes(), 2000) : cur.notes();

        boolean active = !exp.isBefore(today);
        String reminderId = syncReminder(
                cur.linkedReminderId(), "Warranty expiring: " + productName,
                "Warranty expires on " + exp,
                ReminderSourceType.CUSTOM, null,
                computeReminderInstant(exp, zone, 14), zone.getId(), active);

        Instant now = clock.instant();
        AdminWarranty updated = new AdminWarranty(
                cur.id(), productName, brand, model, serial, purchaseDate, priceMinor, currency,
                start, exp, AdminWarranty.computeDurationDays(start, exp),
                PersonalAdminModels.deriveExpiryStatus(exp, today, false),
                ChronoUnit.DAYS.between(today, exp),
                seller, attachmentId, receiptRef, notes, reminderId, cur.archivedAt(), cur.createdAt(), now);
        repository.updateWarranty(updated);
        publishWarrantySearchUpsert(updated);
        log.info("Updated admin warranty (id={})", id);
        return repository.findWarrantyById(id, today).orElseThrow();
    }

    @Transactional
    public void deleteWarranty(String id) {
        AdminWarranty cur = getWarranty(id);
        Instant now = clock.instant();
        cancelReminderQuietly(cur.linkedReminderId());
        repository.updateWarranty(new AdminWarranty(
                cur.id(), cur.productName(), cur.brand(), cur.model(), cur.serialNumber(),
                cur.purchaseDate(), cur.purchasePriceMinor(), cur.currency(),
                cur.warrantyStartDate(), cur.warrantyExpirationDate(), cur.warrantyDurationDays(),
                cur.effectiveStatus(), cur.daysUntilExpiration(), cur.seller(),
                cur.attachmentId(), cur.receiptReference(), cur.notes(), cur.linkedReminderId(),
                now, cur.createdAt(), now));
        log.info("Archived admin warranty (id={})", id);
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexRemoveEvent("WARRANTY", id));
    }

    // ==================== EXPIRING DOCUMENTS ====================

    @Transactional
    public AdminExpiringDocument createExpiringDocument(CreateExpiringDocumentCommand cmd) {
        String name = PersonalAdminModels.requireNonBlank(cmd.documentName(), "documentName", 200);
        DocumentCategory category = DocumentCategory.parse(cmd.documentCategory());
        String authority = PersonalAdminModels.sanitizeOptional(cmd.issuingAuthority(), 160);
        String docNumber = PersonalAdminModels.sanitizeOptional(cmd.documentNumber(), 80);
        if (cmd.expirationDate() == null) {
            throw new DomainValidationException("Missing expiration date", "Field 'expirationDate' is required.");
        }
        if (cmd.issueDate() != null) {
            PersonalAdminModels.validateDateOrder(cmd.issueDate(), cmd.expirationDate(), "issueDate", "expirationDate");
        }
        String attachmentId = validateAttachmentId(cmd.attachmentId());
        String docRef = PersonalAdminModels.sanitizeOptional(cmd.documentReference(), 255);
        String notes = PersonalAdminModels.sanitizeOptional(cmd.notes(), 2000);

        ZoneId zone = resolveZone(null);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();
        Instant now = clock.instant();
        String id = TimeAndIdConfiguration.newEntityId();

        // Never place documentNumber in reminder text or logs
        boolean active = !cmd.expirationDate().isBefore(today);
        String reminderId = syncReminder(
                null, "Document renewal: " + name,
                "Expires on " + cmd.expirationDate(),
                ReminderSourceType.CUSTOM, null,
                computeReminderInstant(cmd.expirationDate(), zone, 30), zone.getId(), active);

        AdminExpiringDocument doc = new AdminExpiringDocument(
                id, name, category, authority, docNumber,
                PersonalAdminModels.maskSensitiveIdentifier(docNumber),
                cmd.issueDate(), cmd.expirationDate(),
                PersonalAdminModels.deriveExpiryStatus(cmd.expirationDate(), today, false),
                ChronoUnit.DAYS.between(today, cmd.expirationDate()),
                attachmentId, docRef, notes, reminderId, null, now, now);
        repository.insertExpiringDocument(doc);
        publishExpiringDocumentSearchUpsert(doc);
        log.info("Created admin expiring document (id={}, category={})", id, category);
        return repository.findExpiringDocumentById(id, today).orElseThrow();
    }

    @Transactional(readOnly = true)
    public Pagination.PageResponse<AdminExpiringDocument> listExpiringDocuments(
            String category, String status, String query, Pagination.PageRequest pageRequest) {
        LocalDate today = clock.instant().atZone(resolveZone(null)).toLocalDate();
        return repository.listExpiringDocuments(category, status, query, today, pageRequest);
    }

    @Transactional(readOnly = true)
    public AdminExpiringDocument getExpiringDocument(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        LocalDate today = clock.instant().atZone(resolveZone(null)).toLocalDate();
        return repository.findExpiringDocumentById(id, today)
                .orElseThrow(() -> new ResourceNotFoundException("ExpiringDocument", id));
    }

    @Transactional
    public AdminExpiringDocument updateExpiringDocument(String id, UpdateExpiringDocumentCommand cmd) {
        AdminExpiringDocument cur = getExpiringDocument(id);
        ZoneId zone = resolveZone(null);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();

        String name = cmd.documentName() != null ? PersonalAdminModels.requireNonBlank(cmd.documentName(), "documentName", 200) : cur.documentName();
        DocumentCategory category = cmd.documentCategory() != null ? DocumentCategory.parse(cmd.documentCategory()) : cur.documentCategory();
        String authority = cmd.issuingAuthority() != null ? PersonalAdminModels.sanitizeOptional(cmd.issuingAuthority(), 160) : cur.issuingAuthority();
        String docNumber = cmd.documentNumber() != null ? PersonalAdminModels.sanitizeOptional(cmd.documentNumber(), 80) : cur.documentNumber();
        LocalDate issueDate = cmd.issueDateProvided() ? cmd.issueDate() : cur.issueDate();
        LocalDate expDate = cmd.expirationDate() != null ? cmd.expirationDate() : cur.expirationDate();
        if (issueDate != null) {
            PersonalAdminModels.validateDateOrder(issueDate, expDate, "issueDate", "expirationDate");
        }
        String attachmentId = cmd.attachmentIdProvided() ? validateAttachmentId(cmd.attachmentId()) : cur.attachmentId();
        String docRef = cmd.documentReference() != null ? PersonalAdminModels.sanitizeOptional(cmd.documentReference(), 255) : cur.documentReference();
        String notes = cmd.notes() != null ? PersonalAdminModels.sanitizeOptional(cmd.notes(), 2000) : cur.notes();

        boolean active = !expDate.isBefore(today);
        String reminderId = syncReminder(
                cur.linkedReminderId(), "Document renewal: " + name,
                "Expires on " + expDate,
                ReminderSourceType.CUSTOM, null,
                computeReminderInstant(expDate, zone, 30), zone.getId(), active);

        Instant now = clock.instant();
        AdminExpiringDocument updated = new AdminExpiringDocument(
                cur.id(), name, category, authority, docNumber,
                PersonalAdminModels.maskSensitiveIdentifier(docNumber),
                issueDate, expDate,
                PersonalAdminModels.deriveExpiryStatus(expDate, today, false),
                ChronoUnit.DAYS.between(today, expDate),
                attachmentId, docRef, notes, reminderId, cur.archivedAt(), cur.createdAt(), now);
        repository.updateExpiringDocument(updated);
        publishExpiringDocumentSearchUpsert(updated);
        log.info("Updated admin expiring document (id={}, category={})", id, category);
        return repository.findExpiringDocumentById(id, today).orElseThrow();
    }

    @Transactional
    public void deleteExpiringDocument(String id) {
        AdminExpiringDocument cur = getExpiringDocument(id);
        Instant now = clock.instant();
        cancelReminderQuietly(cur.linkedReminderId());
        repository.updateExpiringDocument(new AdminExpiringDocument(
                cur.id(), cur.documentName(), cur.documentCategory(), cur.issuingAuthority(),
                cur.documentNumber(), cur.maskedDocumentNumber(), cur.issueDate(), cur.expirationDate(),
                cur.effectiveStatus(), cur.daysUntilExpiration(), cur.attachmentId(),
                cur.documentReference(), cur.notes(), cur.linkedReminderId(), now, cur.createdAt(), now));
        log.info("Archived admin expiring document (id={})", id);
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexRemoveEvent("EXPIRING_DOCUMENT", id));
    }

    private void publishBillSearchUpsert(AdminBill b) {
        // Never index paymentMethod or referenceId
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexUpsertEvent(
                "BILL", b.id(), b.title(), (b.provider() + " " + b.category()).trim(),
                b.category() + " " + b.billingFrequency().name(),
                b.category(), b.effectiveStatus().name(), b.dueDate().toString(),
                b.archivedAt() != null, "personal-admin"));
    }

    private void publishSubscriptionSearchUpsert(AdminSubscription s) {
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexUpsertEvent(
                "SUBSCRIPTION", s.id(), s.name(), (s.provider() + " " + s.category()).trim(),
                s.category() + " " + s.billingFrequency().name(),
                s.category(), s.status().name(),
                s.nextRenewalDate() != null ? s.nextRenewalDate().toString() : null,
                s.archivedAt() != null, "personal-admin"));
    }

    private void publishInsuranceSearchUpsert(AdminInsurancePolicy p) {
        // Never index policyNumber
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexUpsertEvent(
                "INSURANCE", p.id(), p.policyName(), (p.provider() + " " + p.coverageType().name()).trim(),
                p.coverageType().name(), p.coverageType().name(), p.effectiveStatus().name(),
                p.expirationDate().toString(), p.archivedAt() != null, "personal-admin"));
    }

    private void publishWarrantySearchUpsert(AdminWarranty w) {
        // Never index serialNumber
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexUpsertEvent(
                "WARRANTY", w.id(), w.productName(), (w.brand() + " " + w.model()).trim(),
                w.brand(), "Warranty", w.effectiveStatus().name(),
                w.warrantyExpirationDate().toString(), w.archivedAt() != null, "personal-admin"));
    }

    private void publishExpiringDocumentSearchUpsert(AdminExpiringDocument d) {
        // Never index documentNumber
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexUpsertEvent(
                "EXPIRING_DOCUMENT", d.id(), d.documentName(),
                (d.documentCategory().name() + " " + d.issuingAuthority()).trim(),
                d.documentCategory().name(), d.documentCategory().name(), d.effectiveStatus().name(),
                d.expirationDate().toString(), d.archivedAt() != null, "personal-admin"));
    }

    // ==================== CROSS-MODULE SYNC & HELPERS ====================

    /**
     * Groups active subscriptions strictly by ISO 4217 currency code.
     * Never combines different currencies or invents exchange rates.
     */
    public static List<CurrencyCostSummary> computeCurrencySummaries(List<AdminSubscription> activeSubs) {
        Map<String, long[]> totalsByCurrency = new TreeMap<>();
        for (AdminSubscription s : activeSubs) {
            if (s.status() != SubscriptionStatus.ACTIVE) continue;
            long[] acc = totalsByCurrency.computeIfAbsent(s.currency(), k -> new long[3]);
            acc[0] += 1;
            acc[1] += s.monthlyEquivalentMinor();
            acc[2] += s.annualEquivalentMinor();
        }
        List<CurrencyCostSummary> list = new ArrayList<>(totalsByCurrency.size());
        for (var entry : totalsByCurrency.entrySet()) {
            list.add(new CurrencyCostSummary(
                    entry.getKey(),
                    CurrencyRules.minorUnitDigits(entry.getKey()),
                    entry.getValue()[0],
                    entry.getValue()[1],
                    entry.getValue()[2]));
        }
        return list;
    }

    private String syncCommitment(
            String existingId,
            String title,
            String description,
            CommitmentType type,
            BigDecimal amount,
            String currency,
            Instant dueAt,
            CommitmentStatus targetStatus) {
        if (existingId != null && !existingId.isBlank()) {
            try {
                commitmentService.update(existingId, new CommitmentService.UpdateCommitmentCommand(
                        title, description, type, targetStatus, "MEDIUM",
                        true, amount, currency,
                        true, dueAt, false, null, false, null, false, null, null));
                return existingId;
            } catch (ResourceNotFoundException ignored) {
                // Linked commitment was removed manually; recreate only if active.
            }
        }
        if (targetStatus != CommitmentStatus.UPCOMING) {
            return existingId;
        }
        return commitmentService.create(new CommitmentService.CreateCommitmentCommand(
                title, description, type, "MEDIUM", amount, currency,
                dueAt, null, null, null, null, "", false, null)).id();
    }

    private String syncReminder(
            String existingReminderId,
            String title,
            String message,
            ReminderSourceType sourceType,
            String sourceEntityId,
            Instant scheduledAt,
            String timezone,
            boolean shouldBeActive) {
        ApplicationSettings.NotificationSettings prefs = settingsService.getAllSettings().notifications();
        if (!shouldBeActive || !prefs.enabled() || scheduledAt == null) {
            cancelReminderQuietly(existingReminderId);
            return existingReminderId;
        }
        if (existingReminderId != null && !existingReminderId.isBlank()) {
            try {
                Reminder cur = reminderService.getById(existingReminderId);
                if (!cur.status().isTerminal()) {
                    reminderService.update(existingReminderId, new ReminderService.UpdateReminderCommand(
                            title, message, scheduledAt, timezone,
                            ScheduleKind.FIXED_INSTANT, DeliveryChannel.BOTH, null, null, false));
                    return existingReminderId;
                }
            } catch (ResourceNotFoundException | DomainConflictException ignored) {
                // Recreate below if terminal or missing
            }
        }
        try {
            return reminderService.create(new ReminderService.CreateReminderCommand(
                    title, message, sourceType, sourceEntityId,
                    scheduledAt, timezone, ScheduleKind.FIXED_INSTANT, DeliveryChannel.BOTH, null, 1)).id();
        } catch (DomainConflictException duplicate) {
            // Idempotent: identical active reminder already exists for this source and time
            return existingReminderId;
        }
    }

    private void cancelReminderQuietly(String reminderId) {
        if (reminderId == null || reminderId.isBlank()) return;
        try {
            reminderService.cancel(reminderId);
        } catch (ResourceNotFoundException | DomainConflictException ignored) {
            // Already gone or terminal
        }
    }

    private void cancelCommitmentQuietly(String commitmentId) {
        if (commitmentId == null || commitmentId.isBlank()) return;
        try {
            commitmentService.update(commitmentId, new CommitmentService.UpdateCommitmentCommand(
                    null, null, null, CommitmentStatus.CANCELLED, null,
                    false, null, null, false, null, false, null, false, null, false, null, null));
        } catch (ResourceNotFoundException ignored) {
            // Already gone
        }
    }

    private Instant computeReminderInstant(LocalDate targetDate, ZoneId zone, int leadDays) {
        if (targetDate == null) return null;
        Instant now = clock.instant();
        LocalDate reminderDay = targetDate.minusDays(leadDays);
        Instant candidate = reminderDay.atTime(LocalTime.of(9, 0)).atZone(zone).toInstant();
        if (candidate.isBefore(now)) {
            Instant targetMorning = targetDate.atTime(LocalTime.of(9, 0)).atZone(zone).toInstant();
            if (targetMorning.isAfter(now)) {
                return targetMorning;
            }
            return now.plusSeconds(300);
        }
        return candidate;
    }

    private static Instant dateToMorningInstant(LocalDate date, ZoneId zone) {
        return date == null ? null : date.atTime(LocalTime.of(9, 0)).atZone(zone).toInstant();
    }

    private String validateAttachmentId(String attachmentId) {
        if (attachmentId == null || attachmentId.isBlank()) {
            return null;
        }
        String trimmed = attachmentId.trim();
        TimeAndIdConfiguration.requireValidId(trimmed, "attachmentId");
        if (!repository.attachmentExists(trimmed)) {
            throw new DomainValidationException(
                    "Invalid attachment reference",
                    "Attachment '" + trimmed + "' was not found in local storage.");
        }
        return trimmed;
    }

    private static String validatePaymentMethodText(String raw) {
        String normalized = PersonalAdminModels.sanitizeOptional(raw, 100);
        if (!normalized.isEmpty() && POSSIBLE_CARD_NUMBER.matcher(normalized).find()) {
            throw new DomainValidationException(
                    "Sensitive payment secret not allowed",
                    "Do not store card numbers, CVVs, or banking secrets in DayFlow Zero. Use a descriptive label such as 'Auto-debit' or 'UPI'.");
        }
        return normalized;
    }

    private ZoneId resolveZone(String requestedTimezone) {
        String candidate = requestedTimezone;
        if (candidate == null || candidate.isBlank()) {
            try {
                candidate = settingsService.getAllSettings().regional().timezone();
            } catch (Exception ignored) {
                candidate = "UTC";
            }
        }
        try {
            return ZoneId.of(candidate.trim());
        } catch (Exception e) {
            throw new DomainValidationException(
                    "Invalid timezone",
                    "Timezone '" + candidate + "' is not a valid IANA timezone identifier.");
        }
    }

    private String resolveDefaultCurrency() {
        try {
            var regional = settingsService.getAllSettings().regional();
            return CurrencyRules.inferDefaultCurrency(regional.timezone(), regional.language());
        } catch (Exception ignored) {
            return "USD";
        }
    }
}
