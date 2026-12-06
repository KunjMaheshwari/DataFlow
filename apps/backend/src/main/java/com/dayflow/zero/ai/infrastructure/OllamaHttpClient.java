package com.dayflow.zero.ai.infrastructure;

import com.dayflow.zero.ai.domain.AiModels;
import com.dayflow.zero.ai.domain.AiModels.AiConnectionTestResponse;
import com.dayflow.zero.ai.domain.AiModels.AiGenerateRequest;
import com.dayflow.zero.ai.domain.AiModels.AiGenerateResult;
import com.dayflow.zero.system.domain.ApplicationSettings.AiSettings;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Local-only HTTP adapter for Ollama (/api/tags and /api/generate).
 * Enforces loopback-only endpoints, bounded request/response sizes, timeouts, and cancellation.
 */
@Component
public class OllamaHttpClient {

    private static final Logger log = LoggerFactory.getLogger(OllamaHttpClient.class);
    private static final int MAX_REQUEST_BYTES = 48_000;

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final ConcurrentHashMap<String, CompletableFuture<HttpResponse<String>>> inFlight = new ConcurrentHashMap<>();

    public OllamaHttpClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public AiConnectionTestResponse testConnection(AiSettings settings) {
        long startNs = System.nanoTime();
        String endpoint = settings.ollamaEndpoint();
        if (!AiSettings.isValidLoopbackEndpoint(endpoint)) {
            return new AiConnectionTestResponse(
                    false, false, endpoint, settings.model(), List.of(), 0L,
                    "Rejected non-loopback endpoint. Only local Ollama instances are permitted.");
        }
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint + "/api/tags"))
                    .timeout(Duration.ofSeconds(Math.min(settings.timeoutSeconds(), 8)))
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            long latencyMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                return new AiConnectionTestResponse(
                        false, false, endpoint, settings.model(), List.of(), latencyMs,
                        "Local Ollama returned HTTP " + resp.statusCode() + ".");
            }
            List<String> models = parseModelNames(resp.body());
            boolean modelAvailable = !settings.model().isBlank() && models.stream()
                    .anyMatch(m -> m.equalsIgnoreCase(settings.model())
                            || m.equalsIgnoreCase(settings.model() + ":latest"));
            String msg;
            if (models.isEmpty()) {
                msg = "Connected to local Ollama, but no local models are installed yet. Pull a model manually (e.g., `ollama pull llama3.2`).";
            } else if (settings.model().isBlank()) {
                msg = "Connected to local Ollama (" + models.size() + " model(s) installed). Select a model to enable suggestions.";
            } else if (!modelAvailable) {
                msg = "Connected to local Ollama, but model '" + settings.model() + "' was not found locally.";
            } else {
                msg = "Connected to local Ollama and model '" + settings.model() + "' is ready.";
            }
            return new AiConnectionTestResponse(
                    true, modelAvailable, endpoint, settings.model(), models, latencyMs, msg);
        } catch (Exception ex) {
            long latencyMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            log.debug("Local Ollama connection test failed ({}): {}", endpoint, ex.getMessage());
            return new AiConnectionTestResponse(
                    false, false, endpoint, settings.model(), List.of(), latencyMs,
                    "Could not reach local Ollama at " + endpoint + ". Ensure Ollama is running locally.");
        }
    }

    public AiGenerateResult generate(AiSettings settings, AiGenerateRequest request) {
        long startNs = System.nanoTime();
        String endpoint = settings.ollamaEndpoint();
        if (!AiSettings.isValidLoopbackEndpoint(endpoint)) {
            return AiGenerateResult.unavailable("INVALID_ENDPOINT", "Only local loopback Ollama endpoints are allowed.");
        }
        String model = (request.model() != null && !request.model().isBlank()) ? request.model() : settings.model();
        if (model == null || model.isBlank()) {
            return AiGenerateResult.unavailable("NO_MODEL_SELECTED", "No local Ollama model is selected in AI Settings.");
        }

        int timeoutSec = Math.max(AiSettings.MIN_TIMEOUT_SECONDS,
                Math.min(request.timeoutSeconds() > 0 ? request.timeoutSeconds() : settings.timeoutSeconds(),
                        AiSettings.MAX_TIMEOUT_SECONDS));

        try {
            ObjectNode payload = objectMapper.createObjectNode();
            payload.put("model", model);
            payload.put("system", request.systemPrompt());
            payload.put("prompt", request.userPrompt());
            payload.put("stream", false);
            if (request.jsonMode()) {
                payload.put("format", "json");
            }
            ObjectNode options = payload.putObject("options");
            options.put("temperature", 0.1);
            options.put("num_predict", 800);

            String bodyJson = objectMapper.writeValueAsString(payload);
            if (bodyJson.length() > MAX_REQUEST_BYTES) {
                return AiGenerateResult.unavailable(
                        "REQUEST_TOO_LARGE",
                        "Prompt exceeded local safety limit (" + MAX_REQUEST_BYTES + " bytes).");
            }

            HttpRequest httpReq = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint + "/api/generate"))
                    .timeout(Duration.ofSeconds(timeoutSec))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson))
                    .build();

            CompletableFuture<HttpResponse<String>> future =
                    httpClient.sendAsync(httpReq, HttpResponse.BodyHandlers.ofString());
            if (request.requestId() != null && !request.requestId().isBlank()) {
                inFlight.put(request.requestId(), future);
            }

            HttpResponse<String> resp = future.get(timeoutSec, TimeUnit.SECONDS);
            long latencyMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);

            if (resp.statusCode() == 404) {
                return new AiGenerateResult(
                        false, false, "", "MODEL_NOT_FOUND",
                        "Model '" + model + "' is not installed in local Ollama.", latencyMs);
            }
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                return new AiGenerateResult(
                        false, false, "", "OLLAMA_HTTP_ERROR",
                        "Local Ollama returned HTTP " + resp.statusCode() + ".", latencyMs);
            }

            String rawBody = resp.body() != null ? resp.body() : "";
            if (rawBody.length() > AiModels.MAX_RESPONSE_CHARS * 4) {
                rawBody = rawBody.substring(0, AiModels.MAX_RESPONSE_CHARS * 4);
            }
            JsonNode root = objectMapper.readTree(rawBody);
            String output = root.has("response") && root.get("response").isTextual()
                    ? root.get("response").asText()
                    : "";
            if (output.length() > AiModels.MAX_RESPONSE_CHARS) {
                output = output.substring(0, AiModels.MAX_RESPONSE_CHARS);
            }
            return new AiGenerateResult(true, false, output, null, null, latencyMs);
        } catch (CancellationException ce) {
            long latencyMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            return new AiGenerateResult(false, true, "", "CANCELLED", "AI request was cancelled.", latencyMs);
        } catch (TimeoutException te) {
            long latencyMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            cancel(request.requestId());
            return new AiGenerateResult(
                    false, false, "", "TIMEOUT",
                    "Local AI request timed out after " + timeoutSec + "s.", latencyMs);
        } catch (ExecutionException ee) {
            long latencyMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            if (ee.getCause() instanceof CancellationException) {
                return new AiGenerateResult(false, true, "", "CANCELLED", "AI request was cancelled.", latencyMs);
            }
            if (ee.getCause() instanceof java.net.http.HttpTimeoutException) {
                return new AiGenerateResult(
                        false, false, "", "TIMEOUT",
                        "Local AI request timed out after " + timeoutSec + "s.", latencyMs);
            }
            return new AiGenerateResult(
                    false, false, "", "OLLAMA_UNREACHABLE",
                    "Could not reach local Ollama at " + endpoint + ".", latencyMs);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            long latencyMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            return new AiGenerateResult(false, true, "", "CANCELLED", "AI request was interrupted.", latencyMs);
        } catch (Exception ex) {
            long latencyMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            log.warn("Local Ollama generate failed safely: {}", ex.getMessage());
            return new AiGenerateResult(
                    false, false, "", "AI_ERROR",
                    "Local AI could not complete the request safely.", latencyMs);
        } finally {
            if (request.requestId() != null) {
                inFlight.remove(request.requestId());
            }
        }
    }

    public boolean cancel(String requestId) {
        if (requestId == null || requestId.isBlank()) {
            return false;
        }
        CompletableFuture<HttpResponse<String>> future = inFlight.remove(requestId);
        return future != null && future.cancel(true);
    }

    private List<String> parseModelNames(String body) {
        List<String> models = new ArrayList<>();
        if (body == null || body.isBlank()) {
            return models;
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode arr = root.get("models");
            if (arr != null && arr.isArray()) {
                for (JsonNode m : arr) {
                    if (m.has("name") && m.get("name").isTextual()) {
                        models.add(m.get("name").asText());
                    }
                    if (models.size() >= 50) break;
                }
            }
        } catch (Exception ignored) {
            // Malformed tag list handled safely
        }
        return models;
    }
}
