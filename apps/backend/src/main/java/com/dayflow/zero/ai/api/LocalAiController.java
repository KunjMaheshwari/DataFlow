package com.dayflow.zero.ai.api;

import com.dayflow.zero.ai.application.LocalAiService;
import com.dayflow.zero.ai.domain.AiModels.AiConnectionTestResponse;
import com.dayflow.zero.ai.domain.AiModels.AiStatusResponse;
import com.dayflow.zero.ai.domain.AiModels.CancelResponse;
import com.dayflow.zero.ai.domain.AiModels.DocumentAssistResponse;
import com.dayflow.zero.ai.domain.AiModels.InboxAssistResponse;
import com.dayflow.zero.ai.domain.AiModels.NaturalLanguageAskResponse;
import com.dayflow.zero.ai.domain.AiModels.PlanningAssistResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ai")
public class LocalAiController {

    public record ConnectionTestBody(String ollamaEndpoint, String model) {}

    public record DocumentAssistBody(String mode, String question, String requestId) {}

    public record AskWorkspaceBody(String question, String timezone, String requestId) {}

    public record PlanBody(String timezone, String requestId) {}

    private final LocalAiService service;

    public LocalAiController(LocalAiService service) {
        this.service = service;
    }

    @GetMapping("/status")
    public AiStatusResponse status() {
        return service.getStatus();
    }

    @PostMapping("/test-connection")
    public AiConnectionTestResponse testConnection(@RequestBody(required = false) ConnectionTestBody body) {
        return service.testConnection(
                body != null ? body.ollamaEndpoint() : null,
                body != null ? body.model() : null);
    }

    @PostMapping("/cancel/{requestId}")
    public CancelResponse cancel(@PathVariable String requestId) {
        return service.cancelRequest(requestId);
    }

    @PostMapping("/inbox/{itemId}/assist")
    public InboxAssistResponse assistInbox(
            @PathVariable String itemId,
            @RequestParam(required = false) String requestId) {
        return service.assistInboxItem(itemId, requestId);
    }

    @PostMapping("/documents/{documentId}/assist")
    public DocumentAssistResponse assistDocument(
            @PathVariable String documentId,
            @RequestBody(required = false) DocumentAssistBody body) {
        return service.assistDocument(
                documentId,
                body != null ? body.mode() : "summarize",
                body != null ? body.question() : null,
                body != null ? body.requestId() : null);
    }

    @PostMapping("/ask")
    public NaturalLanguageAskResponse askWorkspace(@RequestBody AskWorkspaceBody body) {
        return service.askWorkspace(
                body != null ? body.question() : null,
                body != null ? body.timezone() : null,
                body != null ? body.requestId() : null);
    }

    @PostMapping("/plan")
    public PlanningAssistResponse suggestPlan(@RequestBody(required = false) PlanBody body) {
        return service.suggestPlan(
                body != null ? body.timezone() : null,
                body != null ? body.requestId() : null);
    }
}
