package com.s4cc.mcp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Owns the MCP connections, caches the tool catalogue and reports per-server health. */
@Component
public class McpRegistry {

    private static final Logger log = LoggerFactory.getLogger(McpRegistry.class);

    private final McpProperties props;
    private final Map<String, HttpMcpClient> clients = new LinkedHashMap<>();
    private final Map<String, String> errors = new LinkedHashMap<>();
    private List<McpTool> tools = List.of();
    private String lastRefresh;
    private boolean loaded;

    public McpRegistry(McpProperties props) {
        this.props = props;
    }

    public synchronized void refresh() {
        clients.clear();
        errors.clear();
        clients.clear();
        List<McpTool> found = new ArrayList<>();
        for (McpProperties.Server s : props.getServers()) {
            if (!s.isEnabled() || s.getUrl() == null || s.getUrl().isBlank()) continue;
            HttpMcpClient client = new HttpMcpClient(s, props.getTimeoutSeconds());
            try {
                found.addAll(client.listTools());
                clients.put(s.getName(), client);
            } catch (RuntimeException e) {
                String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                errors.put(s.getName(), msg);
                log.warn("MCP server {} unavailable: {}", s.getName(), msg);
            }
        }
        tools = List.copyOf(found);
        lastRefresh = Instant.now().toString();
        loaded = true;
        log.info("MCP: {} server(s) connected, {} tool(s)", clients.size(), tools.size());
    }

    private void ensureLoaded() {
        if (!loaded) refresh();
    }

    public synchronized List<McpTool> tools() {
        ensureLoaded();
        return tools;
    }

    public synchronized Map<String, Object> status() {
        ensureLoaded();
        List<Map<String, Object>> servers = new ArrayList<>();
        for (McpProperties.Server s : props.getServers()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", s.getName());
            m.put("url", s.getUrl());
            m.put("enabled", s.isEnabled());
            boolean up = clients.containsKey(s.getName());
            m.put("connected", up);
            m.put("toolCount", tools.stream().filter(t -> t.server().equals(s.getName())).count());
            if (errors.containsKey(s.getName())) m.put("error", errors.get(s.getName()));
            servers.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("servers", servers);
        out.put("connectedServers", clients.size());
        out.put("toolCount", tools.size());
        out.put("lastRefresh", lastRefresh);
        return out;
    }

    /** Calls a tool on whichever connected server advertises it. */
    public synchronized String call(String toolName, Map<String, Object> args) {
        ensureLoaded();
        McpTool tool = tools.stream().filter(t -> t.name().equals(toolName)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No MCP tool named " + toolName));
        HttpMcpClient client = clients.get(tool.server());
        if (client == null) throw new IllegalStateException("Server for " + toolName + " is not connected");
        return client.callTool(toolName, args);
    }

    /** Picks reference-lookup tools and runs them for a query. Failures are non-fatal. */
    public List<Map<String, Object>> gather(String query, int maxTools) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (McpTool t : tools()) {
            if (out.size() >= maxTools) break;
            String n = t.name().toLowerCase();
            if (!(n.contains("search") || n.contains("lookup") || n.contains("reference") || n.contains("knowledge"))) {
                continue;
            }
            try {
                String text = call(t.name(), Map.of("query", query));
                Map<String, Object> hit = new LinkedHashMap<>();
                hit.put("tool", t.name());
                hit.put("server", t.server());
                hit.put("result", text);
                out.add(hit);
            } catch (RuntimeException e) {
                log.debug("MCP tool {} failed: {}", t.name(), e.getMessage());
            }
        }
        return out;
    }
}
