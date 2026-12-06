package com.dayflow.zero.automation.api;

import com.dayflow.zero.automation.application.AutomationService;
import com.dayflow.zero.automation.application.AutomationService.SaveRuleCommand;
import com.dayflow.zero.automation.domain.AutomationModels.AutomationExecution;
import com.dayflow.zero.automation.domain.AutomationModels.AutomationMetadata;
import com.dayflow.zero.automation.domain.AutomationModels.AutomationRule;
import com.dayflow.zero.common.pagination.Pagination;
import java.util.List;
import java.util.Map;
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
@RequestMapping("/api/v1/automations")
public class AutomationController {

    public record ToggleBody(boolean enabled) {}

    public record TestRuleBody(
            String entityType,
            String entityId,
            Map<String, Object> sampleAttributes,
            Boolean dryRun
    ) {}

    private final AutomationService service;

    public AutomationController(AutomationService service) {
        this.service = service;
    }

    @GetMapping("/metadata")
    public AutomationMetadata metadata() {
        return service.getMetadata();
    }

    @GetMapping("/rules")
    public List<AutomationRule> listRules() {
        return service.listRules();
    }

    @PostMapping("/rules")
    public ResponseEntity<AutomationRule> createRule(@RequestBody SaveRuleCommand body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createRule(body));
    }

    @GetMapping("/rules/{id}")
    public AutomationRule getRule(@PathVariable String id) {
        return service.getRule(id);
    }

    @PatchMapping("/rules/{id}")
    public AutomationRule updateRule(@PathVariable String id, @RequestBody SaveRuleCommand body) {
        return service.updateRule(id, body);
    }

    @PostMapping("/rules/{id}/toggle")
    public AutomationRule toggleRule(@PathVariable String id, @RequestBody ToggleBody body) {
        return service.toggleRule(id, body.enabled());
    }

    @DeleteMapping("/rules/{id}")
    public ResponseEntity<Void> deleteRule(@PathVariable String id) {
        service.deleteRule(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/rules/{id}/test")
    public AutomationExecution testRule(
            @PathVariable String id,
            @RequestBody(required = false) TestRuleBody body) {
        return service.testRule(
                id,
                body != null ? body.entityType() : "MANUAL",
                body != null ? body.entityId() : "",
                body != null ? body.sampleAttributes() : Map.of(),
                body != null && Boolean.TRUE.equals(body.dryRun()));
    }

    @GetMapping("/executions")
    public Pagination.PageResponse<AutomationExecution> listExecutions(
            @RequestParam(required = false) String ruleId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.listExecutions(ruleId, status, Pagination.PageRequest.of(page, size, null, "desc"));
    }

    @PostMapping("/executions/{id}/approve")
    public AutomationExecution approveExecution(@PathVariable String id) {
        return service.approveExecution(id);
    }

    @PostMapping("/executions/{id}/reject")
    public AutomationExecution rejectExecution(@PathVariable String id) {
        return service.rejectExecution(id);
    }
}
