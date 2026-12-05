package com.dayflow.zero.reminders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayflow.zero.calendar.domain.CalendarEvent;
import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.reminders.domain.Reminder;
import com.dayflow.zero.reminders.domain.ReminderStatus;
import com.dayflow.zero.tasks.domain.RecurrenceFrequency;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;

class CalendarAndReminderUnitTest {

    @Test
    void shouldValidateCalendarEventRangeAndDuration() {
        Instant s = Instant.parse("2026-07-01T10:00:00Z");
        Instant e = Instant.parse("2026-07-01T11:00:00Z");
        CalendarEvent.validateRange(s, e, false);
        CalendarEvent.validateRange(s, s, true);

        assertThatThrownBy(() -> CalendarEvent.validateRange(e, s, false))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> CalendarEvent.validateRange(s, s, false))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> CalendarEvent.validateTimezone("Not/A_Zone"))
                .isInstanceOf(DomainValidationException.class);
    }

    @Test
    void shouldHandleMonthEndLeapYearAndDstWallClockRecurrence() {
        // Non-leap year: Jan 31 -> Feb 28
        Instant jan31 = Instant.parse("2026-01-31T09:00:00Z");
        Instant feb28 = Reminder.computeNextOccurrence(jan31, RecurrenceFrequency.MONTHLY, 1, "UTC");
        assertThat(feb28).isEqualTo(Instant.parse("2026-02-28T09:00:00Z"));

        // Leap year: Jan 31, 2028 -> Feb 29, 2028
        Instant jan31Leap = Instant.parse("2028-01-31T09:00:00Z");
        Instant feb29Leap = Reminder.computeNextOccurrence(jan31Leap, RecurrenceFrequency.MONTHLY, 1, "UTC");
        assertThat(feb29Leap).isEqualTo(Instant.parse("2028-02-29T09:00:00Z"));

        // DST spring-forward in America/New_York (2026-03-08): 09:00 EST -> 09:00 EDT next day
        ZoneId ny = ZoneId.of("America/New_York");
        Instant beforeDst = ZonedDateTime.of(2026, 3, 7, 9, 0, 0, 0, ny).toInstant();
        Instant afterDst = Reminder.computeNextOccurrence(beforeDst, RecurrenceFrequency.DAILY, 1, "America/New_York");
        ZonedDateTime afterZdt = afterDst.atZone(ny);
        assertThat(afterZdt.getHour()).isEqualTo(9);
        assertThat(afterZdt.getMinute()).isEqualTo(0);
        assertThat(afterDst).isAfter(beforeDst);
    }

    @Test
    void shouldDeriveDueStatusForScheduledAndSnoozedReminders() {
        Instant now = Instant.parse("2026-06-10T12:00:00Z");
        assertThat(ReminderStatus.SCHEDULED.deriveEffective(now.minusSeconds(10), null, now))
                .isEqualTo(ReminderStatus.EffectiveStatus.DUE);
        assertThat(ReminderStatus.SCHEDULED.deriveEffective(now.plusSeconds(60), null, now))
                .isEqualTo(ReminderStatus.EffectiveStatus.SCHEDULED);
        assertThat(ReminderStatus.SNOOZED.deriveEffective(now.minusSeconds(300), now.minusSeconds(1), now))
                .isEqualTo(ReminderStatus.EffectiveStatus.DUE);
        assertThat(ReminderStatus.SNOOZED.deriveEffective(now.minusSeconds(300), now.plusSeconds(300), now))
                .isEqualTo(ReminderStatus.EffectiveStatus.SNOOZED);
    }
}
