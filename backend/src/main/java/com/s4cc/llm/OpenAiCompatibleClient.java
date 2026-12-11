package com.s4cc.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Speaks the OpenAI-compatible /v1/chat/completions shape, which is what OpenAI, Azure OpenAI
 * (with the deployment path), OpenRouter, Groq, Mistral, vLLM, LM Studio and Ollama all accept.
 */
public class OpenAiCompatibleClient implements LlmClient {

    private final LlmSettings settings;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http;

    public OpenAiCompatibleClient(LlmSettings settings) {
        this.settings = settings;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.min(15, settings.timeoutSeconds())))
                .build();
    }

    @Override
    public String name() {
        return settings.provider();
    }

    @Override
    public String complete(LlmRequest request) {
        try {
            ObjectNode body = mapper.createObjectNode();
            body.put("model", settings.model());
            body.put("temperature", request.temperature() > 0 ? request.temperature() : settings.temperature());
            body.put("max_tokens", request.maxTokens() > 0 ? request.maxTokens() : settings.maxTokens());
            ArrayNode messages = body.putArray("messages");
            messages.addObject().put("role", "system").put("content", request.system());
            messages.addObject().put("role", "user").put("content", request.user());

            String payload = mapper.writeValueAsString(body);
            HttpResponse<String> res = null;
            for (int attempt = 0; attempt < 3; attempt++) {
                HttpRequest.Builder rb = HttpRequest.newBuilder()
                        .uri(URI.create(chatPath()))
                        .timeout(Duration.ofSeconds(settings.timeoutSeconds()))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(payload));
                if (settings.apiKey() != null && !settings.apiKey().isBlank()) {
                    rb.header("Authorization", "Bearer " + settings.apiKey());
                }
                res = http.send(rb.build(), HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() != 429 && res.statusCode() != 503) {
                    break;
                }
                if (attempt < 2) {
                    Thread.sleep(1500L * (attempt + 1));
                }
            }
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                String snippet = res.body() == null ? "" : res.body().substring(0, Math.min(300, res.body().length()));
                throw new LlmException("Model endpoint returned HTTP " + res.statusCode() + ": " + snippet);
            }
            JsonNode json = mapper.readTree(res.body());
            JsonNode content = json.path("choices").path(0).path("message").path("content");
            if (content.isMissingNode() || content.asText().isBlank()) {
                throw new LlmException("Model returned an empty completion. Raw response: "
                        + res.body().substring(0, Math.min(300, res.body().length())));
            }
            return content.asText();
        } catch (LlmException e) {
            throw e;
        } catch (java.net.http.HttpTimeoutException e) {
            throw new LlmException("Model call timed out after " + settings.timeoutSeconds() + "s. "
                    + "A local model on CPU can exceed this — raise LLM_TIMEOUT_SECONDS.", e);
        } catch (java.io.IOException e) {
            throw new LlmException("Could not reach the model endpoint at " + settings.baseUrl()
                    + ". Check that the server is running and the URL is correct.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("Model call was interrupted", e);
        }
    }

    private String chatPath() {
        String base = settings.baseUrl().replaceAll("/+$", "");
        if (base.endsWith("/chat/completions")) return base;
        if (base.endsWith("/v1")) return base + "/chat/completions";
        return base + "/v1/chat/completions";
    }
}
