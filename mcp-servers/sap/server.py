#!/usr/bin/env python3
"""ABAP Co-Pilot — SAP MCP server.

One MCP server, two transports, two consumers:

    Claude Desktop / Claude Code  <--stdio-->  server.py  <--HTTP ADT-->  SAP
    ABAP Co-Pilot (backend)       <--HTTP  -->  server.py

Tools expose the SAP system read-side: repository search, ABAP source, table metadata, ATC
findings and transport requests. Nothing writes to SAP — an ATC run is a check, not a change.

Run:
    python3 server.py --transport stdio            # Claude
    python3 server.py --transport http --port 8099 # ABAP Co-Pilot

Configuration (environment):
    SAP_BASE_URL   https://myhost:44300      SAP system URL, no trailing slash
    SAP_CLIENT     100                       client
    SAP_USER       DEVELOPER                 user with S_DEVELOP
    SAP_PASSWORD   ****
    SAP_MODE       auto | adt | demo         auto uses adt when the three above are set
    SAP_VERIFY_TLS true                      false only for a lab system with a self-signed cert
    SAP_TIMEOUT_SECONDS 30

With no SAP configuration the server runs in demo mode on realistic fixtures, and every
response it returns says "demo": true.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import threading
import traceback
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Any, Dict, List, Optional

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from sap_client import SapConfig, SapError, build_client, to_json  # noqa: E402

SERVER_NAME = "abap-copilot-sap"
SERVER_VERSION = "1.0.0"
PROTOCOL_VERSIONS = ("2025-06-18", "2025-03-26", "2024-11-05")

CLIENT = None
CLIENT_LOCK = threading.Lock()


def backend():
    global CLIENT
    with CLIENT_LOCK:
        if CLIENT is None:
            CLIENT = build_client(SapConfig.from_env())
        return CLIENT


# --------------------------------------------------------------------------- tool schemas

TOOLS: List[Dict[str, Any]] = [
    {
        "name": "search_sap_reference",
        "description": (
            "Primary grounding tool. Given a requirement or a question, searches the SAP system for "
            "matching development objects and, when the text names a table, returns that table's real "
            "field list from the dictionary. Use this before writing ABAP so table and field names come "
            "from the system, not from memory."
        ),
        "inputSchema": {
            "type": "object",
            "properties": {
                "query": {"type": "string", "description": "Requirement text, object name or table name."}
            },
            "required": ["query"],
        },
    },
    {
        "name": "search_sap_objects",
        "description": "Search the ABAP repository by name, package or description. Returns object name, type and package.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "query": {"type": "string", "description": "Free text, wildcard or object name fragment."},
                "maxResults": {"type": "integer", "description": "1-100, default 25."},
            },
            "required": ["query"],
        },
    },
    {
        "name": "read_abap_source",
        "description": "Read the source of an ABAP program, class, interface, include or function group.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "objectName": {"type": "string", "description": "Technical object name, e.g. ZMM_OPEN_PO_LIST."}
            },
            "required": ["objectName"],
        },
    },
    {
        "name": "get_table_metadata",
        "description": "Return the field list, data types and key fields of a transparent table or structure.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "tableName": {"type": "string", "description": "Table name, e.g. EKKO, EKPO, ACDOCA."}
            },
            "required": ["tableName"],
        },
    },
    {
        "name": "run_atc_check",
        "description": (
            "Run an ATC check for a set of objects or a package and return the findings as JSON. "
            "Read-only for the objects themselves: ATC evaluates, it does not modify."
        ),
        "inputSchema": {
            "type": "object",
            "properties": {
                "objects": {"type": "array", "items": {"type": "string"}, "description": "Object names to check."},
                "package": {"type": "string", "description": "Alternatively, a package to check."},
                "maxFindings": {"type": "integer", "description": "Default 200."},
            },
        },
    },
    {
        "name": "list_transports",
        "description": "List open (modifiable) transport requests for a user.",
        "inputSchema": {
            "type": "object",
            "properties": {"user": {"type": "string", "description": "Defaults to the configured SAP user."}},
        },
    },
    {
        "name": "get_sap_system",
        "description": "Report which SAP system is connected: system id, client, release, connection mode.",
        "inputSchema": {"type": "object", "properties": {}},
    },
]


# --------------------------------------------------------------------------- tool execution

def _text(s: str) -> Dict[str, Any]:
    return {"content": [{"type": "text", "text": s}], "isError": False}


def _fail(msg: str) -> Dict[str, Any]:
    return {"content": [{"type": "text", "text": msg}], "isError": True}


TABLE_RE = None


def call_tool(name: str, args: Dict[str, Any]) -> Dict[str, Any]:
    import re
    be = backend()
    try:
        if name == "get_sap_system":
            info = be.system_info()
            mode = "DEMO FIXTURES" if info.get("demo") else "LIVE SAP"
            lines = [f"# SAP system — {mode}", ""]
            for k in ("systemId", "client", "release", "user", "baseUrl", "note"):
                if info.get(k):
                    lines.append(f"- **{k}**: {info[k]}")
            return _text("\n".join(lines))

        if name == "search_sap_objects":
            hits = be.search(str(args.get("query", "")), int(args.get("maxResults") or 25))
            if not hits:
                return _text("No objects matched. Try a wider query or check the package name.")
            lines = [f"{len(hits)} object(s):", ""]
            for h in hits:
                lines.append(f"- `{h['name']}` ({h.get('type') or '?'}) · package {h.get('package') or '?'}"
                             f" — {h.get('description') or h.get('raw_title') or ''}")
            return _text("\n".join(lines))

        if name == "read_abap_source":
            r = be.read_source(str(args.get("objectName", "")))
            header = (f"// {r['objectName']} ({r['objectType']}), {r['lines']} lines"
                      f"{', DEMO FIXTURE' if r.get('demo') else ''}\n")
            return _text(header + r["source"])

        if name == "get_table_metadata":
            t = be.table_metadata(str(args.get("tableName", "")))
            lines = [f"# {t['tableName']} — {t.get('label') or 'no description'}",
                     f"{t['fieldCount']} fields · keys: {', '.join(t['keyFields']) or 'none'}", "",
                     "| field | type | key |", "|---|---|---|"]
            for f in t["fields"]:
                lines.append(f"| {f['name']} | {f['type']} | {'yes' if f['key'] else ''} |")
            if t.get("demo"):
                lines.append("\n_Demo fixture — not read from a live system._")
            return _text("\n".join(lines))

        if name == "run_atc_check":
            objs = args.get("objects") or None
            pkg = args.get("package") or None
            r = be.atc_findings(objects=objs, package=pkg,
                                max_findings=int(args.get("maxFindings") or 200))
            return _text(to_json(r))

        if name == "list_transports":
            rows = be.transports(args.get("user") or None)
            if not rows:
                return _text("No modifiable transports for that user.")
            lines = [f"{len(rows)} transport(s):", ""]
            for t in rows:
                lines.append(f"- `{t.get('number')}` — {t.get('description') or ''} ({t.get('owner') or '?'})")
            return _text("\n".join(lines))

        if name == "search_sap_reference":
            return _reference(be, str(args.get("query", "")))

        return _fail(f"Unknown tool: {name}")
    except SapError as e:
        return _fail(f"SAP error: {e}")
    except Exception as e:  # noqa: BLE001 - surfaced to the caller, never swallowed
        return _fail(f"{type(e).__name__}: {e}")


def _reference(be, query: str) -> Dict[str, Any]:
    """Composes the grounding block: matching objects + real table metadata + S/4 hints."""
    import re
    if not query.strip():
        return _fail("A query is required.")

    parts: List[str] = []
    hits = []
    try:
        hits = be.search(query, 8)
    except SapError as e:
        parts.append(f"_Repository search unavailable: {e}_")

    if hits:
        parts.append(f"## Matching objects in the system ({len(hits)})")
        for h in hits:
            parts.append(f"- `{h['name']}` ({h.get('type') or '?'}) — {h.get('description') or h.get('raw_title') or ''}")

    upper = query.upper()
    tables = []
    for token in re.findall(r"\b[A-Z][A-Z0-9_]{2,19}\b", upper):
        if token in tables:
            continue
        try:
            meta = be.table_metadata(token)
            tables.append(meta)
        except SapError:
            continue
        if len(tables) >= 3:
            break

    for t in tables:
        parts.append(f"\n## Table {t['tableName']} — {t.get('label') or 'no description'}")
        parts.append(f"Keys: {', '.join(t['keyFields']) or 'none'} · {t['fieldCount']} fields")
        shown = t["fields"][:40]
        parts.append("Fields: " + ", ".join(f["name"] for f in shown))
        if t["fieldCount"] > len(shown):
            parts.append(f"(showing {len(shown)} of {t['fieldCount']})")

    guidance = _s4_guidance(upper)
    if guidance:
        parts.append("\n## Platform guidance\n" + guidance)

    if not parts:
        return _text("Nothing matched in the repository and no table metadata was found for that text.")
    if tables and all(t.get("demo") for t in tables):
        parts.append("\n_Demo fixtures — no live SAP system is connected._")
    return _text("\n".join(parts))


def _s4_guidance(upper: str) -> str:
    notes = []
    pairs = {
        "KONV": "KONV does not exist in S/4HANA — use PRCD_ELEMENTS or the pricing API.",
        "BSEG": "BSEG is compatibility-only in S/4HANA — use ACDOCA for ledger reporting.",
        "VBUK": "VBUK/VBUP were removed — use the status fields in VBAK/VBAP or the delivery API.",
        "VBUP": "VBUP was removed — use the item status fields in VBAP or the delivery API.",
        "MB11": "MB11 does not exist in S/4HANA — use MIGO or the material document API.",
        "MSEG": "MSEG reads should go through the material document API on S/4HANA.",
        "WRITE": "WRITE list output is obsolete — use ALV.",
    }
    for token, text in pairs.items():
        if token in upper:
            notes.append(f"- {text}")
    return "\n".join(notes)


# --------------------------------------------------------------------------- JSON-RPC

def handle_message(msg: Dict[str, Any]) -> Optional[Dict[str, Any]]:
    if not isinstance(msg, dict):
        return {"jsonrpc": "2.0", "id": None, "error": {"code": -32600, "message": "Invalid request"}}
    method = msg.get("method")
    msg_id = msg.get("id")
    params = msg.get("params") or {}

    if msg_id is None:  # notification: initialized, cancelled, ...
        return None

    try:
        if method == "initialize":
            requested = params.get("protocolVersion") or ""
            version = requested if requested in PROTOCOL_VERSIONS else PROTOCOL_VERSIONS[0]
            be = backend()
            info = be.system_info()
            return _ok(msg_id, {
                "protocolVersion": version,
                "capabilities": {"tools": {"listChanged": False}},
                "serverInfo": {"name": SERVER_NAME, "version": SERVER_VERSION},
                "instructions": (
                        "SAP access for ABAP development. Call search_sap_reference before writing ABAP so "
                        "table and field names come from the system. Connected system: "
                        + ("DEMO FIXTURES (no live SAP)" if info.get("demo")
                           else f"{info.get('systemId')} client {info.get('client')} {info.get('release')}")
                ),
            })
        if method == "ping":
            return _ok(msg_id, {})
        if method == "tools/list":
            return _ok(msg_id, {"tools": TOOLS})
        if method == "tools/call":
            name = params.get("name")
            args = params.get("arguments") or {}
            if not isinstance(args, dict):
                return _error(msg_id, -32602, "arguments must be an object")
            return _ok(msg_id, call_tool(str(name), args))
        if method in ("resources/list", "prompts/list"):
            key = "resources" if method.startswith("resources") else "prompts"
            return _ok(msg_id, {key: []})
        return _error(msg_id, -32601, f"Method not supported: {method}")
    except Exception as e:  # noqa: BLE001
        print(f"[sap-mcp] handler error: {e}\n{traceback.format_exc()}", file=sys.stderr)
        return _error(msg_id, -32603, f"{type(e).__name__}: {e}")


def _ok(msg_id, result):
    return {"jsonrpc": "2.0", "id": msg_id, "result": result}


def _error(msg_id, code, message):
    return {"jsonrpc": "2.0", "id": msg_id, "error": {"code": code, "message": message}}


# --------------------------------------------------------------------------- stdio transport

def run_stdio() -> None:
    print(f"[sap-mcp] stdio transport, mode={SapConfig.from_env().resolved_mode()}", file=sys.stderr)
    for line in sys.stdin:
        line = line.strip()
        if not line:
            continue
        try:
            msg = json.loads(line)
        except json.JSONDecodeError as e:
            print(f"[sap-mcp] bad JSON on stdin: {e}", file=sys.stderr)
            continue
        if isinstance(msg, list):  # batch
            out = [r for r in (handle_message(m) for m in msg) if r]
            if out:
                sys.stdout.write(json.dumps(out) + "\n")
                sys.stdout.flush()
            continue
        resp = handle_message(msg)
        if resp:
            sys.stdout.write(json.dumps(resp) + "\n")
            sys.stdout.flush()


# --------------------------------------------------------------------------- HTTP transport

SESSIONS: Dict[str, bool] = {}


class McpHandler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    server_version = f"{SERVER_NAME}/{SERVER_VERSION}"

    def _send(self, code: int, payload: Any, headers: Optional[Dict[str, str]] = None) -> None:
        body = json.dumps(payload).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Expose-Headers", "Mcp-Session-Id")
        for k, v in (headers or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(body)

    def do_OPTIONS(self) -> None:  # noqa: N802
        self.send_response(204)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "POST, GET, DELETE, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type, Mcp-Session-Id, Accept")
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_GET(self) -> None:  # noqa: N802
        if self.path.rstrip("/") in ("/health", "/healthz"):
            be = backend()
            info = be.system_info()
            self._send(200, {"status": "ok", "server": SERVER_NAME, "version": SERVER_VERSION,
                             "transport": "streamable-http", "tools": len(TOOLS),
                             "sap": {"mode": info.get("mode"), "demo": info.get("demo"),
                                     "systemId": info.get("systemId"), "release": info.get("release")}})
            return
        # No server-initiated stream: answer 405 as the spec allows.
        self._send(405, {"error": "This server does not offer a GET event stream. POST JSON-RPC to /mcp."})

    def do_DELETE(self) -> None:  # noqa: N802
        sid = self.headers.get("Mcp-Session-Id")
        if sid:
            SESSIONS.pop(sid, None)
        self._send(200, {"status": "session closed"})

    def do_POST(self) -> None:  # noqa: N802
        if self.path.rstrip("/") not in ("/mcp", "/"):
            self._send(404, {"error": "POST /mcp"})
            return
        length = int(self.headers.get("Content-Length") or 0)
        raw = self.rfile.read(length) if length else b""
        try:
            msg = json.loads(raw or b"{}")
        except json.JSONDecodeError as e:
            self._send(400, {"jsonrpc": "2.0", "id": None,
                             "error": {"code": -32700, "message": f"Parse error: {e}"}})
            return

        headers = {}
        sid = self.headers.get("Mcp-Session-Id")
        is_init = isinstance(msg, dict) and msg.get("method") == "initialize"
        if is_init and not sid:
            sid = uuid.uuid4().hex
            SESSIONS[sid] = True
            headers["Mcp-Session-Id"] = sid
        elif sid and sid not in SESSIONS:
            # Unknown session: accept it and register rather than breaking a reconnecting client.
            SESSIONS[sid] = True
            headers["Mcp-Session-Id"] = sid

        if isinstance(msg, list):
            out = [r for r in (handle_message(m) for m in msg) if r]
            self._send(200, out, headers)
            return

        resp = handle_message(msg)
        if resp is None:  # notification
            self.send_response(202)
            for k, v in headers.items():
                self.send_header(k, v)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        self._send(200, resp, headers)

    def log_message(self, fmt: str, *args) -> None:
        print(f"[sap-mcp] {self.address_string()} {fmt % args}", file=sys.stderr)


def run_http(port: int, host: str) -> None:
    be = backend()
    info = be.system_info()
    print(f"[sap-mcp] HTTP transport on http://{host}:{port}/mcp", file=sys.stderr)
    print(f"[sap-mcp] SAP mode={info.get('mode')} demo={info.get('demo')} "
          f"system={info.get('systemId')} release={info.get('release')}", file=sys.stderr)
    print(f"[sap-mcp] {len(TOOLS)} tools registered", file=sys.stderr)
    ThreadingHTTPServer((host, port), McpHandler).serve_forever()


# --------------------------------------------------------------------------- main

def main() -> None:
    ap = argparse.ArgumentParser(description="SAP MCP server for ABAP Co-Pilot and Claude")
    ap.add_argument("--transport", choices=["stdio", "http"], default=None,
                    help="stdio (Claude) or http (ABAP Co-Pilot). Default: MCP_TRANSPORT or stdio.")
    ap.add_argument("--port", type=int, default=None, help="HTTP port, default 8099.")
    ap.add_argument("--host", default=None, help="HTTP bind address, default 127.0.0.1.")
    a = ap.parse_args()

    transport = a.transport or os.environ.get("MCP_TRANSPORT") or "stdio"
    port = a.port or int(os.environ.get("MCP_PORT") or 8099)
    host = a.host or os.environ.get("MCP_HOST") or "127.0.0.1"

    if transport == "stdio":
        run_stdio()
    else:
        run_http(port, host)


if __name__ == "__main__":
    main()
