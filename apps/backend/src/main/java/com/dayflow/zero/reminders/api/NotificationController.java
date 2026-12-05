package com.dayflow.zero.reminders.api;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.reminders.application.ReminderService;
import com.dayflow.zero.reminders.domain.AppNotification;
import java.util.List;
import java.util.Locale;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final ReminderService reminderService;

    public NotificationController(ReminderService reminderService) {
        this.reminderService = reminderService;
    }

    @GetMapping
    public List<AppNotification> list(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "false") boolean includeDismissed,
            @RequestParam(defaultValue = "false") boolean pendingNativeOnly,
            @RequestParam(defaultValue = "100") int limit) {
        AppNotification.NotificationStatus st = null;
        if (status != null && !status.isBlank()) {
            try {
                st = AppNotification.NotificationStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Invalid notification status",
                        "Notification status '" + status + "' is not supported.");
            }
        }
        return reminderService.listNotifications(st, includeDismissed, pendingNativeOnly, limit);
    }

    @PostMapping("/{id}/read")
    public AppNotification markRead(@PathVariable String id) {
        return reminderService.markNotificationRead(id);
    }

    @PostMapping("/{id}/dismiss")
    public AppNotification dismiss(@PathVariable String id) {
        return reminderService.dismissNotification(id);
    }

    @PostMapping("/{id}/native-delivered")
    public ResponseEntity<Void> markNativeDelivered(@PathVariable String id) {
        reminderService.markNativeDelivered(id);
        return ResponseEntity.noContent().build();
    }
}
