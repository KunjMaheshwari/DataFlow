package com.dayflow.zero.tasks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayflow.zero.commitments.domain.Commitment;
import com.dayflow.zero.commitments.domain.CommitmentStatus;
import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.tasks.domain.RecurrenceFrequency;
import com.dayflow.zero.tasks.domain.TaskStatus;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TasksAndCommitmentsDomainUnitTest {

    @Test
    void shouldHandleMonthEndAndLeapYearRecurrenceDeterministically() {
        // Jan 31, 2024 (leap year) + 1 month -> Feb 29, 2024
        Instant jan31Leap = Instant.parse("2024-01-31T09:00:00Z");
        Instant febLeap = RecurrenceFrequency.MONTHLY.nextOccurrence(jan31Leap, 1, "UTC");
        assertThat(febLeap).isEqualTo(Instant.parse("2024-02-29T09:00:00Z"));

        // Jan 31, 2025 (non-leap year) + 1 month -> Feb 28, 2025
        Instant jan31NonLeap = Instant.parse("2025-01-31T09:00:00Z");
        Instant febNonLeap = RecurrenceFrequency.MONTHLY.nextOccurrence(jan31NonLeap, 1, "UTC");
        assertThat(febNonLeap).isEqualTo(Instant.parse("2025-02-28T09:00:00Z"));

        // Feb 29, 2024 + 1 year -> Feb 28, 2025
        Instant nextYear = RecurrenceFrequency.YEARLY.nextOccurrence(febLeap, 1, "UTC");
        assertThat(nextYear).isEqualTo(Instant.parse("2025-02-28T09:00:00Z"));

        // Daily interval
        Instant nextDay = RecurrenceFrequency.DAILY.nextOccurrence(jan31NonLeap, 3, "Asia/Kolkata");
        assertThat(nextDay).isEqualTo(Instant.parse("2025-02-03T09:00:00Z"));
    }

    @Test
    void shouldEnforceTaskStatusTransitions() {
        assertThat(TaskStatus.TODO.canTransitionTo(TaskStatus.IN_PROGRESS)).isTrue();
        assertThat(TaskStatus.IN_PROGRESS.canTransitionTo(TaskStatus.COMPLETED)).isTrue();
        assertThat(TaskStatus.COMPLETED.canTransitionTo(TaskStatus.TODO)).isTrue();
        assertThat(TaskStatus.COMPLETED.canTransitionTo(TaskStatus.BLOCKED)).isFalse();
        assertThat(TaskStatus.BLOCKED.canTransitionTo(TaskStatus.COMPLETED)).isFalse();
    }

    @Test
    void shouldDeriveCommitmentOverdueAndDueStatusesAndValidateCurrency() {
        Instant now = Instant.parse("2026-12-05T12:00:00Z");
        assertThat(CommitmentStatus.UPCOMING.deriveEffective(Instant.parse("2026-12-04T12:00:00Z"), now))
                .isEqualTo(CommitmentStatus.EffectiveStatus.OVERDUE);
        assertThat(CommitmentStatus.UPCOMING.deriveEffective(Instant.parse("2026-12-06T06:00:00Z"), now))
                .isEqualTo(CommitmentStatus.EffectiveStatus.DUE);
        assertThat(CommitmentStatus.UPCOMING.deriveEffective(Instant.parse("2026-12-10T12:00:00Z"), now))
                .isEqualTo(CommitmentStatus.EffectiveStatus.UPCOMING);
        assertThat(CommitmentStatus.COMPLETED.deriveEffective(Instant.parse("2026-12-01T12:00:00Z"), now))
                .isEqualTo(CommitmentStatus.EffectiveStatus.COMPLETED);

        assertThat(Commitment.validateCurrency(BigDecimal.valueOf(50), "inr")).isEqualTo("INR");
        assertThatThrownBy(() -> Commitment.validateCurrency(BigDecimal.valueOf(-1), "USD"))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> Commitment.validateCurrency(BigDecimal.TEN, "INVALID"))
                .isInstanceOf(DomainValidationException.class);
    }
}
