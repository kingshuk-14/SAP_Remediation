package com.s4cc.mcp;

import java.util.Map;

/** A tool advertised by an MCP server. */
public record McpTool(String server, String name, String description, Map<String, Object> inputSchema) {
}
