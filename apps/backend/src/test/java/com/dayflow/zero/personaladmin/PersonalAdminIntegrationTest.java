package com.dayflow.zero.personaladmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayflow.zero.common.DomainConflictException;
import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.personaladmin.application.PersonalAdminService;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.BillingFrequency;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.ObligationCategory;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.ObligationStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.PaymentRecordStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionCategory;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionStatus;
import com.dayflow.zero.reminders.application.ReminderService;
import com.dayflow.zero.reminders.domain.ReminderSourceType;
import com.dayflow.zero.reminders.domain.ReminderStatus;
import com.dayflow.zero.security.LocalSecurityFilter;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "dayflow.reminders.scheduler.enabled=false"
        }
)
@ActiveProfiles("test")
class PersonalAdminIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    static class MutableClock extends Clock {
        private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-09-01T08:00:00Z"));

        void set(Instant i) {
            now.set(i);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        MutableClock personalAdminClock() {
            return new MutableClock();
        }
    }

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-phase9-test-");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        registry.add("dayflow.data-dir", () -> TEMP_DATA_DIR.toAbsolutePath().toString());
    }

    @LocalServerPort int port;
    @Autowired MutableClock clock;
    @Autowired PersonalAdminService service;
    @Autowired ReminderService reminderService;

    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void resetClock() {
        clock.set(Instant.parse("2026-09-01T08:00:00Z"));
    }

    @Test
    void shouldCompleteFullRecurringBillPartialPaymentCorrectionAndCurrencyIsolationWorkflow() throws Exception {
        // 1. Create monthly USD electricity obligation
        var elec = service.createObligation(new PersonalAdminService.CreateObligationCommand(
                "Electricity Bill",
                ObligationCategory.UTILITIES,
                "Monthly power bill",
                new BigDecimal("120.55"),
                false,
                "USD",
                LocalDate.of(2026, 9, 15),
                BillingFrequency.MONTHLY,
                "Bank Transfer",
                "City Power",
                "",
                LocalDate.of(2026, 9, 1),
                null,
                List.of(7, 3, 1, 0),
                true
        ));

        // Also create an INR obligation to verify currencies are never silently mixed
        service.createObligation(new PersonalAdminService.CreateObligationCommand(
                "Fiber Internet",
                ObligationCategory.TELECOM,
                "",
                new BigDecimal("999.00"),
                false,
                "INR",
                LocalDate.of(2026, 8, 28), // overdue!
                BillingFrequency.MONTHLY,
                "UPI",
                "Airtel",
                "",
                LocalDate.of(2026, 8, 1),
                null,
                List.of(3, 1),
                true
        ));

        assertThat(service.listUpcomingObligations(30)).anyMatch(o -> o.id().equals(elec.id()));
        assertThat(service.listOverdueObligations()).hasSize(1);

        // Reminders created for electricity bill
        var initialRems = reminderService.list(null, ReminderSourceType.CUSTOM, "obligation:" + elec.id(), false, 20);
        assertThat(initialRems).hasSize(5); // 7d, 3d, 1d, 0d + overdue +1d

        // 2. Partial payment with idempotency key
        var part1 = service.recordPayment(elec.id(), new PersonalAdminService.RecordPaymentCommand(
                new BigDecimal("50.25"),
                LocalDate.of(2026, 9, 10),
                "Bank Transfer",
                "TX-001",
                "First installment",
                "idem-elec-1"
        ));
        assertThat(part1.updatedObligation().status()).isEqualTo(ObligationStatus.PARTIALLY_PAID);
        assertThat(part1.updatedObligation().totalPaid()).isEqualByComparingTo("50.25");
        assertThat(part1.updatedObligation().remainingBalance()).isEqualByComparingTo("70.30");
        assertThat(part1.nextRecurrenceObligation()).isNull();

        // Duplicate idempotency key rejected (409)
        assertThatThrownBy(() -> service.recordPayment(elec.id(), new PersonalAdminService.RecordPaymentCommand(
                new BigDecimal("50.25"), LocalDate.of(2026, 9, 10), "Bank Transfer", "TX-001", "", "idem-elec-1"
        ))).isInstanceOf(DomainConflictException.class);

        // 3. Final payment -> PAID + pending reminders cancelled + next monthly occurrence (2026-10-15) generated
        var part2 = service.recordPayment(elec.id(), new PersonalAdminService.RecordPaymentCommand(
                new BigDecimal("70.30"),
                LocalDate.of(2026, 9, 14),
                "Bank Transfer",
                "TX-002",
                "Final balance",
                "idem-elec-2"
        ));
        assertThat(part2.updatedObligation().status()).isEqualTo(ObligationStatus.PAID);
        assertThat(part2.updatedObligation().remainingBalance()).isEqualByComparingTo("0.00");
        assertThat(part2.nextRecurrenceObligation()).isNotNull();
        assertThat(part2.nextRecurrenceObligation().dueDate()).isEqualTo(LocalDate.of(2026, 10, 15));

        var details = service.getObligationDetails(elec.id());
        assertThat(details.payments()).hasSize(2);

        // Pending reminders for paid cycle cancelled
        var afterPaidRems = reminderService.list(null, ReminderSourceType.CUSTOM, "obligation:" + elec.id(), true, 20);
        assertThat(afterPaidRems).allMatch(r -> r.status() == ReminderStatus.CANCELLED);

        // 4. Auditable payment correction on a one-time obligation
        var oneTime = service.createObligation(new PersonalAdminService.CreateObligationCommand(
                "Annual Tax Fee", ObligationCategory.TAX, "", new BigDecimal("200.00"), false,
                "USD", LocalDate.of(2026, 9, 25), BillingFrequency.ONE_TIME, "", "", "",
                LocalDate.of(2026, 9, 1), null, List.of(1), false
        ));
        var wrongPay = service.recordPayment(oneTime.id(), new PersonalAdminService.RecordPaymentCommand(
                new BigDecimal("200.00"), LocalDate.of(2026, 9, 12), "Card", "", "Typo", null
        ));
        var corrected = service.correctPayment(wrongPay.payment().id(), new PersonalAdminService.CorrectPaymentCommand(
                new BigDecimal("150.00"), LocalDate.of(2026, 9, 12), "Card", "TX-CORR", "Adjusted amount"
        ));
        assertThat(corrected.obligation().status()).isEqualTo(ObligationStatus.PARTIALLY_PAID);
        assertThat(corrected.obligation().remainingBalance()).isEqualByComparingTo("50.00");
        assertThat(corrected.payments()).anyMatch(p -> p.recordStatus() == PaymentRecordStatus.REVERSED);
        assertThat(corrected.payments()).anyMatch(p -> p.recordStatus() == PaymentRecordStatus.CORRECTION);

        // 5. Financial overview keeps USD and INR strictly separated
        var overview = service.getFinancialOverview();
        assertThat(overview.totalsByCurrency()).containsKeys("USD", "INR");
        assertThat(overview.totalsByCurrency().get("INR").overdueAmount()).isEqualByComparingTo("999.00");

        // 6. Authenticated HTTP check
        HttpResponse<String> unauth = http.send(
                HttpRequest.newBuilder().uri(URI.create("http://127.0.0.1:" + port + "/api/v1/personal-admin/overview")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(unauth.statusCode()).isEqualTo(401);

        HttpResponse<String> authed = http.send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/personal-admin/overview"))
                        .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(authed.statusCode()).isEqualTo(200);
    }

    @Test
    void shouldManageSubscriptionRenewalsAndStopFutureRemindersOnCancellation() {
        var sub = service.createSubscription(new PersonalAdminService.CreateSubscriptionCommand(
                "iCloud+ 2TB",
                "Apple",
                SubscriptionCategory.CLOUD_STORAGE,
                new BigDecimal("9.99"),
                "USD",
                BillingFrequency.MONTHLY,
                LocalDate.of(2026, 8, 20),
                LocalDate.of(2026, 9, 20),
                LocalDate.of(2026, 9, 20),
                true,
                "Card",
                ""
        ));

        assertThat(sub.estimatedMonthlyAmount()).isEqualByComparingTo("9.99");
        assertThat(sub.estimatedAnnualAmount()).isEqualByComparingTo("119.88");
        assertThat(service.listUpcomingRenewals(30)).anyMatch(s -> s.id().equals(sub.id()));

        var subRemsBefore = reminderService.list(null, ReminderSourceType.CUSTOM, "subscription:" + sub.id(), false, 10);
        assertThat(subRemsBefore).hasSize(1);

        // Invalid ONE_TIME cycle rejected
        assertThatThrownBy(() -> service.createSubscription(new PersonalAdminService.CreateSubscriptionCommand(
                "Bad", "", SubscriptionCategory.OTHER, new BigDecimal("5.00"), "USD",
                BillingFrequency.ONE_TIME, null, null, null, true, "", ""
        ))).isInstanceOf(DomainValidationException.class);

        // Cancel -> stops renewals & cancels reminder
        var cancelled = service.cancelSubscription(sub.id());
        assertThat(cancelled.status()).isEqualTo(SubscriptionStatus.CANCELLED);
        assertThat(service.listUpcomingRenewals(30)).noneMatch(s -> s.id().equals(sub.id()));
        var subRemsAfter = reminderService.list(null, ReminderSourceType.CUSTOM, "subscription:" + sub.id(), true, 10);
        assertThat(subRemsAfter).allMatch(r -> r.status() == ReminderStatus.CANCELLED);
    }
}
