package com.s4cc.llm;

/** Resolved model configuration. Populated from application.yml / environment. */
public record LlmSettings(String provider, String baseUrl, String model, String apiKey, int timeoutSeconds,
                          double temperature, int maxTokens) {

    public boolean isConfigured() {
        if (provider == null) return false;
        return switch (provider.toLowerCase()) {
            // Local servers need no key; cloud providers do.
            case "ollama", "lmstudio", "vllm", "local" -> baseUrl != null && !baseUrl.isBlank();
            case "openai", "azure", "openrouter", "groq", "together", "mistral" ->
                    baseUrl != null && !baseUrl.isBlank() && apiKey != null && !apiKey.isBlank();
            default -> false;
        };
    }

    public boolean isLocal() {
        if (provider == null) return false;
        String p = provider.toLowerCase();
        if (p.equals("ollama") || p.equals("lmstudio") || p.equals("vllm") || p.equals("local")) return true;
        return baseUrl != null && (baseUrl.contains("localhost") || baseUrl.contains("127.0.0.1")
                || baseUrl.contains("host.docker.internal"));
    }

    /** Never expose the key — only whether one is present. */
    public String describe() {
        return provider + " · " + model + (isLocal() ? " · local" : " · cloud")
                + (apiKey == null || apiKey.isBlank() ? " · no key" : " · key set");
    }
}
