package com.s4cc.llm;

public record LlmRequest(String system, String user, double temperature, int maxTokens) {
}
