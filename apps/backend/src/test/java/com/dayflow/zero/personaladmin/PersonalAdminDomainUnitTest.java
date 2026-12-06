package com.dayflow.zero.personaladmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.personaladmin.application.PersonalAdminService;
import com.dayflow.zero.personaladmin.domain.BillingFrequency;
import com.dayflow.zero.personaladmin.domain.CurrencyRules;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.AdminSubscription;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.BillEffectiveStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.BillStoredStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.CurrencyCostSummary;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.ExpiryEffectiveStatus;
import com.dayflow.zero.personaladmin.domain.PersonalAdminModels.SubscriptionStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class PersonalAdminDomainUnitTest {

    @Test
    void shouldHandleMonthEndClampingLeapYearsAndCustomIntervals() {
        assertThat(BillingFrequency.MONTHLY.nextDate(LocalDate.of(2026, 1, 31), null, "UTC"))
                .isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(BillingFrequency.MONTHLY.nextDate(LocalDate.of(2024, 1, 31), null, "UTC"))
                .isEqualTo(LocalDate.of(2024, 2, 29));
        assertThat(BillingFrequency.YEARLY.nextDate(LocalDate.of(2024, 2, 29), null, "Asia/Kolkata"))
                .isEqualTo(LocalDate.of(2025, 2, 28));
        assertThat(BillingFrequency.QUARTERLY.nextDate(LocalDate.of(2026, 11, 30), null, "UTC"))
                .isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(BillingFrequency.HALF_YEARLY.nextDate(LocalDate.of(2026, 8, 31), null, "UTC"))
                .isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(BillingFrequency.CUSTOM.nextDate(LocalDate.of(2026, 1, 1), 400, "UTC"))
                .isEqualTo(LocalDate.of(2027, 2, 5));

        assertThatThrownBy(() -> BillingFrequency.CUSTOM.validateCustomInterval(0))
                .isInstanceOf(DomainValidationException.class);
    }

    @Test
    void shouldComputeExactIntegerMinorMonthlyAndAnnualEquivalents() {
        // Monthly: 10000 minor units -> 10000/mo, 120000/yr
        assertThat(BillingFrequency.MONTHLY.monthlyEquivalentMinor(10_000, null)).isEqualTo(10_000);
        assertThat(BillingFrequency.MONTHLY.annualEquivalentMinor(10_000, null)).isEqualTo(120_000);

        // Quarterly: 10000 / 3 = 3333 (HALF_UP)
        assertThat(BillingFrequency.QUARTERLY.monthlyEquivalentMinor(10_000, null)).isEqualTo(3_333);
        assertThat(BillingFrequency.QUARTERLY.annualEquivalentMinor(10_000, null)).isEqualTo(40_000);

        // Half-yearly: 10000 / 6 = 1667 (HALF_UP)
        assertThat(BillingFrequency.HALF_YEARLY.monthlyEquivalentMinor(10_000, null)).isEqualTo(1_667);
        assertThat(BillingFrequency.HALF_YEARLY.annualEquivalentMinor(10_000, null)).isEqualTo(20_000);

        // Yearly: 12000 / 12 = 1000
        assertThat(BillingFrequency.YEARLY.monthlyEquivalentMinor(12_000, null)).isEqualTo(1_000);
        assertThat(BillingFrequency.YEARLY.annualEquivalentMinor(12_000, null)).isEqualTo(12_000);

        // Weekly: (1000 * 52) / 12 = 4333
        assertThat(BillingFrequency.WEEKLY.monthlyEquivalentMinor(1_000, null)).isEqualTo(4_333);
        assertThat(BillingFrequency.WEEKLY.annualEquivalentMinor(1_000, null)).isEqualTo(52_000);

        // Custom 30 days: (3000 * 365) / (30 * 12) = 3042
        assertThat(BillingFrequency.CUSTOM.monthlyEquivalentMinor(3_000, 30)).isEqualTo(3_042);
        assertThat(BillingFrequency.CUSTOM.annualEquivalentMinor(3_000, 30)).isEqualTo(36_500);

        assertThatThrownBy(() -> BillingFrequency.MONTHLY.monthlyEquivalentMinor(-1, null))
                .isInstanceOf(DomainValidationException.class);
    }

    @Test
    void shouldValidateCurrenciesAndKeepMultiCurrencySummariesSeparate() {
        assertThat(CurrencyRules.validateRequiredCurrency("inr", "USD")).isEqualTo("INR");
        assertThat(CurrencyRules.minorUnitDigits("INR")).isEqualTo(2);
        assertThat(CurrencyRules.minorUnitDigits("USD")).isEqualTo(2);
        assertThat(CurrencyRules.minorUnitDigits("JPY")).isEqualTo(0);
        assertThat(CurrencyRules.minorUnitDigits("KWD")).isEqualTo(3);
        assertThat(CurrencyRules.toMajorUnits(12550, "INR")).isEqualByComparingTo(new BigDecimal("125.50"));
        assertThat(CurrencyRules.inferDefaultCurrency("Asia/Kolkata", "en")).isEqualTo("INR");

        assertThatThrownBy(() -> CurrencyRules.validateRequiredCurrency("ZZZ", "USD"))
                .isInstanceOf(DomainValidationException.class);

        Instant now = Instant.parse("2026-12-05T10:00:00Z");
        List<AdminSubscription> subs = List.of(
                new AdminSubscription("1", "Cloud", "AWS", "CLOUD", 50000, "INR",
                        BillingFrequency.MONTHLY, null, 50000, 600000,
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 15), null, true,
                        SubscriptionStatus.ACTIVE, false, 10L, "", "", null, null, null, now, now),
                new AdminSubscription("2", "IDE", "JetBrains", "SOFTWARE", 2000, "USD",
                        BillingFrequency.MONTHLY, null, 2000, 24000,
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 15), null, true,
                        SubscriptionStatus.ACTIVE, false, 10L, "", "", null, null, null, now, now)
        );
        List<CurrencyCostSummary> summaries = PersonalAdminService.computeCurrencySummaries(subs);
        assertThat(summaries).hasSize(2);
        assertThat(summaries.get(0).currency()).isEqualTo("INR");
        assertThat(summaries.get(0).monthlyEquivalentMinor()).isEqualTo(50000);
        assertThat(summaries.get(1).currency()).isEqualTo("USD");
        assertThat(summaries.get(1).monthlyEquivalentMinor()).isEqualTo(2000);
    }

    @Test
    void shouldDeriveBillAndExpiryStatusesAndMaskSensitiveIds() {
        LocalDate today = LocalDate.of(2026, 12, 5);
        assertThat(PersonalAdminModels.deriveBillStatus(BillStoredStatus.UPCOMING, LocalDate.of(2026, 12, 4), today))
                .isEqualTo(BillEffectiveStatus.OVERDUE);
        assertThat(PersonalAdminModels.deriveBillStatus(BillStoredStatus.UPCOMING, LocalDate.of(2026, 12, 7), today))
                .isEqualTo(BillEffectiveStatus.DUE);
        assertThat(PersonalAdminModels.deriveBillStatus(BillStoredStatus.UPCOMING, LocalDate.of(2026, 12, 20), today))
                .isEqualTo(BillEffectiveStatus.UPCOMING);
        assertThat(PersonalAdminModels.deriveBillStatus(BillStoredStatus.PAID, LocalDate.of(2026, 12, 1), today))
                .isEqualTo(BillEffectiveStatus.PAID);

        assertThat(PersonalAdminModels.deriveExpiryStatus(LocalDate.of(2026, 12, 1), today, false))
                .isEqualTo(ExpiryEffectiveStatus.EXPIRED);
        assertThat(PersonalAdminModels.deriveExpiryStatus(LocalDate.of(2026, 12, 20), today, false))
                .isEqualTo(ExpiryEffectiveStatus.EXPIRING_SOON);
        assertThat(PersonalAdminModels.deriveExpiryStatus(LocalDate.of(2027, 6, 1), today, false))
                .isEqualTo(ExpiryEffectiveStatus.ACTIVE);

        assertThat(PersonalAdminModels.maskSensitiveIdentifier("POL-99887766")).isEqualTo("****7766");
        assertThat(PersonalAdminModels.maskSensitiveIdentifier("1234")).isEqualTo("****");
    }
}
