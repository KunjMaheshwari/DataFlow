package com.dayflow.zero.personaladmin.infrastructure;

import com.dayflow.zero.personaladmin.domain.PersonalAdminModels;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.BillingFrequency;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.FinancialObligation;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.ObligationCategory;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.ObligationStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.PaymentRecord;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.PaymentRecordStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.Subscription;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionCategory;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PersonalAdminRepository {

    private final JdbcClient jdbcClient;

    public PersonalAdminRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /* Financial Obligations */
    public void insertObligation(FinancialObligation o) {
        jdbcClient.sql("""
                INSERT INTO financial_obligations (
                    id, recurrence_group_id, name, category, description, amount, variable_amount,
                    currency, due_date, billing_frequency, status, payment_method, provider, notes,
                    start_date, end_date, reminder_days_before, remind_if_overdue,
                    archived_at, created_at, updated_at
                ) VALUES (
                    :id, :groupId, :name, :category, :description, :amount, :variableAmount,
                    :currency, :dueDate, :frequency, :status, :paymentMethod, :provider, :notes,
                    :startDate, :endDate, :reminderDays, :remindOverdue,
                    :archivedAt, :createdAt, :updatedAt
                )
                """)
                .param("id", o.id())
                .param("groupId", o.recurrenceGroupId())
                .param("name", o.name())
                .param("category", o.category().name())
                .param("description", o.description())
                .param("amount", o.amount().setScale(2, RoundingMode.HALF_UP).toPlainString())
                .param("variableAmount", o.variableAmount() ? 1 : 0)
                .param("currency", o.currency())
                .param("dueDate", o.dueDate().toString())
                .param("frequency", o.billingFrequency().name())
                .param("status", o.status().name())
                .param("paymentMethod", o.paymentMethod())
                .param("provider", o.provider())
                .param("notes", o.notes())
                .param("startDate", o.startDate().toString())
                .param("endDate", o.endDate() != null ? o.endDate().toString() : null)
                .param("reminderDays", PersonalAdminModels.serializeReminderDays(o.reminderDaysBefore()))
                .param("remindOverdue", o.remindIfOverdue() ? 1 : 0)
                .param("archivedAt", toIso(o.archivedAt()))
                .param("createdAt", o.createdAt().toString())
                .param("updatedAt", o.updatedAt().toString())
                .update();
    }

    public void updateObligation(FinancialObligation o) {
        jdbcClient.sql("""
                UPDATE financial_obligations SET
                    name = :name,
                    category = :category,
                    description = :description,
                    amount = :amount,
                    variable_amount = :variableAmount,
                    currency = :currency,
                    due_date = :dueDate,
                    billing_frequency = :frequency,
                    status = :status,
                    payment_method = :paymentMethod,
                    provider = :provider,
                    notes = :notes,
                    start_date = :startDate,
                    end_date = :endDate,
                    reminder_days_before = :reminderDays,
                    remind_if_overdue = :remindOverdue,
                    archived_at = :archivedAt,
                    updated_at = :updatedAt
                WHERE id = :id
                """)
                .param("id", o.id())
                .param("name", o.name())
                .param("category", o.category().name())
                .param("description", o.description())
                .param("amount", o.amount().setScale(2, RoundingMode.HALF_UP).toPlainString())
                .param("variableAmount", o.variableAmount() ? 1 : 0)
                .param("currency", o.currency())
                .param("dueDate", o.dueDate().toString())
                .param("frequency", o.billingFrequency().name())
                .param("status", o.status().name())
                .param("paymentMethod", o.paymentMethod())
                .param("provider", o.provider())
                .param("notes", o.notes())
                .param("startDate", o.startDate().toString())
                .param("endDate", o.endDate() != null ? o.endDate().toString() : null)
                .param("reminderDays", PersonalAdminModels.serializeReminderDays(o.reminderDaysBefore()))
                .param("remindOverdue", o.remindIfOverdue() ? 1 : 0)
                .param("archivedAt", toIso(o.archivedAt()))
                .param("updatedAt", o.updatedAt().toString())
                .update();
    }

    public Optional<FinancialObligation> findObligationById(String id, LocalDate today) {
        return jdbcClient.sql("SELECT * FROM financial_obligations WHERE id = :id")
                .param("id", id)
                .query((rs, rowNum) -> mapObligation(rs, today))
                .optional();
    }

    public boolean existsActiveOccurrence(String recurrenceGroupId, LocalDate dueDate) {
        Long c = jdbcClient.sql("""
                SELECT COUNT(*) FROM financial_obligations
                WHERE recurrence_group_id = :groupId
                  AND due_date = :dueDate
                  AND archived_at IS NULL
                  AND status != 'CANCELLED'
                """)
                .param("groupId", recurrenceGroupId)
                .param("dueDate", dueDate.toString())
                .query(Long.class)
                .single();
        return c != null && c > 0;
    }

    public List<FinancialObligation> listObligations(
            ObligationCategory categoryFilter,
            ObligationStatus statusFilter,
            String currencyFilter,
            boolean includeArchived,
            int limit,
            LocalDate today) {
        StringBuilder sql = new StringBuilder("SELECT * FROM financial_obligations WHERE 1=1");
        if (!includeArchived) sql.append(" AND archived_at IS NULL");
        if (categoryFilter != null) sql.append(" AND category = :category");
        if (statusFilter != null) sql.append(" AND status = :status");
        if (currencyFilter != null && !currencyFilter.isBlank()) sql.append(" AND currency = :currency");
        sql.append(" ORDER BY due_date ASC, created_at DESC LIMIT :limit");

        var spec = jdbcClient.sql(sql.toString())
                .param("limit", Math.min(Math.max(limit, 1), 300));
        if (categoryFilter != null) spec = spec.param("category", categoryFilter.name());
        if (statusFilter != null) spec = spec.param("status", statusFilter.name());
        if (currencyFilter != null && !currencyFilter.isBlank()) spec = spec.param("currency", currencyFilter);
        return spec.query((rs, rowNum) -> mapObligation(rs, today)).list();
    }

    /* Payment Records (Append-only) */
    public void insertPayment(PaymentRecord p) {
        jdbcClient.sql("""
                INSERT INTO payment_records (
                    id, obligation_id, amount_paid, currency, payment_date,
                    payment_method, transaction_reference, notes, record_status,
                    corrects_payment_id, idempotency_key, created_at
                ) VALUES (
                    :id, :obligationId, :amountPaid, :currency, :paymentDate,
                    :paymentMethod, :txRef, :notes, :recordStatus,
                    :correctsId, :idemKey, :createdAt
                )
                """)
                .param("id", p.id())
                .param("obligationId", p.obligationId())
                .param("amountPaid", p.amountPaid().setScale(2, RoundingMode.HALF_UP).toPlainString())
                .param("currency", p.currency())
                .param("paymentDate", p.paymentDate().toString())
                .param("paymentMethod", p.paymentMethod())
                .param("txRef", p.transactionReference())
                .param("notes", p.notes())
                .param("recordStatus", p.recordStatus().name())
                .param("correctsId", p.correctsPaymentId())
                .param("idemKey", p.idempotencyKey())
                .param("createdAt", p.createdAt().toString())
                .update();
    }

    public void markPaymentReversed(String paymentId) {
        jdbcClient.sql("UPDATE payment_records SET record_status = 'REVERSED' WHERE id = :id")
                .param("id", paymentId)
                .update();
    }

    public Optional<PaymentRecord> findPaymentById(String id) {
        return jdbcClient.sql("SELECT * FROM payment_records WHERE id = :id")
                .param("id", id)
                .query(this::mapPayment)
                .optional();
    }

    public boolean existsPaymentByIdempotencyKey(String obligationId, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) return false;
        Long c = jdbcClient.sql("""
                SELECT COUNT(*) FROM payment_records
                WHERE obligation_id = :obligationId AND idempotency_key = :idemKey
                """)
                .param("obligationId", obligationId)
                .param("idemKey", idempotencyKey.trim())
                .query(Long.class)
                .single();
        return c != null && c > 0;
    }

    public List<PaymentRecord> listPaymentsForObligation(String obligationId) {
        return jdbcClient.sql("""
                SELECT * FROM payment_records
                WHERE obligation_id = :obligationId
                ORDER BY payment_date DESC, created_at DESC
                """)
                .param("obligationId", obligationId)
                .query(this::mapPayment)
                .list();
    }

    public List<PaymentRecord> listRecentPayments(int limit) {
        return jdbcClient.sql("""
                SELECT * FROM payment_records
                ORDER BY payment_date DESC, created_at DESC
                LIMIT :limit
                """)
                .param("limit", Math.min(Math.max(limit, 1), 200))
                .query(this::mapPayment)
                .list();
    }

    public List<PaymentRecord> listPaymentsInDateRange(LocalDate from, LocalDate to) {
        return jdbcClient.sql("""
                SELECT * FROM payment_records
                WHERE record_status IN ('RECORDED', 'CORRECTION')
                  AND payment_date >= :from
                  AND payment_date <= :to
                ORDER BY payment_date DESC
                """)
                .param("from", from.toString())
                .param("to", to.toString())
                .query(this::mapPayment)
                .list();
    }

    public BigDecimal sumActivePaymentsForObligation(String obligationId) {
        List<String> amounts = jdbcClient.sql("""
                SELECT amount_paid FROM payment_records
                WHERE obligation_id = :obligationId
                  AND record_status IN ('RECORDED', 'CORRECTION')
                """)
                .param("obligationId", obligationId)
                .query(String.class)
                .list();
        BigDecimal total = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        for (String a : amounts) {
            total = total.add(PersonalAdminModels.parseDecimal(a));
        }
        return total;
    }

    /* Subscriptions */
    public void insertSubscription(Subscription s) {
        jdbcClient.sql("""
                INSERT INTO subscriptions (
                    id, name, provider, category, amount, currency, billing_cycle,
                    start_date, next_billing_date, renewal_date, auto_renewal,
                    payment_method, status, cancelled_at, archived_at, notes,
                    last_reviewed_at, created_at, updated_at
                ) VALUES (
                    :id, :name, :provider, :category, :amount, :currency, :cycle,
                    :startDate, :nextBillingDate, :renewalDate, :autoRenewal,
                    :paymentMethod, :status, :cancelledAt, :archivedAt, :notes,
                    :lastReviewedAt, :createdAt, :updatedAt
                )
                """)
                .param("id", s.id())
                .param("name", s.name())
                .param("provider", s.provider())
                .param("category", s.category().name())
                .param("amount", s.amount().setScale(2, RoundingMode.HALF_UP).toPlainString())
                .param("currency", s.currency())
                .param("cycle", s.billingCycle().name())
                .param("startDate", s.startDate().toString())
                .param("nextBillingDate", s.nextBillingDate().toString())
                .param("renewalDate", s.renewalDate().toString())
                .param("autoRenewal", s.autoRenewal() ? 1 : 0)
                .param("paymentMethod", s.paymentMethod())
                .param("status", s.status().name())
                .param("cancelledAt", toIso(s.cancelledAt()))
                .param("archivedAt", toIso(s.archivedAt()))
                .param("notes", s.notes())
                .param("lastReviewedAt", toIso(s.lastReviewedAt()))
                .param("createdAt", s.createdAt().toString())
                .param("updatedAt", s.updatedAt().toString())
                .update();
    }

    public void updateSubscription(Subscription s) {
        jdbcClient.sql("""
                UPDATE subscriptions SET
                    name = :name,
                    provider = :provider,
                    category = :category,
                    amount = :amount,
                    currency = :currency,
                    billing_cycle = :cycle,
                    start_date = :startDate,
                    next_billing_date = :nextBillingDate,
                    renewal_date = :renewalDate,
                    auto_renewal = :autoRenewal,
                    payment_method = :paymentMethod,
                    status = :status,
                    cancelled_at = :cancelledAt,
                    archived_at = :archivedAt,
                    notes = :notes,
                    last_reviewed_at = :lastReviewedAt,
                    updated_at = :updatedAt
                WHERE id = :id
                """)
                .param("id", s.id())
                .param("name", s.name())
                .param("provider", s.provider())
                .param("category", s.category().name())
                .param("amount", s.amount().setScale(2, RoundingMode.HALF_UP).toPlainString())
                .param("currency", s.currency())
                .param("cycle", s.billingCycle().name())
                .param("startDate", s.startDate().toString())
                .param("nextBillingDate", s.nextBillingDate().toString())
                .param("renewalDate", s.renewalDate().toString())
                .param("autoRenewal", s.autoRenewal() ? 1 : 0)
                .param("paymentMethod", s.paymentMethod())
                .param("status", s.status().name())
                .param("cancelledAt", toIso(s.cancelledAt()))
                .param("archivedAt", toIso(s.archivedAt()))
                .param("notes", s.notes())
                .param("lastReviewedAt", toIso(s.lastReviewedAt()))
                .param("updatedAt", s.updatedAt().toString())
                .update();
    }

    public Optional<Subscription> findSubscriptionById(String id, Instant now) {
        return jdbcClient.sql("SELECT * FROM subscriptions WHERE id = :id")
                .param("id", id)
                .query((rs, rowNum) -> mapSubscription(rs, now))
                .optional();
    }

    public List<Subscription> listSubscriptions(
            SubscriptionStatus statusFilter,
            boolean includeArchived,
            int limit,
            Instant now) {
        StringBuilder sql = new StringBuilder("SELECT * FROM subscriptions WHERE 1=1");
        if (statusFilter != null) {
            sql.append(" AND status = :status");
        } else if (!includeArchived) {
            sql.append(" AND status != 'ARCHIVED'");
        }
        sql.append(" ORDER BY next_billing_date ASC, name ASC LIMIT :limit");

        var spec = jdbcClient.sql(sql.toString())
                .param("limit", Math.min(Math.max(limit, 1), 200));
        if (statusFilter != null) spec = spec.param("status", statusFilter.name());
        return spec.query((rs, rowNum) -> mapSubscription(rs, now)).list();
    }

    private FinancialObligation mapObligation(ResultSet rs, LocalDate today) throws SQLException {
        String id = rs.getString("id");
        BigDecimal amount = PersonalAdminModels.parseDecimal(rs.getString("amount"));
        BigDecimal paid = sumActivePaymentsForObligation(id);
        BigDecimal remaining = amount.subtract(paid).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        LocalDate dueDate = LocalDate.parse(rs.getString("due_date"));
        ObligationStatus status = ObligationStatus.valueOf(rs.getString("status"));
        String endRaw = rs.getString("end_date");
        return new FinancialObligation(
                id,
                rs.getString("recurrence_group_id"),
                rs.getString("name"),
                ObligationCategory.valueOf(rs.getString("category")),
                rs.getString("description"),
                amount,
                rs.getInt("variable_amount") == 1,
                rs.getString("currency"),
                dueDate,
                BillingFrequency.valueOf(rs.getString("billing_frequency")),
                status,
                status.deriveEffective(dueDate, today),
                paid,
                remaining,
                rs.getString("payment_method"),
                rs.getString("provider"),
                rs.getString("notes"),
                LocalDate.parse(rs.getString("start_date")),
                endRaw != null && !endRaw.isBlank() ? LocalDate.parse(endRaw) : null,
                PersonalAdminModels.parseReminderDays(rs.getString("reminder_days_before")),
                rs.getInt("remind_if_overdue") == 1,
                fromIso(rs.getString("archived_at")),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at"))
        );
    }

    private PaymentRecord mapPayment(ResultSet rs, int rowNum) throws SQLException {
        return new PaymentRecord(
                rs.getString("id"),
                rs.getString("obligation_id"),
                PersonalAdminModels.parseDecimal(rs.getString("amount_paid")),
                rs.getString("currency"),
                LocalDate.parse(rs.getString("payment_date")),
                rs.getString("payment_method"),
                rs.getString("transaction_reference"),
                rs.getString("notes"),
                PaymentRecordStatus.valueOf(rs.getString("record_status")),
                rs.getString("corrects_payment_id"),
                rs.getString("idempotency_key"),
                Instant.parse(rs.getString("created_at"))
        );
    }

    private Subscription mapSubscription(ResultSet rs, Instant now) throws SQLException {
        BigDecimal amount = PersonalAdminModels.parseDecimal(rs.getString("amount"));
        BillingFrequency cycle = BillingFrequency.valueOf(rs.getString("billing_cycle"));
        SubscriptionStatus status = SubscriptionStatus.valueOf(rs.getString("status"));
        Instant lastReviewed = fromIso(rs.getString("last_reviewed_at"));
        Instant createdAt = Instant.parse(rs.getString("created_at"));
        Instant reviewAnchor = lastReviewed != null ? lastReviewed : createdAt;
        boolean forgotten = status == SubscriptionStatus.ACTIVE
                && ChronoUnit.DAYS.between(reviewAnchor, now) >= 90;

        BigDecimal estMonthly = status == SubscriptionStatus.ACTIVE
                ? amount.multiply(cycle.monthlyMultiplier()).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal estAnnual = status == SubscriptionStatus.ACTIVE
                ? amount.multiply(cycle.annualMultiplier()).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        return new Subscription(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("provider"),
                SubscriptionCategory.valueOf(rs.getString("category")),
                amount,
                rs.getString("currency"),
                cycle,
                LocalDate.parse(rs.getString("start_date")),
                LocalDate.parse(rs.getString("next_billing_date")),
                LocalDate.parse(rs.getString("renewal_date")),
                rs.getInt("auto_renewal") == 1,
                rs.getString("payment_method"),
                status,
                fromIso(rs.getString("cancelled_at")),
                fromIso(rs.getString("archived_at")),
                rs.getString("notes"),
                lastReviewed,
                forgotten,
                estMonthly,
                estAnnual,
                createdAt,
                Instant.parse(rs.getString("updated_at"))
        );
    }

    private static String toIso(Instant i) {
        return i != null ? i.toString() : null;
    }

    private static Instant fromIso(String s) {
        return s != null && !s.isBlank() ? Instant.parse(s) : null;
    }
}
