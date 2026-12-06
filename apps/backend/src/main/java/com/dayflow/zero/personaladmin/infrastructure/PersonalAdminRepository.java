package com.dayflow.zero.personaladmin.infrastructure;

import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.personaladmin.domain.BillingFrequency;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminBill;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminExpiringDocument;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminInsurancePolicy;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminSubscription;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminWarranty;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.BillPaymentRecord;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.BillStoredStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.DocumentCategory;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.InsuranceCoverageType;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.PolicyStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PersonalAdminRepository {

    private static final Map<String, String> BILL_SORT_COLUMNS = Map.of(
            "dueDate", "due_date",
            "title", "title COLLATE NOCASE",
            "amountMinor", "amount_minor",
            "status", "status",
            "createdAt", "created_at"
    );

    private static final Map<String, String> SUBSCRIPTION_SORT_COLUMNS = Map.of(
            "nextRenewalDate", "next_renewal_date",
            "name", "name COLLATE NOCASE",
            "costMinor", "cost_minor",
            "status", "status",
            "createdAt", "created_at"
    );

    private static final Map<String, String> INSURANCE_SORT_COLUMNS = Map.of(
            "expirationDate", "expiration_date",
            "policyName", "policy_name COLLATE NOCASE",
            "premiumMinor", "premium_minor",
            "status", "status",
            "createdAt", "created_at"
    );

    private static final Map<String, String> WARRANTY_SORT_COLUMNS = Map.of(
            "warrantyExpirationDate", "warranty_expiration_date",
            "productName", "product_name COLLATE NOCASE",
            "purchaseDate", "purchase_date",
            "createdAt", "created_at"
    );

    private static final Map<String, String> DOCUMENT_SORT_COLUMNS = Map.of(
            "expirationDate", "expiration_date",
            "documentName", "document_name COLLATE NOCASE",
            "documentCategory", "document_category",
            "createdAt", "created_at"
    );

    private final JdbcTemplate jdbc;

    public PersonalAdminRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean attachmentExists(String attachmentId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM attachments WHERE id = ? AND deleted_at IS NULL",
                Integer.class,
                attachmentId);
        return count != null && count > 0;
    }

    // ==================== BILLS ====================

    public void insertBill(AdminBill b) {
        jdbc.update("""
                INSERT INTO admin_bills (
                    id, title, provider, category, amount_minor, currency,
                    billing_frequency, custom_interval_days, billing_date, due_date,
                    status, payment_method, notes, attachment_id, document_reference,
                    linked_commitment_id, linked_reminder_id, archived_at, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                b.id(), b.title(), b.provider(), b.category(), b.amountMinor(), b.currency(),
                b.billingFrequency().name(), b.customIntervalDays(),
                toIsoDate(b.billingDate()), toIsoDate(b.dueDate()),
                b.status().name(), b.paymentMethod(), b.notes(), b.attachmentId(), b.documentReference(),
                b.linkedCommitmentId(), b.linkedReminderId(),
                toIsoInstant(b.archivedAt()), b.createdAt().toString(), b.updatedAt().toString());
    }

    public void updateBill(AdminBill b) {
        jdbc.update("""
                UPDATE admin_bills SET
                    title = ?, provider = ?, category = ?, amount_minor = ?, currency = ?,
                    billing_frequency = ?, custom_interval_days = ?, billing_date = ?, due_date = ?,
                    status = ?, payment_method = ?, notes = ?, attachment_id = ?, document_reference = ?,
                    linked_commitment_id = ?, linked_reminder_id = ?, archived_at = ?, updated_at = ?
                WHERE id = ?
                """,
                b.title(), b.provider(), b.category(), b.amountMinor(), b.currency(),
                b.billingFrequency().name(), b.customIntervalDays(),
                toIsoDate(b.billingDate()), toIsoDate(b.dueDate()),
                b.status().name(), b.paymentMethod(), b.notes(), b.attachmentId(), b.documentReference(),
                b.linkedCommitmentId(), b.linkedReminderId(),
                toIsoInstant(b.archivedAt()), b.updatedAt().toString(), b.id());
    }

    public Optional<AdminBill> findBillById(String id, LocalDate today) {
        List<AdminBill> list = jdbc.query(
                "SELECT * FROM admin_bills WHERE id = ? AND archived_at IS NULL",
                (rs, rowNum) -> mapBill(rs, today),
                id);
        return list.stream().findFirst();
    }

    public List<AdminBill> findAllActiveBills(LocalDate today) {
        return jdbc.query(
                "SELECT * FROM admin_bills WHERE archived_at IS NULL AND status = 'UPCOMING' ORDER BY due_date ASC",
                (rs, rowNum) -> mapBill(rs, today));
    }

    public Pagination.PageResponse<AdminBill> listBills(
            String effectiveStatusFilter,
            String category,
            String query,
            LocalDate today,
            Pagination.PageRequest pageRequest) {
        StringBuilder where = new StringBuilder(" WHERE archived_at IS NULL");
        List<Object> params = new ArrayList<>();

        if (category != null && !category.isBlank()) {
            where.append(" AND LOWER(category) = LOWER(?)");
            params.add(category.trim());
        }
        if (query != null && !query.isBlank()) {
            String like = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
            where.append(" AND (LOWER(title) LIKE ? OR LOWER(provider) LIKE ? OR LOWER(category) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
        }
        if (effectiveStatusFilter != null && !effectiveStatusFilter.isBlank()) {
            String st = effectiveStatusFilter.trim().toUpperCase(Locale.ROOT);
            switch (st) {
                case "PAID", "CANCELLED" -> {
                    where.append(" AND status = ?");
                    params.add(st);
                }
                case "OVERDUE" -> {
                    where.append(" AND status = 'UPCOMING' AND due_date < ?");
                    params.add(today.toString());
                }
                case "DUE" -> {
                    where.append(" AND status = 'UPCOMING' AND due_date >= ? AND due_date <= ?");
                    params.add(today.toString());
                    params.add(today.plusDays(PersonalAdminModels.BILL_DUE_SOON_DAYS).toString());
                }
                case "UPCOMING" -> {
                    where.append(" AND status = 'UPCOMING' AND due_date > ?");
                    params.add(today.plusDays(PersonalAdminModels.BILL_DUE_SOON_DAYS).toString());
                }
                default -> {}
            }
        }

        long total = countQuery("SELECT COUNT(*) FROM admin_bills" + where, params);
        String orderBy = resolveOrderBy(BILL_SORT_COLUMNS, pageRequest.sortBy(), "dueDate", pageRequest.direction().name());
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(pageRequest.size());
        pageParams.add(pageRequest.offset());

        List<AdminBill> items = jdbc.query(
                "SELECT * FROM admin_bills" + where + " ORDER BY " + orderBy + " LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapBill(rs, today),
                pageParams.toArray());
        return Pagination.PageResponse.of(items, pageRequest, total);
    }

    // ==================== BILL PAYMENTS ====================

    public void insertBillPayment(BillPaymentRecord p) {
        jdbc.update("""
                INSERT INTO admin_bill_payments (
                    id, bill_id, payment_date, amount_paid_minor, currency,
                    reference_id, payment_method, notes, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                p.id(), p.billId(), p.paymentDate().toString(), p.amountPaidMinor(), p.currency(),
                p.referenceId(), p.paymentMethod(), p.notes(), p.createdAt().toString());
    }

    public List<BillPaymentRecord> listBillPayments(String billId) {
        return jdbc.query(
                "SELECT * FROM admin_bill_payments WHERE bill_id = ? ORDER BY payment_date DESC, created_at DESC",
                (rs, rowNum) -> new BillPaymentRecord(
                        rs.getString("id"),
                        rs.getString("bill_id"),
                        LocalDate.parse(rs.getString("payment_date")),
                        rs.getLong("amount_paid_minor"),
                        rs.getString("currency"),
                        rs.getString("reference_id"),
                        rs.getString("payment_method"),
                        rs.getString("notes"),
                        Instant.parse(rs.getString("created_at"))),
                billId);
    }

    // ==================== SUBSCRIPTIONS ====================

    public void insertSubscription(AdminSubscription s) {
        jdbc.update("""
                INSERT INTO admin_subscriptions (
                    id, name, provider, category, cost_minor, currency,
                    billing_frequency, custom_interval_days, start_date, next_renewal_date,
                    cancellation_date, auto_renew, status, website_url, notes,
                    linked_commitment_id, linked_reminder_id, archived_at, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                s.id(), s.name(), s.provider(), s.category(), s.costMinor(), s.currency(),
                s.billingFrequency().name(), s.customIntervalDays(),
                toIsoDate(s.startDate()), toIsoDate(s.nextRenewalDate()), toIsoDate(s.cancellationDate()),
                s.autoRenew() ? 1 : 0, s.status().name(), s.websiteUrl(), s.notes(),
                s.linkedCommitmentId(), s.linkedReminderId(),
                toIsoInstant(s.archivedAt()), s.createdAt().toString(), s.updatedAt().toString());
    }

    public void updateSubscription(AdminSubscription s) {
        jdbc.update("""
                UPDATE admin_subscriptions SET
                    name = ?, provider = ?, category = ?, cost_minor = ?, currency = ?,
                    billing_frequency = ?, custom_interval_days = ?, start_date = ?, next_renewal_date = ?,
                    cancellation_date = ?, auto_renew = ?, status = ?, website_url = ?, notes = ?,
                    linked_commitment_id = ?, linked_reminder_id = ?, archived_at = ?, updated_at = ?
                WHERE id = ?
                """,
                s.name(), s.provider(), s.category(), s.costMinor(), s.currency(),
                s.billingFrequency().name(), s.customIntervalDays(),
                toIsoDate(s.startDate()), toIsoDate(s.nextRenewalDate()), toIsoDate(s.cancellationDate()),
                s.autoRenew() ? 1 : 0, s.status().name(), s.websiteUrl(), s.notes(),
                s.linkedCommitmentId(), s.linkedReminderId(),
                toIsoInstant(s.archivedAt()), s.updatedAt().toString(), s.id());
    }

    public Optional<AdminSubscription> findSubscriptionById(String id, LocalDate today) {
        List<AdminSubscription> list = jdbc.query(
                "SELECT * FROM admin_subscriptions WHERE id = ? AND archived_at IS NULL",
                (rs, rowNum) -> mapSubscription(rs, today),
                id);
        return list.stream().findFirst();
    }

    public List<AdminSubscription> findAllActiveSubscriptions(LocalDate today) {
        return jdbc.query(
                "SELECT * FROM admin_subscriptions WHERE archived_at IS NULL AND status = 'ACTIVE' ORDER BY next_renewal_date ASC",
                (rs, rowNum) -> mapSubscription(rs, today));
    }

    public Pagination.PageResponse<AdminSubscription> listSubscriptions(
            String status,
            String category,
            String query,
            LocalDate today,
            Pagination.PageRequest pageRequest) {
        StringBuilder where = new StringBuilder(" WHERE archived_at IS NULL");
        List<Object> params = new ArrayList<>();

        if (status != null && !status.isBlank()) {
            String st = status.trim().toUpperCase(Locale.ROOT);
            if ("ACTIVE".equals(st) || "CANCELLED".equals(st)) {
                where.append(" AND status = ?");
                params.add(st);
            }
        }
        if (category != null && !category.isBlank()) {
            where.append(" AND LOWER(category) = LOWER(?)");
            params.add(category.trim());
        }
        if (query != null && !query.isBlank()) {
            String like = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
            where.append(" AND (LOWER(name) LIKE ? OR LOWER(provider) LIKE ? OR LOWER(category) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
        }

        long total = countQuery("SELECT COUNT(*) FROM admin_subscriptions" + where, params);
        String orderBy = resolveOrderBy(SUBSCRIPTION_SORT_COLUMNS, pageRequest.sortBy(), "nextRenewalDate", pageRequest.direction().name());
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(pageRequest.size());
        pageParams.add(pageRequest.offset());

        List<AdminSubscription> items = jdbc.query(
                "SELECT * FROM admin_subscriptions" + where + " ORDER BY " + orderBy + " LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapSubscription(rs, today),
                pageParams.toArray());
        return Pagination.PageResponse.of(items, pageRequest, total);
    }

    // ==================== INSURANCE ====================

    public void insertInsurance(AdminInsurancePolicy p) {
        jdbc.update("""
                INSERT INTO admin_insurance_policies (
                    id, policy_name, provider, policy_number, coverage_type,
                    premium_minor, currency, start_date, expiration_date,
                    renewal_frequency, custom_interval_days, status, notes,
                    attachment_id, document_reference, linked_commitment_id, linked_reminder_id,
                    archived_at, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                p.id(), p.policyName(), p.provider(), p.policyNumber(), p.coverageType().name(),
                p.premiumMinor(), p.currency(), toIsoDate(p.startDate()), toIsoDate(p.expirationDate()),
                p.renewalFrequency().name(), p.customIntervalDays(), p.status().name(), p.notes(),
                p.attachmentId(), p.documentReference(), p.linkedCommitmentId(), p.linkedReminderId(),
                toIsoInstant(p.archivedAt()), p.createdAt().toString(), p.updatedAt().toString());
    }

    public void updateInsurance(AdminInsurancePolicy p) {
        jdbc.update("""
                UPDATE admin_insurance_policies SET
                    policy_name = ?, provider = ?, policy_number = ?, coverage_type = ?,
                    premium_minor = ?, currency = ?, start_date = ?, expiration_date = ?,
                    renewal_frequency = ?, custom_interval_days = ?, status = ?, notes = ?,
                    attachment_id = ?, document_reference = ?, linked_commitment_id = ?, linked_reminder_id = ?,
                    archived_at = ?, updated_at = ?
                WHERE id = ?
                """,
                p.policyName(), p.provider(), p.policyNumber(), p.coverageType().name(),
                p.premiumMinor(), p.currency(), toIsoDate(p.startDate()), toIsoDate(p.expirationDate()),
                p.renewalFrequency().name(), p.customIntervalDays(), p.status().name(), p.notes(),
                p.attachmentId(), p.documentReference(), p.linkedCommitmentId(), p.linkedReminderId(),
                toIsoInstant(p.archivedAt()), p.updatedAt().toString(), p.id());
    }

    public Optional<AdminInsurancePolicy> findInsuranceById(String id, LocalDate today) {
        List<AdminInsurancePolicy> list = jdbc.query(
                "SELECT * FROM admin_insurance_policies WHERE id = ? AND archived_at IS NULL",
                (rs, rowNum) -> mapInsurance(rs, today),
                id);
        return list.stream().findFirst();
    }

    public List<AdminInsurancePolicy> findAllActiveInsurance(LocalDate today) {
        return jdbc.query(
                "SELECT * FROM admin_insurance_policies WHERE archived_at IS NULL AND status = 'ACTIVE' ORDER BY expiration_date ASC",
                (rs, rowNum) -> mapInsurance(rs, today));
    }

    public Pagination.PageResponse<AdminInsurancePolicy> listInsurance(
            String coverageType,
            String status,
            String query,
            LocalDate today,
            Pagination.PageRequest pageRequest) {
        StringBuilder where = new StringBuilder(" WHERE archived_at IS NULL");
        List<Object> params = new ArrayList<>();

        if (coverageType != null && !coverageType.isBlank()) {
            where.append(" AND coverage_type = ?");
            params.add(coverageType.trim().toUpperCase(Locale.ROOT));
        }
        if (status != null && !status.isBlank()) {
            String st = status.trim().toUpperCase(Locale.ROOT);
            switch (st) {
                case "CANCELLED" -> where.append(" AND status = 'CANCELLED'");
                case "EXPIRED" -> {
                    where.append(" AND status = 'ACTIVE' AND expiration_date < ?");
                    params.add(today.toString());
                }
                case "EXPIRING_SOON" -> {
                    where.append(" AND status = 'ACTIVE' AND expiration_date >= ? AND expiration_date <= ?");
                    params.add(today.toString());
                    params.add(today.plusDays(PersonalAdminModels.EXPIRY_SOON_DAYS).toString());
                }
                case "ACTIVE" -> {
                    where.append(" AND status = 'ACTIVE' AND expiration_date >= ?");
                    params.add(today.toString());
                }
                default -> {}
            }
        }
        if (query != null && !query.isBlank()) {
            String like = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
            where.append(" AND (LOWER(policy_name) LIKE ? OR LOWER(provider) LIKE ?)");
            params.add(like);
            params.add(like);
        }

        long total = countQuery("SELECT COUNT(*) FROM admin_insurance_policies" + where, params);
        String orderBy = resolveOrderBy(INSURANCE_SORT_COLUMNS, pageRequest.sortBy(), "expirationDate", pageRequest.direction().name());
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(pageRequest.size());
        pageParams.add(pageRequest.offset());

        List<AdminInsurancePolicy> items = jdbc.query(
                "SELECT * FROM admin_insurance_policies" + where + " ORDER BY " + orderBy + " LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapInsurance(rs, today),
                pageParams.toArray());
        return Pagination.PageResponse.of(items, pageRequest, total);
    }

    // ==================== WARRANTIES ====================

    public void insertWarranty(AdminWarranty w) {
        jdbc.update("""
                INSERT INTO admin_warranties (
                    id, product_name, brand, model, serial_number, purchase_date,
                    purchase_price_minor, currency, warranty_start_date, warranty_expiration_date,
                    seller, attachment_id, receipt_reference, notes, linked_reminder_id,
                    archived_at, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                w.id(), w.productName(), w.brand(), w.model(), w.serialNumber(),
                toIsoDate(w.purchaseDate()), w.purchasePriceMinor(), w.currency(),
                toIsoDate(w.warrantyStartDate()), toIsoDate(w.warrantyExpirationDate()),
                w.seller(), w.attachmentId(), w.receiptReference(), w.notes(), w.linkedReminderId(),
                toIsoInstant(w.archivedAt()), w.createdAt().toString(), w.updatedAt().toString());
    }

    public void updateWarranty(AdminWarranty w) {
        jdbc.update("""
                UPDATE admin_warranties SET
                    product_name = ?, brand = ?, model = ?, serial_number = ?, purchase_date = ?,
                    purchase_price_minor = ?, currency = ?, warranty_start_date = ?, warranty_expiration_date = ?,
                    seller = ?, attachment_id = ?, receipt_reference = ?, notes = ?, linked_reminder_id = ?,
                    archived_at = ?, updated_at = ?
                WHERE id = ?
                """,
                w.productName(), w.brand(), w.model(), w.serialNumber(),
                toIsoDate(w.purchaseDate()), w.purchasePriceMinor(), w.currency(),
                toIsoDate(w.warrantyStartDate()), toIsoDate(w.warrantyExpirationDate()),
                w.seller(), w.attachmentId(), w.receiptReference(), w.notes(), w.linkedReminderId(),
                toIsoInstant(w.archivedAt()), w.updatedAt().toString(), w.id());
    }

    public Optional<AdminWarranty> findWarrantyById(String id, LocalDate today) {
        List<AdminWarranty> list = jdbc.query(
                "SELECT * FROM admin_warranties WHERE id = ? AND archived_at IS NULL",
                (rs, rowNum) -> mapWarranty(rs, today),
                id);
        return list.stream().findFirst();
    }

    public List<AdminWarranty> findAllWarranties(LocalDate today) {
        return jdbc.query(
                "SELECT * FROM admin_warranties WHERE archived_at IS NULL ORDER BY warranty_expiration_date ASC",
                (rs, rowNum) -> mapWarranty(rs, today));
    }

    public Pagination.PageResponse<AdminWarranty> listWarranties(
            String status,
            String query,
            LocalDate today,
            Pagination.PageRequest pageRequest) {
        StringBuilder where = new StringBuilder(" WHERE archived_at IS NULL");
        List<Object> params = new ArrayList<>();

        if (status != null && !status.isBlank()) {
            String st = status.trim().toUpperCase(Locale.ROOT);
            switch (st) {
                case "EXPIRED" -> {
                    where.append(" AND warranty_expiration_date < ?");
                    params.add(today.toString());
                }
                case "EXPIRING_SOON" -> {
                    where.append(" AND warranty_expiration_date >= ? AND warranty_expiration_date <= ?");
                    params.add(today.toString());
                    params.add(today.plusDays(PersonalAdminModels.EXPIRY_SOON_DAYS).toString());
                }
                case "ACTIVE" -> {
                    where.append(" AND warranty_expiration_date >= ?");
                    params.add(today.toString());
                }
                default -> {}
            }
        }
        if (query != null && !query.isBlank()) {
            String like = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
            where.append(" AND (LOWER(product_name) LIKE ? OR LOWER(brand) LIKE ? OR LOWER(model) LIKE ? OR LOWER(seller) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }

        long total = countQuery("SELECT COUNT(*) FROM admin_warranties" + where, params);
        String orderBy = resolveOrderBy(WARRANTY_SORT_COLUMNS, pageRequest.sortBy(), "warrantyExpirationDate", pageRequest.direction().name());
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(pageRequest.size());
        pageParams.add(pageRequest.offset());

        List<AdminWarranty> items = jdbc.query(
                "SELECT * FROM admin_warranties" + where + " ORDER BY " + orderBy + " LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapWarranty(rs, today),
                pageParams.toArray());
        return Pagination.PageResponse.of(items, pageRequest, total);
    }

    // ==================== EXPIRING DOCUMENTS ====================

    public void insertExpiringDocument(AdminExpiringDocument d) {
        jdbc.update("""
                INSERT INTO admin_expiring_documents (
                    id, document_name, document_category, issuing_authority, document_number,
                    issue_date, expiration_date, attachment_id, document_reference, notes,
                    linked_reminder_id, archived_at, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                d.id(), d.documentName(), d.documentCategory().name(), d.issuingAuthority(), d.documentNumber(),
                toIsoDate(d.issueDate()), toIsoDate(d.expirationDate()), d.attachmentId(), d.documentReference(),
                d.notes(), d.linkedReminderId(), toIsoInstant(d.archivedAt()),
                d.createdAt().toString(), d.updatedAt().toString());
    }

    public void updateExpiringDocument(AdminExpiringDocument d) {
        jdbc.update("""
                UPDATE admin_expiring_documents SET
                    document_name = ?, document_category = ?, issuing_authority = ?, document_number = ?,
                    issue_date = ?, expiration_date = ?, attachment_id = ?, document_reference = ?,
                    notes = ?, linked_reminder_id = ?, archived_at = ?, updated_at = ?
                WHERE id = ?
                """,
                d.documentName(), d.documentCategory().name(), d.issuingAuthority(), d.documentNumber(),
                toIsoDate(d.issueDate()), toIsoDate(d.expirationDate()), d.attachmentId(), d.documentReference(),
                d.notes(), d.linkedReminderId(), toIsoInstant(d.archivedAt()),
                d.updatedAt().toString(), d.id());
    }

    public Optional<AdminExpiringDocument> findExpiringDocumentById(String id, LocalDate today) {
        List<AdminExpiringDocument> list = jdbc.query(
                "SELECT * FROM admin_expiring_documents WHERE id = ? AND archived_at IS NULL",
                (rs, rowNum) -> mapDocument(rs, today),
                id);
        return list.stream().findFirst();
    }

    public List<AdminExpiringDocument> findAllExpiringDocuments(LocalDate today) {
        return jdbc.query(
                "SELECT * FROM admin_expiring_documents WHERE archived_at IS NULL ORDER BY expiration_date ASC",
                (rs, rowNum) -> mapDocument(rs, today));
    }

    public Pagination.PageResponse<AdminExpiringDocument> listExpiringDocuments(
            String category,
            String status,
            String query,
            LocalDate today,
            Pagination.PageRequest pageRequest) {
        StringBuilder where = new StringBuilder(" WHERE archived_at IS NULL");
        List<Object> params = new ArrayList<>();

        if (category != null && !category.isBlank()) {
            where.append(" AND document_category = ?");
            params.add(category.trim().toUpperCase(Locale.ROOT));
        }
        if (status != null && !status.isBlank()) {
            String st = status.trim().toUpperCase(Locale.ROOT);
            switch (st) {
                case "EXPIRED" -> {
                    where.append(" AND expiration_date < ?");
                    params.add(today.toString());
                }
                case "EXPIRING_SOON" -> {
                    where.append(" AND expiration_date >= ? AND expiration_date <= ?");
                    params.add(today.toString());
                    params.add(today.plusDays(PersonalAdminModels.EXPIRY_SOON_DAYS).toString());
                }
                case "ACTIVE" -> {
                    where.append(" AND expiration_date >= ?");
                    params.add(today.toString());
                }
                default -> {}
            }
        }
        if (query != null && !query.isBlank()) {
            String like = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
            where.append(" AND (LOWER(document_name) LIKE ? OR LOWER(issuing_authority) LIKE ?)");
            params.add(like);
            params.add(like);
        }

        long total = countQuery("SELECT COUNT(*) FROM admin_expiring_documents" + where, params);
        String orderBy = resolveOrderBy(DOCUMENT_SORT_COLUMNS, pageRequest.sortBy(), "expirationDate", pageRequest.direction().name());
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(pageRequest.size());
        pageParams.add(pageRequest.offset());

        List<AdminExpiringDocument> items = jdbc.query(
                "SELECT * FROM admin_expiring_documents" + where + " ORDER BY " + orderBy + " LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapDocument(rs, today),
                pageParams.toArray());
        return Pagination.PageResponse.of(items, pageRequest, total);
    }

    // ==================== MAPPERS & HELPERS ====================

    private static AdminBill mapBill(ResultSet rs, LocalDate today) throws SQLException {
        BillStoredStatus stored = BillStoredStatus.valueOf(rs.getString("status"));
        LocalDate dueDate = LocalDate.parse(rs.getString("due_date"));
        return new AdminBill(
                rs.getString("id"),
                rs.getString("title"),
                rs.getString("provider"),
                rs.getString("category"),
                rs.getLong("amount_minor"),
                rs.getString("currency"),
                BillingFrequency.valueOf(rs.getString("billing_frequency")),
                getNullableInt(rs, "custom_interval_days"),
                parseNullableDate(rs.getString("billing_date")),
                dueDate,
                stored,
                PersonalAdminModels.deriveBillStatus(stored, dueDate, today),
                ChronoUnit.DAYS.between(today, dueDate),
                rs.getString("payment_method"),
                rs.getString("notes"),
                rs.getString("attachment_id"),
                rs.getString("document_reference"),
                rs.getString("linked_commitment_id"),
                rs.getString("linked_reminder_id"),
                parseNullableInstant(rs.getString("archived_at")),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at")));
    }

    private static AdminSubscription mapSubscription(ResultSet rs, LocalDate today) throws SQLException {
        BillingFrequency freq = BillingFrequency.valueOf(rs.getString("billing_frequency"));
        Integer customDays = getNullableInt(rs, "custom_interval_days");
        long costMinor = rs.getLong("cost_minor");
        SubscriptionStatus status = SubscriptionStatus.valueOf(rs.getString("status"));
        LocalDate nextRenewal = parseNullableDate(rs.getString("next_renewal_date"));
        Long daysUntil = nextRenewal != null ? ChronoUnit.DAYS.between(today, nextRenewal) : null;
        boolean approaching = status == SubscriptionStatus.ACTIVE
                && daysUntil != null && daysUntil >= 0
                && daysUntil <= PersonalAdminModels.SUBSCRIPTION_RENEWAL_SOON_DAYS;
        return new AdminSubscription(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("provider"),
                rs.getString("category"),
                costMinor,
                rs.getString("currency"),
                freq,
                customDays,
                freq.monthlyEquivalentMinor(costMinor, customDays),
                freq.annualEquivalentMinor(costMinor, customDays),
                LocalDate.parse(rs.getString("start_date")),
                nextRenewal,
                parseNullableDate(rs.getString("cancellation_date")),
                rs.getInt("auto_renew") == 1,
                status,
                approaching,
                daysUntil,
                rs.getString("website_url"),
                rs.getString("notes"),
                rs.getString("linked_commitment_id"),
                rs.getString("linked_reminder_id"),
                parseNullableInstant(rs.getString("archived_at")),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at")));
    }

    private static AdminInsurancePolicy mapInsurance(ResultSet rs, LocalDate today) throws SQLException {
        PolicyStatus status = PolicyStatus.valueOf(rs.getString("status"));
        LocalDate exp = LocalDate.parse(rs.getString("expiration_date"));
        String policyNumber = rs.getString("policy_number");
        return new AdminInsurancePolicy(
                rs.getString("id"),
                rs.getString("policy_name"),
                rs.getString("provider"),
                policyNumber,
                PersonalAdminModels.maskSensitiveIdentifier(policyNumber),
                InsuranceCoverageType.valueOf(rs.getString("coverage_type")),
                rs.getLong("premium_minor"),
                rs.getString("currency"),
                LocalDate.parse(rs.getString("start_date")),
                exp,
                BillingFrequency.valueOf(rs.getString("renewal_frequency")),
                getNullableInt(rs, "custom_interval_days"),
                status,
                PersonalAdminModels.deriveExpiryStatus(exp, today, status == PolicyStatus.CANCELLED),
                ChronoUnit.DAYS.between(today, exp),
                rs.getString("notes"),
                rs.getString("attachment_id"),
                rs.getString("document_reference"),
                rs.getString("linked_commitment_id"),
                rs.getString("linked_reminder_id"),
                parseNullableInstant(rs.getString("archived_at")),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at")));
    }

    private static AdminWarranty mapWarranty(ResultSet rs, LocalDate today) throws SQLException {
        LocalDate start = LocalDate.parse(rs.getString("warranty_start_date"));
        LocalDate exp = LocalDate.parse(rs.getString("warranty_expiration_date"));
        return new AdminWarranty(
                rs.getString("id"),
                rs.getString("product_name"),
                rs.getString("brand"),
                rs.getString("model"),
                rs.getString("serial_number"),
                LocalDate.parse(rs.getString("purchase_date")),
                getNullableLong(rs, "purchase_price_minor"),
                rs.getString("currency"),
                start,
                exp,
                AdminWarranty.computeDurationDays(start, exp),
                PersonalAdminModels.deriveExpiryStatus(exp, today, false),
                ChronoUnit.DAYS.between(today, exp),
                rs.getString("seller"),
                rs.getString("attachment_id"),
                rs.getString("receipt_reference"),
                rs.getString("notes"),
                rs.getString("linked_reminder_id"),
                parseNullableInstant(rs.getString("archived_at")),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at")));
    }

    private static AdminExpiringDocument mapDocument(ResultSet rs, LocalDate today) throws SQLException {
        LocalDate exp = LocalDate.parse(rs.getString("expiration_date"));
        String docNum = rs.getString("document_number");
        return new AdminExpiringDocument(
                rs.getString("id"),
                rs.getString("document_name"),
                DocumentCategory.valueOf(rs.getString("document_category")),
                rs.getString("issuing_authority"),
                docNum,
                PersonalAdminModels.maskSensitiveIdentifier(docNum),
                parseNullableDate(rs.getString("issue_date")),
                exp,
                PersonalAdminModels.deriveExpiryStatus(exp, today, false),
                ChronoUnit.DAYS.between(today, exp),
                rs.getString("attachment_id"),
                rs.getString("document_reference"),
                rs.getString("notes"),
                rs.getString("linked_reminder_id"),
                parseNullableInstant(rs.getString("archived_at")),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at")));
    }

    private long countQuery(String sql, List<Object> params) {
        Long count = jdbc.queryForObject(sql, Long.class, params.toArray());
        return count != null ? count : 0L;
    }

    private static String resolveOrderBy(
            Map<String, String> allowed, String requestedSort, String defaultKey, String dir) {
        String col = (requestedSort != null && allowed.containsKey(requestedSort))
                ? allowed.get(requestedSort)
                : allowed.get(defaultKey);
        String direction = "desc".equalsIgnoreCase(dir) ? "DESC" : "ASC";
        return col + " " + direction + ", created_at DESC";
    }

    private static String toIsoDate(LocalDate d) {
        return d != null ? d.toString() : null;
    }

    private static String toIsoInstant(Instant i) {
        return i != null ? i.toString() : null;
    }

    private static LocalDate parseNullableDate(String raw) {
        return (raw == null || raw.isBlank()) ? null : LocalDate.parse(raw);
    }

    private static Instant parseNullableInstant(String raw) {
        return (raw == null || raw.isBlank()) ? null : Instant.parse(raw);
    }

    private static Integer getNullableInt(ResultSet rs, String col) throws SQLException {
        int val = rs.getInt(col);
        return rs.wasNull() ? null : val;
    }

    private static Long getNullableLong(ResultSet rs, String col) throws SQLException {
        long val = rs.getLong(col);
        return rs.wasNull() ? null : val;
    }
}
