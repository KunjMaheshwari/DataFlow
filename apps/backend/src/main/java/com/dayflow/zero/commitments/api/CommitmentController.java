package com.dayflow.zero.commitments.api;

import com.dayflow.zero.commitments.application.CommitmentService;
import com.dayflow.zero.commitments.domain.Commitment;
import com.dayflow.zero.commitments.domain.Commitment.CommitmentOverview;
import com.dayflow.zero.commitments.domain.CommitmentStatus;
import com.dayflow.zero.commitments.domain.CommitmentType;
import com.dayflow.zero.common.pagination.Pagination;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.Instant;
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
@RequestMapping("/api/v1")
public class CommitmentController {

    private final CommitmentService commitmentService;

    public CommitmentController(CommitmentService commitmentService) {
        this.commitmentService = commitmentService;
    }

    @PostMapping("/commitments")
    public ResponseEntity<Commitment> create(@RequestBody JsonNode body) {
        Commitment created = commitmentService.create(parseCreate(body, null));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/commitments")
    public Pagination.PageResponse<Commitment> list(
            @RequestParam(defaultValue = "all") String view,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String priority,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(defaultValue = "dueAt") String sortBy,
            @RequestParam(defaultValue = "asc") String direction) {
        CommitmentType parsedType = (type != null && !type.isBlank()) ? CommitmentType.parse(type) : null;
        return commitmentService.list(
                view,
                parsedType,
                priority,
                q,
                parseInstant(fromDate),
                parseInstant(toDate),
                Pagination.PageRequest.of(page, size, sortBy, direction));
    }

    @GetMapping("/commitments/overview")
    public CommitmentOverview getOverview() {
        return commitmentService.getOverview();
    }

    @GetMapping("/commitments/{id}")
    public Commitment get(@PathVariable String id) {
        return commitmentService.getById(id);
    }

    @PatchMapping("/commitments/{id}")
    public Commitment update(@PathVariable String id, @RequestBody JsonNode body) {
        return commitmentService.update(id, parseUpdate(body));
    }

    @PostMapping("/commitments/{id}/complete")
    public Commitment complete(@PathVariable String id) {
        return commitmentService.complete(id);
    }

    @PostMapping("/commitments/{id}/reopen")
    public Commitment reopen(@PathVariable String id) {
        return commitmentService.reopen(id);
    }

    @PostMapping("/commitments/{id}/archive")
    public Commitment archive(@PathVariable String id) {
        return commitmentService.archive(id);
    }

    @PostMapping("/commitments/{id}/restore")
    public Commitment restore(@PathVariable String id) {
        return commitmentService.restore(id);
    }

    @DeleteMapping("/commitments/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        commitmentService.delete(id);
        return ResponseEntity.noContent().build();
    }

    /* Explicit Smart Inbox -> Commitment (+ optional Task) conversion */
    @PostMapping("/inbox/{inboxItemId}/convert/commitment")
    public ResponseEntity<Commitment> convertInboxToCommitment(
            @PathVariable String inboxItemId,
            @RequestBody JsonNode body) {
        Commitment created = commitmentService.convertInboxItemToCommitment(
                inboxItemId, parseCreate(body, inboxItemId));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    private static CommitmentService.CreateCommitmentCommand parseCreate(JsonNode b, String inboxId) {
        return new CommitmentService.CreateCommitmentCommand(
                textOrNull(b, "title"),
                textOrNull(b, "description"),
                CommitmentType.parse(textOrNull(b, "commitmentType")),
                textOrNull(b, "priority"),
                decimalOrNull(b, "amount"),
                textOrNull(b, "currency"),
                parseInstant(textOrNull(b, "dueAt")),
                parseInstant(textOrNull(b, "startsAt")),
                parseInstant(textOrNull(b, "endsAt")),
                inboxId != null ? inboxId : textOrNull(b, "sourceInboxItemId"),
                textOrNull(b, "associatedTaskId"),
                textOrNull(b, "notes"),
                b.has("createAssociatedTask") && b.get("createAssociatedTask").asBoolean(false),
                textOrNull(b, "associatedTaskTitle")
        );
    }

    private static CommitmentService.UpdateCommitmentCommand parseUpdate(JsonNode b) {
        return new CommitmentService.UpdateCommitmentCommand(
                textOrNull(b, "title"),
                textOrNull(b, "description"),
                b.has("commitmentType") && !b.get("commitmentType").isNull()
                        ? CommitmentType.parse(b.get("commitmentType").asText())
                        : null,
                b.has("status") && !b.get("status").isNull()
                        ? CommitmentStatus.parse(b.get("status").asText())
                        : null,
                textOrNull(b, "priority"),
                b.has("amount"),
                decimalOrNull(b, "amount"),
                textOrNull(b, "currency"),
                b.has("dueAt"),
                parseInstant(textOrNull(b, "dueAt")),
                b.has("startsAt"),
                parseInstant(textOrNull(b, "startsAt")),
                b.has("endsAt"),
                parseInstant(textOrNull(b, "endsAt")),
                b.has("associatedTaskId"),
                textOrNull(b, "associatedTaskId"),
                textOrNull(b, "notes")
        );
    }

    private static String textOrNull(JsonNode b, String f) {
        return b.has(f) && !b.get(f).isNull() ? b.get(f).asText() : null;
    }

    private static BigDecimal decimalOrNull(JsonNode b, String f) {
        return b.has(f) && b.get(f).isNumber() ? b.get(f).decimalValue() : null;
    }

    private static Instant parseInstant(String s) {
        return (s != null && !s.isBlank()) ? Instant.parse(s) : null;
    }
}
