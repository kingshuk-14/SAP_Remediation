package com.s4cc.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Minimal MCP client over the Streamable HTTP transport: JSON-RPC 2.0 POSTed to one endpoint,
 * answering either application/json or text/event-stream. Implements initialize, tools/list and
 * tools/call — enough to ground generation on real reference data.
 */
public class HttpMcpClient implements AutoCloseable {

    private static final String PROTOCOL = "2025-06-18";

    private final McpProperties.Server config;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http;
    private final AtomicLong ids = new AtomicLong(1);
    private final int timeoutSeconds;
    private String sessionId;
    private boolean initialized;

    public HttpMcpClient(McpProperties.Server config, int timeoutSeconds) {
        this.config = config;
        this.timeoutSeconds = timeoutSeconds;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.min(10, timeoutSeconds)))
                .build();
    }

    public String name() {
        return config.getName();
    }

    public String url() {
        return config.getUrl();
    }

    public synchronized List<McpTool> listTools() {
        ensureInitialized();
        JsonNode result = rpc("tools/list", mapper.createObjectNode());
        List<McpTool> out = new ArrayList<>();
        JsonNode tools = result.path("tools");
        if (tools.isArray()) {
            for (JsonNode t : tools) {
                @SuppressWarnings("unchecked")
                Map<String, Object> schema = mapper.convertValue(t.path("inputSchema"), Map.class);
                out.add(new McpTool(name(), t.path("name").asText(), t.path("description").asText(""), schema));
            }
        }
        return out;
    }

    /** Returns the concatenated text content of a tool result. */
    public synchronized String callTool(String tool, Map<String, Object> arguments) {
        ensureInitialized();
        ObjectNode params = mapper.createObjectNode();
        params.put("name", tool);
        params.set("arguments", mapper.valueToTree(arguments));
        JsonNode result = rpc("tools/call", params);
        StringBuilder text = new StringBuilder();
        for (JsonNode c : result.path("content")) {
            if ("text".equals(c.path("type").asText())) {
                if (text.length() > 0) text.append('\n');
                text.append(c.path("text").asText());
            }
        }
        if (result.path("isError").asBoolean(false)) {
            throw new McpException("Tool " + tool + " reported an error: " + text);
        }
        return text.toString();
    }

    private void ensureInitialized() {
        if (initialized) return;
        ObjectNode params = mapper.createObjectNode();
        params.put("protocolVersion", PROTOCOL);
        params.set("capabilities", mapper.createObjectNode());
        ObjectNode info = params.putObject("clientInfo");
        info.put("name", "abap-copilot");
        info.put("version", "1.0");
        rpc("initialize", params);
        try {
            // Notification: no id, no response expected.
            ObjectNode note = mapper.createObjectNode();
            note.put("jsonrpc", "2.0");
            note.put("method", "notifications/initialized");
            send(note);
        } catch (McpException ignored) {
            // Some servers answer 204 for notifications; a failure here is not fatal.
        }
        initialized = true;
    }

    private JsonNode rpc(String method, JsonNode params) {
        ObjectNode req = mapper.createObjectNode();
        req.put("jsonrpc", "2.0");
        req.put("id", ids.getAndIncrement());
        req.put("method", method);
        req.set("params", params);
        JsonNode res = send(req);
        if (res == null) throw new McpException("Empty response to " + method + " from " + name());
        if (res.has("error")) {
            throw new McpException(name() + " · " + method + " failed: " + res.path("error").path("message").asText());
        }
        return res.path("result");
    }

    private JsonNode send(JsonNode body) {
        try {
            HttpRequest.Builder rb = HttpRequest.newBuilder()
                    .uri(URI.create(config.getUrl()))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
            if (sessionId != null) rb.header("Mcp-Session-Id", sessionId);
            if (config.getHeaders() != null) {
                config.getHeaders().forEach((k, v) -> { if (k != null && v != null) rb.header(k, v); });
            }

            HttpResponse<String> res = http.send(rb.build(), HttpResponse.BodyHandlers.ofString());
            res.headers().firstValue("Mcp-Session-Id").ifPresent(id -> sessionId = id);

            if (res.statusCode() == 204 || res.body() == null || res.body().isBlank()) return null;
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new McpException(name() + " returned HTTP " + res.statusCode() + ": "
                        + res.body().substring(0, Math.min(240, res.body().length())));
            }

            String payload = res.body();
            String ctype = res.headers().firstValue("Content-Type").orElse("");
            if (ctype.contains("text/event-stream")) payload = lastDataEvent(payload);
            return mapper.readTree(payload);
        } catch (McpException e) {
            throw e;
        } catch (java.net.http.HttpTimeoutException e) {
            throw new McpException(name() + " timed out after " + timeoutSeconds + "s", e);
        } catch (java.io.IOException e) {
            throw new McpException("Cannot reach MCP server " + name() + " at " + config.getUrl(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new McpException("MCP call interrupted", e);
        }
    }

    /** SSE frames look like "event: message\ndata: {...}\n\n" — take the last data line. */
    private static String lastDataEvent(String body) {
        String last = null;
        for (String line : body.split("\n")) {
            String t = line.trim();
            if (t.startsWith("data:")) last = t.substring(5).trim();
        }
        return last == null ? body : last;
    }

    @Override
    public void close() {
        // HttpClient holds no resources we must release explicitly.
    }

    public static class McpException extends RuntimeException {
        public McpException(String message) { super(message); }
        public McpException(String message, Throwable cause) { super(message, cause); }
    }
}
