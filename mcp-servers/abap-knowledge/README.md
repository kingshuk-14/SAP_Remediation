# ABAP knowledge MCP server

A dependency-free MCP server (Streamable HTTP, JSON-RPC 2.0) that serves a curated S/4HANA ABAP
reference base. The Co-Pilot's code generator calls `search_abap_reference` before building its
prompt, so generated code is grounded in project knowledge instead of the model's memory.

```bash
python3 server.py --port 8099
```

Then point the app at it:

```bash
MCP_KNOWLEDGE_ENABLED=true MCP_KNOWLEDGE_URL=http://localhost:8099/mcp
```

Tools:

| Tool | Purpose |
|---|---|
| `search_abap_reference` | Look up simplification items, removed tables, modern syntax, clean-core rules |
| `check_object_naming` | Validate a Z/Y object name and length |

The knowledge base is a Python list (`KB`) at the top of `server.py` — edit it to add your own
house rules. Replacing this server with a real one (ADT, SAP docs, your wiki) only requires that it
speaks MCP over HTTP and exposes a tool with "search", "lookup" or "reference" in its name.
