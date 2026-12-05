package com.dayflow.zero.reminders.api;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.reminders.application.ReminderScheduler;
import com.dayflow.zero.reminders.application.ReminderService;
import com.dayflow.zero.reminders.domain.DeliveryChannel;
import com.dayflow.zero.reminders.domain.Reminder;
import com.dayflow.zero.reminders.domain.ReminderDiagnostics;
import com.dayflow.zero.reminders.domain.ReminderSourceType;
import com.dayflow.zero.reminders.domain.ReminderStatus;
import com.dayflow.zero.reminders.domain.ScheduleKind;
import com.dayflow.zero.tasks.domain.RecurrenceFrequency;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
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
@RequestMapping("/api/v1/reminders")
public class ReminderController {

    private final ReminderService reminderService;
    private final ReminderScheduler reminderScheduler;

    public ReminderController(ReminderService reminderService, ReminderScheduler reminderScheduler) {
        this.reminderService = reminderService;
        this.reminderScheduler = reminderScheduler;
    }

    @PostMapping
    public ResponseEntity<Reminder> create(@RequestBody CreateReminderPayload req) {
        if (req == null) {
            throw new DomainValidationException("Empty request", "Reminder payload is required.");
        }
        Reminder created = reminderService.create(new ReminderService.CreateReminderCommand(
                req.title(),
                req.message(),
                ReminderSourceType.parse(req.sourceType()),
                req.sourceEntityId(),
                parseInstant(req.scheduledAt(), "scheduledAt"),
                req.timezone(),
                ScheduleKind.parse(req.scheduleKind()),
                DeliveryChannel.parse(req.deliveryChannel()),
                req.repeatFrequency() != null && !req.repeatFrequency().isBlank()
                        ? RecurrenceFrequency.parse(req.repeatFrequency()) : null,
                req.repeatInterval()
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    public List<Reminder> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String sourceType,
            @RequestParam(required = false) String sourceEntityId,
            @RequestParam(defaultValue = "false") boolean includeTerminal,
            @RequestParam(defaultValue = "100") int limit) {
        ReminderStatus st = status != null && !status.isBlank() ? ReminderStatus.parse(status) : null;
        ReminderSourceType src = sourceType != null && !sourceType.isBlank()
                ? ReminderSourceType.parse(sourceType) : null;
        return reminderService.list(st, src, sourceEntityId, includeTerminal, limit);
    }

    @GetMapping("/diagnostics")
    public ReminderDiagnostics diagnostics() {
        return reminderScheduler.getDiagnostics();
    }

    @PostMapping("/diagnostics/permission")
    public ReminderDiagnostics reportPermission(@RequestBody PermissionPayload req) {
        if (req == null) {
            throw new DomainValidationException("Empty request", "Permission payload is required.");
        }
        reminderService.reportNativePermission(
                Boolean.TRUE.equals(req.nativeAvailable()),
                req.permissionState());
        return reminderScheduler.getDiagnostics();
    }

    @PostMapping("/diagnostics/run-now")
    public RunNowResponse runNow() {
        int delivered = reminderScheduler.processDueReminders();
        return new RunNowResponse(delivered, reminderScheduler.getDiagnostics());
    }

    @GetMapping("/{id}")
    public Reminder getById(@PathVariable String id) {
        return reminderService.getById(id);
    }

    @PatchMapping("/{id}")
    public Reminder update(@PathVariable String id, @RequestBody UpdateReminderPayload req) {
        if (req == null) {
            throw new DomainValidationException("Empty request", "Update payload is required.");
        }
        return reminderService.update(id, new ReminderService.UpdateReminderCommand(
                req.title(),
                req.message(),
                req.scheduledAt() != null ? parseInstant(req.scheduledAt(), "scheduledAt") : null,
                req.timezone(),
                req.scheduleKind() != null ? ScheduleKind.parse(req.scheduleKind()) : null,
                req.deliveryChannel() != null ? DeliveryChannel.parse(req.deliveryChannel()) : null,
                req.repeatFrequency() != null && !req.repeatFrequency().isBlank()
                        ? RecurrenceFrequency.parse(req.repeatFrequency()) : null,
                req.repeatInterval(),
                req.repeatActive()
        ));
    }

    @PostMapping("/{id}/snooze")
    public Reminder snooze(@PathVariable String id, @RequestBody SnoozePayload req) {
        if (req == null) {
            throw new DomainValidationException("Empty request", "Snooze payload is required.");
        }
        Instant until = req.snoozeUntil() != null && !req.snoozeUntil().isBlank()
                ? parseInstant(req.snoozeUntil(), "snoozeUntil") : null;
        return reminderService.snooze(id, until, req.snoozeMinutes());
    }

    @PostMapping("/{id}/dismiss")
    public Reminder dismiss(@PathVariable String id) {
        return reminderService.dismiss(id);
    }

    @PostMapping("/{id}/cancel")
    public Reminder cancel(@PathVariable String id) {
        return reminderService.cancel(id);
    }

    public record CreateReminderPayload(
            String title,
            String message,
            String sourceType,
            String sourceEntityId,
            String scheduledAt,
            String timezone,
            String scheduleKind,
            String deliveryChannel,
            String repeatFrequency,
            Integer repeatInterval
    ) {}

    public record UpdateReminderPayload(
            String title,
            String message,
            String scheduledAt,
            String timezone,
            String scheduleKind,
            String deliveryChannel,
            String repeatFrequency,
            Integer repeatInterval,
            Boolean repeatActive
    ) {}

    public record SnoozePayload(
            String snoozeUntil,
            Integer snoozeMinutes
    ) {}

    public record PermissionPayload(
            Boolean nativeAvailable,
            String permissionState
    ) {}

    public record RunNowResponse(
            int deliveredCount,
            ReminderDiagnostics diagnostics
    ) {}

    private static Instant parseInstant(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            throw new DomainValidationException("Missing timestamp", "Field '" + field + "' is required.");
        }
        try {
            return Instant.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new DomainValidationException(
                    "Invalid timestamp",
                    "Field '" + field + "' must be a valid ISO-8601 UTC instant.");
        }
    }
}
