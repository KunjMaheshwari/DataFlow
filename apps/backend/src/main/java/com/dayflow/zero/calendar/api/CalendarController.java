package com.dayflow.zero.calendar.api;

import com.dayflow.zero.calendar.application.CalendarService;
import com.dayflow.zero.calendar.domain.CalendarEvent;
import com.dayflow.zero.calendar.domain.CalendarEventCategory;
import com.dayflow.zero.common.DomainValidationException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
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
@RequestMapping("/api/v1/calendar")
public class CalendarController {

    private final CalendarService calendarService;

    public CalendarController(CalendarService calendarService) {
        this.calendarService = calendarService;
    }

    @GetMapping
    public CalendarService.UnifiedCalendarResponse getUnifiedCalendar(
            @RequestParam String from,
            @RequestParam String to,
            @RequestParam(defaultValue = "UTC") String timezone,
            @RequestParam(required = false) List<String> category,
            @RequestParam(required = false) String priority,
            @RequestParam(defaultValue = "true") boolean includeCompleted,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "500") int limit) {
        Instant fromInstant = parseInstant(from, "from");
        Instant toInstant = parseInstant(to, "to");
        Set<CalendarEventCategory> cats = new LinkedHashSet<>();
        if (category != null) {
            for (String c : category) {
                if (c != null && !c.isBlank()) {
                    cats.add(CalendarEventCategory.parse(c));
                }
            }
        }
        return calendarService.getUnifiedCalendar(
                fromInstant, toInstant, timezone, cats, priority, includeCompleted, q, limit);
    }

    @GetMapping("/events")
    public List<CalendarEvent> listEvents(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "200") int limit) {
        Instant fromInstant = from != null && !from.isBlank() ? parseInstant(from, "from") : null;
        Instant toInstant = to != null && !to.isBlank() ? parseInstant(to, "to") : null;
        return calendarService.listEvents(fromInstant, toInstant, limit);
    }

    @GetMapping("/events/{id}")
    public CalendarEvent getEvent(@PathVariable String id) {
        return calendarService.getEvent(id);
    }

    @PostMapping("/events")
    public ResponseEntity<CalendarEvent> createEvent(@RequestBody EventPayload req) {
        if (req == null) {
            throw new DomainValidationException("Empty request", "Calendar event payload is required.");
        }
        CalendarEvent created = calendarService.createEvent(new CalendarService.CreateEventCommand(
                req.title(),
                req.description(),
                parseInstant(req.startsAt(), "startsAt"),
                parseInstant(req.endsAt(), "endsAt"),
                Boolean.TRUE.equals(req.allDay()),
                req.timezone(),
                req.location(),
                req.category(),
                req.color()
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/events/{id}")
    public CalendarEvent updateEvent(@PathVariable String id, @RequestBody EventPayload req) {
        if (req == null) {
            throw new DomainValidationException("Empty request", "Update payload is required.");
        }
        return calendarService.updateEvent(id, new CalendarService.UpdateEventCommand(
                req.title(),
                req.description(),
                req.startsAt() != null ? parseInstant(req.startsAt(), "startsAt") : null,
                req.endsAt() != null ? parseInstant(req.endsAt(), "endsAt") : null,
                req.allDay(),
                req.timezone(),
                req.location(),
                req.category(),
                req.color()
        ));
    }

    @DeleteMapping("/events/{id}")
    public ResponseEntity<Void> deleteEvent(@PathVariable String id) {
        calendarService.deleteEvent(id);
        return ResponseEntity.noContent().build();
    }

    public record EventPayload(
            String title,
            String description,
            String startsAt,
            String endsAt,
            Boolean allDay,
            String timezone,
            String location,
            String category,
            String color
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
