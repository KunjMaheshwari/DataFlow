package com.dayflow.zero.ai.provider;

import com.dayflow.zero.ai.domain.AiModels.AiConnectionTestResponse;
import com.dayflow.zero.ai.domain.AiModels.AiGenerateRequest;
import com.dayflow.zero.ai.domain.AiModels.AiGenerateResult;
import com.dayflow.zero.ai.infrastructure.OllamaHttpClient;
import com.dayflow.zero.system.domain.ApplicationSettings.AiSettings;
import org.springframework.stereotype.Component;

/**
 * Local-only Ollama provider delegating HTTP calls to OllamaHttpClient.
 */
@Component
public class OllamaAiProvider implements AiProvider {

    private final OllamaHttpClient httpClient;

    public OllamaAiProvider(OllamaHttpClient httpClient) {
        this.httpClient = httpClient;
    }

    @Override
    public String providerId() {
        return "ollama";
    }

    @Override
    public AiConnectionTestResponse testConnection(AiSettings settings) {
        return httpClient.testConnection(settings);
    }

    @Override
    public AiGenerateResult generate(AiSettings settings, AiGenerateRequest request) {
        return httpClient.generate(settings, request);
    }

    @Override
    public boolean cancel(String requestId) {
        return httpClient.cancel(requestId);
    }
}
