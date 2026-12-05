package com.dayflow.zero.personaladmin.api;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.personaladmin.application.PersonalAdminService;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.BillingFrequency;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.FinancialObligation;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.FinancialOverview;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.ObligationCategory;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.ObligationDetails;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.ObligationStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.PaymentRecord;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.RecordPaymentResult;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.Subscription;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionCategory;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionSummary;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/personal-admin")
public class PersonalAdminController {

    private final PersonalAdminService service;

    public PersonalAdminController(PersonalAdminService service) {
        this.service = service;
    }

    /* Overview */
    @GetMapping("/overview")
    public FinancialOverview getOverview() {
        return service.getFinancialOverview();
    }

    @GetMapping("/subscriptions/summary")
    public SubscriptionSummary getSubscriptionSummary() {
        return service.getSubscriptionSummary();
    }

    /* Obligations */
    @PostMapping("/obligations")
    public ResponseEntity<FinancialObligation> createObligation(@RequestBody ObligationPayload req) {
        if (req == null) throw new DomainValidationException("Empty request", "Obligation payload is required.");
        FinancialObligation created = service.createObligation(new PersonalAdminService.CreateObligationCommand(
                req.name(),
                ObligationCategory.parse(req.category()),
                req.description(),
                req.amount(),
                Boolean.TRUE.equals(req.variableAmount()),
                req.currency(),
                parseDate(req.dueDate(), "dueDate", true),
                BillingFrequency.parse(req.billingFrequency()),
                req.paymentMethod(),
                req.provider(),
                req.notes(),
                parseDate(req.startDate(), "startDate", false),
                parseDate(req.endDate(), "endDate", false),
                req.reminderDaysBefore(),
                req.remindIfOverdue() == null || req.remindIfOverdue()
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/obligations")
    public List<FinancialObligation> listObligations(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String currency,
            @RequestParam(defaultValue = "false") boolean includeArchived,
            @RequestParam(defaultValue = "200") int limit) {
        ObligationCategory cat = category != null && !category.isBlank() ? ObligationCategory.parse(category) : null;
        ObligationStatus st = status != null && !status.isBlank() ? ObligationStatus.parse(status) : null;
        return service.listObligations(cat, st, currency, includeArchived, limit);
    }

    @GetMapping("/obligations/upcoming")
    public List<FinancialObligation> listUpcomingObligations(@RequestParam(defaultValue = "30") int days) {
        return service.listUpcomingObligations(days);
    }

    @GetMapping("/obligations/overdue")
    public List<FinancialObligation> listOverdueObligations() {
        return service.listOverdueObligations();
    }

    @GetMapping("/obligations/{id}")
    public ObligationDetails getObligation(@PathVariable String id) {
        return service.getObligationDetails(id);
    }

    @PatchMapping("/obligations/{id}")
    public FinancialObligation updateObligation(@PathVariable String id, @RequestBody ObligationPayload req) {
        if (req == null) throw new DomainValidationException("Empty request", "Update payload is required.");
        return service.updateObligation(id, new PersonalAdminService.UpdateObligationCommand(
                req.name(),
                req.category() != null ? ObligationCategory.parse(req.category()) : null,
                req.description(),
                req.amount(),
                req.variableAmount(),
                req.currency(),
                parseDate(req.dueDate(), "dueDate", false),
                req.billingFrequency() != null ? BillingFrequency.parse(req.billingFrequency()) : null,
                req.paymentMethod(),
                req.provider(),
                req.notes(),
                parseDate(req.endDate(), "endDate", false),
                req.reminderDaysBefore(),
                req.remindIfOverdue()
        ));
    }

    @PostMapping("/obligations/{id}/archive")
    public FinancialObligation archiveObligation(@PathVariable String id) {
        return service.archiveObligation(id);
    }

    /* Payments */
    @PostMapping("/obligations/{id}/payments")
    public ResponseEntity<RecordPaymentResult> recordPayment(
            @PathVariable String id,
            @RequestBody PaymentPayload req) {
        if (req == null) throw new DomainValidationException("Empty request", "Payment payload is required.");
        RecordPaymentResult result = service.recordPayment(id, new PersonalAdminService.RecordPaymentCommand(
                req.amountPaid(),
                parseDate(req.paymentDate(), "paymentDate", false),
                req.paymentMethod(),
                req.transactionReference(),
                req.notes(),
                req.idempotencyKey()
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @GetMapping("/payments")
    public List<PaymentRecord> listPayments(
            @RequestParam(required = false) String obligationId,
            @RequestParam(defaultValue = "100") int limit) {
        return service.listPaymentHistory(obligationId, limit);
    }

    @GetMapping("/payments/{id}")
    public PaymentRecord getPayment(@PathVariable String id) {
        return service.getPaymentById(id);
    }

    @PostMapping("/payments/{id}/correct")
    public ObligationDetails correctPayment(@PathVariable String id, @RequestBody CorrectionPayload req) {
        if (req == null) throw new DomainValidationException("Empty request", "Correction payload is required.");
        return service.correctPayment(id, new PersonalAdminService.CorrectPaymentCommand(
                req.correctedAmount(),
                parseDate(req.paymentDate(), "paymentDate", false),
                req.paymentMethod(),
                req.transactionReference(),
                req.notes()
        ));
    }

    /* Subscriptions */
    @PostMapping("/subscriptions")
    public ResponseEntity<Subscription> createSubscription(@RequestBody SubscriptionPayload req) {
        if (req == null) throw new DomainValidationException("Empty request", "Subscription payload is required.");
        Subscription created = service.createSubscription(new PersonalAdminService.CreateSubscriptionCommand(
                req.name(),
                req.provider(),
                SubscriptionCategory.parse(req.category()),
                req.amount(),
                req.currency(),
                BillingFrequency.parse(req.billingCycle()),
                parseDate(req.startDate(), "startDate", false),
                parseDate(req.nextBillingDate(), "nextBillingDate", false),
                parseDate(req.renewalDate(), "renewalDate", false),
                req.autoRenewal() == null || req.autoRenewal(),
                req.paymentMethod(),
                req.notes()
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/subscriptions")
    public List<Subscription> listSubscriptions(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "false") boolean includeArchived,
            @RequestParam(defaultValue = "100") int limit) {
        SubscriptionStatus st = null;
        if (status != null && !status.isBlank()) {
            try {
                st = SubscriptionStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException("Invalid subscription status", "Status '" + status + "' is not supported.");
            }
        }
        return service.listSubscriptions(st, includeArchived, limit);
    }

    @GetMapping("/subscriptions/upcoming-renewals")
    public List<Subscription> listUpcomingRenewals(@RequestParam(defaultValue = "30") int days) {
        return service.listUpcomingRenewals(days);
    }

    @PatchMapping("/subscriptions/{id}")
    public Subscription updateSubscription(@PathVariable String id, @RequestBody SubscriptionPayload req) {
        if (req == null) throw new DomainValidationException("Empty request", "Update payload is required.");
        return service.updateSubscription(id, new PersonalAdminService.UpdateSubscriptionCommand(
                req.name(),
                req.provider(),
                req.category() != null ? SubscriptionCategory.parse(req.category()) : null,
                req.amount(),
                req.currency(),
                req.billingCycle() != null ? BillingFrequency.parse(req.billingCycle()) : null,
                parseDate(req.nextBillingDate(), "nextBillingDate", false),
                parseDate(req.renewalDate(), "renewalDate", false),
                req.autoRenewal(),
                req.paymentMethod(),
                req.notes()
        ));
    }

    @PostMapping("/subscriptions/{id}/cancel")
    public Subscription cancelSubscription(@PathVariable String id) {
        return service.cancelSubscription(id);
    }

    @PostMapping("/subscriptions/{id}/archive")
    public Subscription archiveSubscription(@PathVariable String id) {
        return service.archiveSubscription(id);
    }

    public record ObligationPayload(
            String name,
            String category,
            String description,
            BigDecimal amount,
            Boolean variableAmount,
            String currency,
            String dueDate,
            String billingFrequency,
            String paymentMethod,
            String provider,
            String notes,
            String startDate,
            String endDate,
            List<Integer> reminderDaysBefore,
            Boolean remindIfOverdue
    ) {}

    public record PaymentPayload(
            BigDecimal amountPaid,
            String paymentDate,
            String paymentMethod,
            String transactionReference,
            String notes,
            String idempotencyKey
    ) {}

    public record CorrectionPayload(
            BigDecimal correctedAmount,
            String paymentDate,
            String paymentMethod,
            String transactionReference,
            String notes
    ) {}

    public record SubscriptionPayload(
            String name,
            String provider,
            String category,
            BigDecimal amount,
            String currency,
            String billingCycle,
            String startDate,
            String nextBillingDate,
            String renewalDate,
            Boolean autoRenewal,
            String paymentMethod,
            String notes
    ) {}

    private static LocalDate parseDate(String raw, String field, boolean required) {
        if (raw == null || raw.isBlank()) {
            if (required) {
                throw new DomainValidationException("Missing date", "Field '" + field + "' is required (YYYY-MM-DD).");
            }
            return null;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new DomainValidationException("Invalid date", "Field '" + field + "' must be YYYY-MM-DD.");
        }
    }
}
