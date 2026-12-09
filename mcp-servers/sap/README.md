# SAP MCP server

One MCP server that puts a real SAP system in front of two different consumers:

```
                     ┌──────────────────────────┐
  Claude Desktop ────┤  stdio transport         │
  Claude Code    ────┤                          │
                     │   server.py              ├──── ADT REST ────►  SAP AS ABAP
  ABAP Co-Pilot  ────┤  Streamable HTTP :8099   │      /sap/bc/adt
  (backend)          └──────────────────────────┘
```

`stdio` is what Claude speaks natively. `http` is what ABAP Co-Pilot's backend speaks. The tool
set is identical on both, so a tool you test in Claude is the same tool the generator grounds on.

---

## Tools

| Tool | Returns | Writes to SAP |
|---|---|---|
| `get_sap_system` | system id, client, release, connection mode | no |
| `search_sap_reference` | **grounding tool** — matching objects + real table field lists + platform hints | no |
| `search_sap_objects` | repository search: name, type, package, description | no |
| `read_abap_source` | source of a program / class / interface / include / function group | no |
| `get_table_metadata` | field list, data types, key fields of a table or structure | no |
| `run_atc_check` | ATC findings as JSON for objects or a package | no — ATC evaluates |
| `list_transports` | open modifiable transport requests | no |

Everything is read-only. Nothing creates a transport, activates an object or changes a record.

### Why `search_sap_reference` exists

It is the tool ABAP Co-Pilot calls automatically before generating code. It takes free text,
searches the repository for matching objects, and — when the text names a table — pulls that
table's **real** field list from the dictionary and appends platform guidance:

> KONV does not exist in S/4HANA — use PRCD_ELEMENTS or the pricing API.

That turns a prompt from "a model guessing that EKKO has a field called LIFNR" into "a model
reading the field list the system just returned". The generator's UI lists which tools were used,
so the basis of an answer is visible rather than assumed.

---

## Run it

### Claude Desktop (stdio)

```json
{
  "mcpServers": {
    "sap": {
      "command": "python3",
      "args": ["/absolute/path/to/sap-mcp/server.py", "--transport", "stdio"],
      "env": {
        "SAP_BASE_URL": "https://sap.example.com:44300",
        "SAP_CLIENT": "100",
        "SAP_USER": "DEVELOPER",
        "SAP_PASSWORD": "…",
        "SAP_MODE": "adt"
      }
    }
  }
}
```

Merge `claude_desktop_config.json` into your Claude Desktop config, then restart Claude. The
`mcp` connector appears under *Settings → Connectors* with seven tools.

Point Claude Desktop at `SAP_MODE=demo` first if you want to see the tools working before you
enter real credentials.

### Claude Code (stdio or http)

`mcp.json` in this folder shows both forms. The `http` form assumes the server is already running:

```bash
python3 server.py --transport http --port 8099 --host 127.0.0.1
```

### ABAP Co-Pilot (http)

```bash
export MCP_SAP_ENABLED=true
export MCP_SAP_URL=http://localhost:8098/mcp
java -jar backend/target/remediation-command-center-1.0.0.jar
```

The generator page then shows two MCP pills — `abap-knowledge` and `abap-sap` — and grounding
hits from the SAP system appear in the "Inputs used" panel of every generation.

---

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SAP_BASE_URL` | — | `https://host:port`, no trailing slash, no `/sap/bc/adt` |
| `SAP_CLIENT` | `100` | client, appended as `?sap-client=` |
| `SAP_USER` | — | needs `S_DEVELOP` for source and ATC |
| `SAP_PASSWORD` | — | never logged, never echoed |
| `SAP_MODE` | `auto` | `adt` (live), `demo` (fixtures), `auto` = adt when the three above are set |
| `SAP_VERIFY_TLS` | `true` | `false` only for a lab system with a self-signed certificate |
| `SAP_TIMEOUT_SECONDS` | `30` | per HTTP call |
| `MCP_TRANSPORT` | `stdio` | `stdio` or `http` |
| `MCP_PORT` | `8099` | HTTP port |
| `MCP_HOST` | `127.0.0.1` | HTTP bind address |

---

## Demo mode

With no SAP credentials the server answers from fixtures: seven tables (EKKO, EKPO, LFA1, T001W,
ACDOCA, PRCD_ELEMENTS, VBAK), ten development objects, two with real ABAP source, and eight ATC
findings covering the classic S/4HANA break points.

Every demo response carries `"demo": true`, and the text says *DEMO FIXTURES*. That is deliberate:
a fixture must never be mistaken for a live system in a status report.

---

## What is verified, and what is not

Verified in this build, against the real protocol (see `test_client.py`):

- `initialize` / `tools/list` / `tools/call` over **stdio**, including the `202` empty-body
  answer to a notification.
- The same three over **Streamable HTTP**, with `Mcp-Session-Id` issued on initialize, echoed on
  later calls, and `/health` reporting the connected SAP mode.
- All seven tools returning non-empty, correctly-shaped results in demo mode.
- An unknown object returning `isError: true` with a readable message rather than empty text.
- ABAP Co-Pilot connecting over HTTP and grounding a generation on `search_sap_reference`.

**Not verified here:** the ADT calls against a real SAP system. There is no reachable SAP instance
in this sandbox, so `AdtClient` is written from the documented ADT REST endpoints but has not made
a round trip. Treat the first live connection as a test: call `get_sap_system`, then
`get_table_metadata EKKO`, then `run_atc_check` on one object, and compare each answer with what
SE11 and ATC show. If a release differs, the error message names the endpoint and the HTTP status.

The riskiest call is `run_atc_check`: the ATC run request body and the findings Atom schema vary
between releases. If it fails, the tool says so and points you at uploading the ATC export instead
— it does not return an empty finding list that would read as "no problems found".

---

## Security notes

- Credentials live in the environment of the process, never in a file this server writes.
- Use a dedicated technical user with `S_DEVELOP` and display-only authorisation — not a personal
  account, and not `DDIC`.
- Bind HTTP to `127.0.0.1`. If ABAP Co-Pilot runs elsewhere, put both behind a private network;
  the MCP endpoint has no authentication of its own.
- Every call is a read. If you later add a write tool, add an approval step in the calling
  application first — an MCP server that can activate objects is a production risk.
