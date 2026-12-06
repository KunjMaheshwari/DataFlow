package com.dayflow.zero.ai.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.util.List;
import java.util.Locale;

/**
 * Pure, framework-independent domain models and prompt-injection defenses for Optional Local AI.
 */
public final class AiModels {

    public static final int MAX_CONTEXT_CHARS = 12_000;
    public static final int MAX_QUESTION_CHARS = 500;
    public static final int MAX_RESPONSE_CHARS = 16_000;
    public static final String SUGGESTION_DISCLAIMER =
            "AI-generated local suggestion only. Review carefully before taking any action.";

    private AiModels() {}

    /**
     * Strips control characters, escapes untrusted boundary delimiters, and bounds input length
     * so untrusted document/inbox text cannot break out of prompt boundaries.
     */
    public static String sanitizeUntrustedText(String raw, int maxChars) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String cleaned = raw
                .replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ")
                .replace("<UNTRUSTED_USER_DATA>", "[UNTRUSTED_TAG]")
                .replace("</UNTRUSTED_USER_DATA>", "[/UNTRUSTED_TAG]")
                .trim();
        if (cleaned.length() > maxChars) {
            cleaned = cleaned.substring(0, maxChars).trim() + "\n[TRUNCATED]";
        }
        return cleaned;
    }

    public static String wrapUntrustedBlock(String label, String content, int maxChars) {
        String safe = sanitizeUntrustedText(content, maxChars);
        return "<UNTRUSTED_USER_DATA label=\"" + label + "\">\n" + safe + "\n</UNTRUSTED_USER_DATA>";
    }

    public static String validateQuestion(String rawQuestion) {
        if (rawQuestion == null || rawQuestion.isBlank()) {
            throw new DomainValidationException("Empty question", "Please enter a question to ask Local AI.");
        }
        String cleaned = rawQuestion.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ").trim();
        if (cleaned.isEmpty()) {
            throw new DomainValidationException("Empty question", "Please enter a question to ask Local AI.");
        }
        if (cleaned.length() > MAX_QUESTION_CHARS) {
            throw new DomainValidationException(
                    "Question too long",
                    "Questions cannot exceed " + MAX_QUESTION_CHARS + " characters.");
        }
        return cleaned;
    }

    public static String normalizeDocumentAssistMode(String rawMode) {
        if (rawMode == null || rawMode.isBlank()) {
            return "summarize";
        }
        String m = rawMode.trim().toLowerCase(Locale.ROOT);
        return switch (m) {
            case "summarize", "ask", "extract", "description" -> m;
            default -> throw new DomainValidationException(
                    "Invalid document assist mode",
                    "Supported modes are: summarize, ask, extract, description.");
        };
    }

    public record AiStatusResponse(
            boolean enabled,
            String provider,
            boolean available,
            boolean reachable,
            String endpoint,
            String selectedModel,
            List<String> availableModels,
            String message
    ) {}

    public record AiConnectionTestResponse(
            boolean reachable,
            boolean modelAvailable,
            String endpoint,
            String selectedModel,
            List<String> availableModels,
            long latencyMs,
            String message
    ) {}

    public record AiGenerateRequest(
            String requestId,
            String systemPrompt,
            String userPrompt,
            String model,
            int timeoutSeconds,
            boolean jsonMode
    ) {}

    public record AiGenerateResult(
            boolean success,
            boolean cancelled,
            String output,
            String errorCode,
            String errorMessage,
            long latencyMs
    ) {
        public static AiGenerateResult unavailable(String code, String message) {
            return new AiGenerateResult(false, false, "", code, message, 0L);
        }
    }

    public record SuggestedTask(
            String title,
            String priority,
            String dueDate
    ) {}

    public record SuggestedDeadline(
            String label,
            String date
    ) {}

    public record InboxAssistResponse(
            boolean aiEnabled,
            boolean available,
            String requestId,
            String summary,
            String suggestedClassification,
            String suggestedCategory,
            String suggestedCommitmentType,
            List<SuggestedTask> suggestedTasks,
            List<SuggestedDeadline> suggestedDeadlines,
            boolean requiresApproval,
            String disclaimer,
            String message
    ) {}

    public record DocumentAssistResponse(
            boolean aiEnabled,
            boolean available,
            String requestId,
            String mode,
            String summary,
            String answer,
            String suggestedDescription,
            List<String> keyPoints,
            String disclaimer,
            String message
    ) {}

    public record NaturalLanguageAskResponse(
            boolean aiEnabled,
            boolean available,
            String requestId,
            String question,
            String answer,
            List<String> referencedSources,
            String disclaimer,
            String message
    ) {}

    public record DurationSuggestion(
            String taskTitle,
            int suggestedMinutes,
            String rationale
    ) {}

    public record PlanningAssistResponse(
            boolean aiEnabled,
            boolean available,
            String requestId,
            List<String> dailyPriorities,
            List<String> taskOrdering,
            List<String> scheduleImprovements,
            List<String> potentialConflicts,
            List<DurationSuggestion> durationSuggestions,
            boolean requiresApproval,
            String disclaimer,
            String message
    ) {}

    public record CancelResponse(
            String requestId,
            boolean cancelled
    ) {}
}
