package com.s4cc.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class LlmConfig {

    private static final Logger log = LoggerFactory.getLogger(LlmConfig.class);

    @Bean
    public LlmSettings llmSettings(
            @Value("${app.llm.provider:mock}") String provider,
            @Value("${app.llm.base-url:http://localhost:11434}") String baseUrl,
            @Value("${app.llm.model:qwen2.5-coder:7b}") String model,
            @Value("${app.llm.api-key:}") String apiKey,
            @Value("${app.llm.timeout-seconds:180}") int timeout,
            @Value("${app.llm.temperature:0.1}") double temperature,
            @Value("${app.llm.max-tokens:4000}") int maxTokens) {
        LlmSettings s = new LlmSettings(provider, baseUrl, model, apiKey, timeout, temperature, maxTokens);
        if (s.isConfigured()) {
            log.info("LLM provider: {}", s.describe());
        } else {
            log.warn("No LLM configured — AI remediation will answer from the built-in simulator. "
                    + "Set LLM_PROVIDER / LLM_BASE_URL / LLM_MODEL / LLM_API_KEY to use a real model.");
        }
        return s;
    }

    @Bean
    public LlmClient llmClient(LlmSettings settings) {
        if (settings.isConfigured()) return new OpenAiCompatibleClient(settings);
        return new MockLlmClient();
    }
}
