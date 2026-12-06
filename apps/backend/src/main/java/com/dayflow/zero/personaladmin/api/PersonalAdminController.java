package com.dayflow.zero.personaladmin.api;

import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.personaladmin.application.PersonalAdminService;
import com.dayflow.zero.personaladmin.application.PersonalAdminService.CreateBillCommand;
import com.dayflow.zero.personaladmin.application.PersonalAdminService.CreateExpiringDocumentCommand;
import com.dayflow.zero.personaladmin.application.PersonalAdminService.CreateInsuranceCommand;
import com.dayflow.zero.personaladmin.application.PersonalAdminService.CreateSubscriptionCommand;
import com.dayflow.zero.personaladmin.application.PersonalAdminService.CreateWarrantyCommand;
import com.dayflow.zero.personaladmin.application.PersonalAdminService.RecordPaymentCommand;
import com.dayflow.zero.personaladmin.application.PersonalAdminService.UpdateBillCommand;
import com.dayflow.zero.personaladmin.application.PersonalAdminService.UpdateExpiringDocumentCommand;
import com.dayflow.zero.personaladmin.application.PersonalAdminService.UpdateInsuranceCommand;
import com.dayflow.zero.personaladmin.application.PersonalAdminService.UpdateSubscriptionCommand;
import com.dayflow.zero.personaladmin.application.PersonalAdminService.UpdateWarrantyCommand;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminBill;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminExpiringDocument;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminInsurancePolicy;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminSubscription;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminWarranty;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.BillPaymentRecord;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.PersonalAdminOverview;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.RecordPaymentResult;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionListResponse;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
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

    // ==================== OVERVIEW ====================

    @GetMapping("/overview")
    public PersonalAdminOverview getOverview(@RequestParam(required = false) String timezone) {
        return service.getOverview(timezone);
    }

    // ==================== BILLS ====================

    public record BillCreateRequest(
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

    public record BillUpdateRequest(
            String title,
            String provider,
            String category,
            Long amountMinor,
            String currency,
            String billingFrequency,
            Integer customIntervalDays,
            LocalDate billingDate,
            Boolean clearBillingDate,
            LocalDate dueDate,
            String status,
            String paymentMethod,
            String notes,
            String attachmentId,
            Boolean clearAttachmentId,
            String documentReference
    ) {}

    public record BillPaymentRequest(
            LocalDate paymentDate,
            Long amountPaidMinor,
            String currency,
            String referenceId,
            String paymentMethod,
            String notes,
            Boolean advanceToNextCycle
    ) {}

    @GetMapping("/bills")
    public Pagination.PageResponse<AdminBill> listBills(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "asc") String dir) {
        return service.listBills(status, category, query, Pagination.PageRequest.of(page, size, sort, dir));
    }

    @PostMapping("/bills")
    public ResponseEntity<AdminBill> createBill(@RequestBody BillCreateRequest req) {
        AdminBill created = service.createBill(new CreateBillCommand(
                req.title(), req.provider(), req.category(), req.amountMinor(), req.currency(),
                req.billingFrequency(), req.customIntervalDays(), req.billingDate(), req.dueDate(),
                req.paymentMethod(), req.notes(), req.attachmentId(), req.documentReference()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/bills/{id}")
    public AdminBill getBill(@PathVariable String id) {
        return service.getBill(id);
    }

    @PatchMapping("/bills/{id}")
    public AdminBill updateBill(@PathVariable String id, @RequestBody BillUpdateRequest req) {
        return service.updateBill(id, new UpdateBillCommand(
                req.title(), req.provider(), req.category(), req.amountMinor(), req.currency(),
                req.billingFrequency(), req.customIntervalDays(),
                req.billingDate() != null || Boolean.TRUE.equals(req.clearBillingDate()),
                Boolean.TRUE.equals(req.clearBillingDate()) ? null : req.billingDate(),
                req.dueDate(), req.status(), req.paymentMethod(), req.notes(),
                req.attachmentId() != null || Boolean.TRUE.equals(req.clearAttachmentId()),
                Boolean.TRUE.equals(req.clearAttachmentId()) ? null : req.attachmentId(),
                req.documentReference()));
    }

    @DeleteMapping("/bills/{id}")
    public ResponseEntity<Void> deleteBill(@PathVariable String id) {
        service.deleteBill(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/bills/{id}/payments")
    public ResponseEntity<RecordPaymentResult> recordBillPayment(
            @PathVariable String id,
            @RequestBody BillPaymentRequest req) {
        RecordPaymentResult res = service.recordBillPayment(id, new RecordPaymentCommand(
                req.paymentDate(), req.amountPaidMinor(), req.currency(),
                req.referenceId(), req.paymentMethod(), req.notes(), req.advanceToNextCycle()));
        return ResponseEntity.status(HttpStatus.CREATED).body(res);
    }

    @GetMapping("/bills/{id}/payments")
    public List<BillPaymentRecord> listBillPayments(@PathVariable String id) {
        return service.listBillPayments(id);
    }

    // ==================== SUBSCRIPTIONS ====================

    public record SubscriptionCreateRequest(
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

    public record SubscriptionUpdateRequest(
            String name,
            String provider,
            String category,
            Long costMinor,
            String currency,
            String billingFrequency,
            Integer customIntervalDays,
            LocalDate startDate,
            LocalDate nextRenewalDate,
            Boolean clearNextRenewalDate,
            LocalDate cancellationDate,
            Boolean clearCancellationDate,
            Boolean autoRenew,
            String status,
            String websiteUrl,
            String notes
    ) {}

    @GetMapping("/subscriptions")
    public SubscriptionListResponse listSubscriptions(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "asc") String dir) {
        return service.listSubscriptions(status, category, query, Pagination.PageRequest.of(page, size, sort, dir));
    }

    @PostMapping("/subscriptions")
    public ResponseEntity<AdminSubscription> createSubscription(@RequestBody SubscriptionCreateRequest req) {
        AdminSubscription created = service.createSubscription(new CreateSubscriptionCommand(
                req.name(), req.provider(), req.category(), req.costMinor(), req.currency(),
                req.billingFrequency(), req.customIntervalDays(), req.startDate(), req.nextRenewalDate(),
                req.autoRenew(), req.websiteUrl(), req.notes()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/subscriptions/{id}")
    public AdminSubscription getSubscription(@PathVariable String id) {
        return service.getSubscription(id);
    }

    @PatchMapping("/subscriptions/{id}")
    public AdminSubscription updateSubscription(
            @PathVariable String id,
            @RequestBody SubscriptionUpdateRequest req) {
        return service.updateSubscription(id, new UpdateSubscriptionCommand(
                req.name(), req.provider(), req.category(), req.costMinor(), req.currency(),
                req.billingFrequency(), req.customIntervalDays(), req.startDate(),
                req.nextRenewalDate() != null || Boolean.TRUE.equals(req.clearNextRenewalDate()),
                Boolean.TRUE.equals(req.clearNextRenewalDate()) ? null : req.nextRenewalDate(),
                req.cancellationDate() != null || Boolean.TRUE.equals(req.clearCancellationDate()),
                Boolean.TRUE.equals(req.clearCancellationDate()) ? null : req.cancellationDate(),
                req.autoRenew(), req.status(), req.websiteUrl(), req.notes()));
    }

    @DeleteMapping("/subscriptions/{id}")
    public ResponseEntity<Void> deleteSubscription(@PathVariable String id) {
        service.deleteSubscription(id);
        return ResponseEntity.noContent().build();
    }

    // ==================== INSURANCE ====================

    public record InsuranceCreateRequest(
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

    public record InsuranceUpdateRequest(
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
            String attachmentId,
            Boolean clearAttachmentId,
            String documentReference
    ) {}

    @GetMapping("/insurance")
    public Pagination.PageResponse<AdminInsurancePolicy> listInsurance(
            @RequestParam(required = false) String coverageType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "asc") String dir) {
        return service.listInsurance(coverageType, status, query, Pagination.PageRequest.of(page, size, sort, dir));
    }

    @PostMapping("/insurance")
    public ResponseEntity<AdminInsurancePolicy> createInsurance(@RequestBody InsuranceCreateRequest req) {
        AdminInsurancePolicy created = service.createInsurance(new CreateInsuranceCommand(
                req.policyName(), req.provider(), req.policyNumber(), req.coverageType(),
                req.premiumMinor(), req.currency(), req.startDate(), req.expirationDate(),
                req.renewalFrequency(), req.customIntervalDays(), req.notes(),
                req.attachmentId(), req.documentReference()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/insurance/{id}")
    public AdminInsurancePolicy getInsurance(@PathVariable String id) {
        return service.getInsurance(id);
    }

    @PatchMapping("/insurance/{id}")
    public AdminInsurancePolicy updateInsurance(
            @PathVariable String id,
            @RequestBody InsuranceUpdateRequest req) {
        return service.updateInsurance(id, new UpdateInsuranceCommand(
                req.policyName(), req.provider(), req.policyNumber(), req.coverageType(),
                req.premiumMinor(), req.currency(), req.startDate(), req.expirationDate(),
                req.renewalFrequency(), req.customIntervalDays(), req.status(), req.notes(),
                req.attachmentId() != null || Boolean.TRUE.equals(req.clearAttachmentId()),
                Boolean.TRUE.equals(req.clearAttachmentId()) ? null : req.attachmentId(),
                req.documentReference()));
    }

    @DeleteMapping("/insurance/{id}")
    public ResponseEntity<Void> deleteInsurance(@PathVariable String id) {
        service.deleteInsurance(id);
        return ResponseEntity.noContent().build();
    }

    // ==================== WARRANTIES ====================

    public record WarrantyCreateRequest(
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

    public record WarrantyUpdateRequest(
            String productName,
            String brand,
            String model,
            String serialNumber,
            LocalDate purchaseDate,
            Long purchasePriceMinor,
            Boolean clearPurchasePrice,
            String currency,
            LocalDate warrantyStartDate,
            LocalDate warrantyExpirationDate,
            String seller,
            String attachmentId,
            Boolean clearAttachmentId,
            String receiptReference,
            String notes
    ) {}

    @GetMapping("/warranties")
    public Pagination.PageResponse<AdminWarranty> listWarranties(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "asc") String dir) {
        return service.listWarranties(status, query, Pagination.PageRequest.of(page, size, sort, dir));
    }

    @PostMapping("/warranties")
    public ResponseEntity<AdminWarranty> createWarranty(@RequestBody WarrantyCreateRequest req) {
        AdminWarranty created = service.createWarranty(new CreateWarrantyCommand(
                req.productName(), req.brand(), req.model(), req.serialNumber(),
                req.purchaseDate(), req.purchasePriceMinor(), req.currency(),
                req.warrantyStartDate(), req.warrantyExpirationDate(), req.seller(),
                req.attachmentId(), req.receiptReference(), req.notes()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/warranties/{id}")
    public AdminWarranty getWarranty(@PathVariable String id) {
        return service.getWarranty(id);
    }

    @PatchMapping("/warranties/{id}")
    public AdminWarranty updateWarranty(
            @PathVariable String id,
            @RequestBody WarrantyUpdateRequest req) {
        return service.updateWarranty(id, new UpdateWarrantyCommand(
                req.productName(), req.brand(), req.model(), req.serialNumber(),
                req.purchaseDate(),
                req.purchasePriceMinor() != null || Boolean.TRUE.equals(req.clearPurchasePrice()),
                Boolean.TRUE.equals(req.clearPurchasePrice()) ? null : req.purchasePriceMinor(),
                req.currency(), req.warrantyStartDate(), req.warrantyExpirationDate(), req.seller(),
                req.attachmentId() != null || Boolean.TRUE.equals(req.clearAttachmentId()),
                Boolean.TRUE.equals(req.clearAttachmentId()) ? null : req.attachmentId(),
                req.receiptReference(), req.notes()));
    }

    @DeleteMapping("/warranties/{id}")
    public ResponseEntity<Void> deleteWarranty(@PathVariable String id) {
        service.deleteWarranty(id);
        return ResponseEntity.noContent().build();
    }

    // ==================== EXPIRING DOCUMENTS ====================

    public record ExpiringDocumentCreateRequest(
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

    public record ExpiringDocumentUpdateRequest(
            String documentName,
            String documentCategory,
            String issuingAuthority,
            String documentNumber,
            LocalDate issueDate,
            Boolean clearIssueDate,
            LocalDate expirationDate,
            String attachmentId,
            Boolean clearAttachmentId,
            String documentReference,
            String notes
    ) {}

    @GetMapping("/expiring-documents")
    public Pagination.PageResponse<AdminExpiringDocument> listExpiringDocuments(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "asc") String dir) {
        return service.listExpiringDocuments(category, status, query, Pagination.PageRequest.of(page, size, sort, dir));
    }

    @PostMapping("/expiring-documents")
    public ResponseEntity<AdminExpiringDocument> createExpiringDocument(@RequestBody ExpiringDocumentCreateRequest req) {
        AdminExpiringDocument created = service.createExpiringDocument(new CreateExpiringDocumentCommand(
                req.documentName(), req.documentCategory(), req.issuingAuthority(), req.documentNumber(),
                req.issueDate(), req.expirationDate(), req.attachmentId(), req.documentReference(), req.notes()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/expiring-documents/{id}")
    public AdminExpiringDocument getExpiringDocument(@PathVariable String id) {
        return service.getExpiringDocument(id);
    }

    @PatchMapping("/expiring-documents/{id}")
    public AdminExpiringDocument updateExpiringDocument(
            @PathVariable String id,
            @RequestBody ExpiringDocumentUpdateRequest req) {
        return service.updateExpiringDocument(id, new UpdateExpiringDocumentCommand(
                req.documentName(), req.documentCategory(), req.issuingAuthority(), req.documentNumber(),
                req.issueDate() != null || Boolean.TRUE.equals(req.clearIssueDate()),
                Boolean.TRUE.equals(req.clearIssueDate()) ? null : req.issueDate(),
                req.expirationDate(),
                req.attachmentId() != null || Boolean.TRUE.equals(req.clearAttachmentId()),
                Boolean.TRUE.equals(req.clearAttachmentId()) ? null : req.attachmentId(),
                req.documentReference(), req.notes()));
    }

    @DeleteMapping("/expiring-documents/{id}")
    public ResponseEntity<Void> deleteExpiringDocument(@PathVariable String id) {
        service.deleteExpiringDocument(id);
        return ResponseEntity.noContent().build();
    }
}
