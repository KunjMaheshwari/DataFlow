package com.dayflow.zero.ai.provider;

import com.dayflow.zero.ai.domain.AiModels.AiConnectionTestResponse;
import com.dayflow.zero.ai.domain.AiModels.AiGenerateRequest;
import com.dayflow.zero.ai.domain.AiModels.AiGenerateResult;
import com.dayflow.zero.system.domain.ApplicationSettings.AiSettings;

/**
 * Abstraction for optional local AI providers.
 * Implementations must never make external cloud calls or block core offline workflows.
 */
public interface AiProvider {

    String providerId();

    AiConnectionTestResponse testConnection(AiSettings settings);

    AiGenerateResult generate(AiSettings settings, AiGenerateRequest request);

    boolean cancel(String requestId);
}
