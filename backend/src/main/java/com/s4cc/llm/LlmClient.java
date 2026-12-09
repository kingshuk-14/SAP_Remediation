package com.s4cc.llm;

public interface LlmClient {
    /** Returns the raw assistant message text. Throws LlmException on any transport or protocol failure. */
    String complete(LlmRequest request);

    String name();
}
