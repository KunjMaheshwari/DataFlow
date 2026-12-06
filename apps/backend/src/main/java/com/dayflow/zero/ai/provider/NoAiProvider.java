package com.dayflow.zero.ai.provider;

import com.dayflow.zero.ai.domain.AiModels.AiConnectionTestResponse;
import com.dayflow.zero.ai.domain.AiModels.AiGenerateRequest;
import com.dayflow.zero.ai.domain.AiModels.AiGenerateResult;
import com.dayflow.zero.system.domain.ApplicationSettings.AiSettings;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Default AI provider when Local AI is disabled.
 * Makes zero network requests and always returns an explicit disabled response.
 */
@Component
public class NoAiProvider implements AiProvider {

    @Override
    public String providerId() {
        return "none";
    }

    @Override
    public AiConnectionTestResponse testConnection(AiSettings settings) {
        return new AiConnectionTestResponse(
                false,
                false,
                settings.ollamaEndpoint(),
                settings.model(),
                List.of(),
                0L,
                "Local AI is disabled. Enable AI and select Ollama in Settings to connect to a local model."
        );
    }

    @Override
    public AiGenerateResult generate(AiSettings settings, AiGenerateRequest request) {
        return AiGenerateResult.unavailable(
                "AI_DISABLED",
                "Local AI is currently disabled. All DayFlow Zero features continue working offline without AI."
        );
    }

    @Override
    public boolean cancel(String requestId) {
        return false;
    }
}
