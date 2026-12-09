#!/usr/bin/env python3
"""ABAP knowledge MCP server (Streamable HTTP, JSON-RPC 2.0).

Serves a small curated reference base so the Co-Pilot's generator can ground answers in
project knowledge instead of model memory. Standard library only — no dependencies.

Run:  python3 server.py [--port 8099] [--path /mcp]
"""
import argparse
import json
import re
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

KB = [
    {"id": "konv", "topics": "KONV PRCD_ELEMENTS pricing conditions SD",
     "text": "KONV was replaced by PRCD_ELEMENTS in S/4HANA. The structures are NOT compatible: keys and "
             "field names differ, and reads must go through the pricing result API where possible. A blind "
             "table rename compiles but returns wrong or empty data. Verify the field list against the "
             "released API before changing any statement. Reference: SAP Note 2220005."},
    {"id": "matnr", "topics": "MATNR material number 18 40 length field extension",
     "text": "MATNR is 40 characters in S/4HANA (18 in ECC). Never declare a material field with "
             "TYPE C LENGTH 18 — use TYPE matnr so the type follows the extension. Check interfaces, "
             "IDocs and PI/PO mappings that still expect 18 characters, and any STRLEN checks against 18."},
    {"id": "vbuk", "topics": "VBUK VBUP status tables SD delivery billing",
     "text": "VBUK and VBUP are gone in S/4HANA. Header and item status fields moved onto VBAK/VBAP and "
             "LIKP/LIPS. There is no mechanical rename: map each field individually, and note that "
             "header-level status aggregation changed shape. Reference: SAP Note 2258563."},
    {"id": "mb11", "topics": "MB11 MIGO goods movement transaction BDC",
     "text": "MB11 does not exist in S/4HANA. MIGO replaces it, but the screen sequence is different, so a "
             "CALL TRANSACTION swap is not enough: rebuild the BDC field assignments and SET PARAMETER "
             "values against the MIGO flow and re-test."},
    {"id": "bseg", "topics": "BSEG ACDOCA universal journal FI accounting",
     "text": "BSEG is a cluster table with no 1:1 successor. Read ACDOCA (or the released CDS view over it) "
             "instead. Keys and field semantics differ for every caller, so this needs the accounting owner, "
             "not a text substitution."},
    {"id": "syntax740", "topics": "ABAP 7.40 syntax modern MOVE COMPUTE DESCRIBE CONSTRUCTOR VALUE REDUCE string template inline",
     "text": "Modern ABAP: inline declarations DATA(...), string templates |{ var }|, constructor "
             "expressions VALUE/REDUCE/COND/SWITCH/NEW, and ABAP SQL with @-escapes. MOVE becomes =, "
             "COMPUTE disappears, DESCRIBE TABLE LINES becomes lines( ), CONCATENATE becomes && or |...|, "
             "and MOVE-CORRESPONDING becomes CORRESPONDING #( ). All are behaviour-preserving for "
             "elementary and structured operands."},
    {"id": "headerline", "topics": "HEADER LINE OCCURS TABLES obsolete internal table",
     "text": "Internal tables with header lines (WITH HEADER LINE, OCCURS) are obsolete and forbidden in "
             "ABAP for Cloud Development. Fixing them is structural: split the table from its work area and "
             "rewrite every implicit table-field access into an explicit work-area field. Never do this as a "
             "single-statement substitution."},
    {"id": "cloud", "topics": "ABAP Cloud restricted language version clean core released API",
     "text": "ABAP for Cloud Development is a restricted language version plus a released-API check. "
             "Forbidden: reports and list processing (WRITE), dynpro, file system access (OPEN/READ DATASET), "
             "EXIT FROM SQL, CALL 'C_FUNCTION', SYSTEM CALL, and obsolete statements (COMPUTE, MOVE, TABLES, "
             "DESCRIBE, SEARCH, EXPORT TO MEMORY). Check readiness with ATC variant ABAP_CLOUD_READINESS; "
             "the language version is set per object in ADT."},
    {"id": "select", "topics": "SELECT ORDER BY performance HANA deterministic",
     "text": "An unordered SELECT * FROM ... INTO TABLE is non-deterministic once pushed to HANA and is "
             "flagged by ATC (SELECT_ORDER). ORDER BY PRIMARY KEY is the conservative fix, valid only for "
             "transparent tables, and it can change the order downstream logic relied on — review it."},
    {"id": "naming", "topics": "naming convention prefix Z Y package object name",
     "text": "Custom objects use the Z namespace (Y is reserved for the customer namespace in some "
             "landscapes). Program Z<MODULE>_<PURPOSE>, class ZCL_<AREA>_<PURPOSE>, function group "
             "Z<AREA>_FG, table ZT<AREA>. Maximum 30 characters for most repository objects."},
    {"id": "atc", "topics": "ATC readiness check variant quick fix S4HANA_READINESS",
     "text": "Run the S/4HANA readiness checks with ATC from a central check system (variant such as "
             "S4HANA_READINESS_2023/2025). Per object, findings that carry a quick fix are marked with a "
             "light bulb in ADT; SAP states deterministic quick fixes cover roughly 40–60% of typical cases. "
             "The rest is manual work guided by the simplification item and its SAP Note."},
    {"id": "rap", "topics": "RAP ABAP RESTful programming model CDS behavior implementation",
     "text": "For new transactional UI-facing objects on S/4HANA, use RAP: CDS view entities for the data "
             "model, behavior definitions for actions, and service definitions/exposures for OData. Classical "
             "module pools and ALV reports remain valid for on-premise internal tools but are not cloud-ready."},
]

TOOLS = [
    {
        "name": "search_abap_reference",
        "description": "Search the curated S/4HANA ABAP reference base (simplification items, removed "
                       "tables, modern syntax, clean core rules). Returns matching entries with their notes.",
        "inputSchema": {
            "type": "object",
            "properties": {"query": {"type": "string", "description": "topic, table or statement to look up"}},
            "required": ["query"],
        },
    },
    {
        "name": "check_object_naming",
        "description": "Validate a proposed ABAP object name against the Z/Y namespace and length rules.",
        "inputSchema": {
            "type": "object",
            "properties": {"name": {"type": "string"}},
            "required": ["name"],
        },
    },
]


def search(query: str) -> str:
    terms = [t for t in re.split(r"[^a-z0-9_]+", (query or "").lower()) if len(t) > 2]
    scored = []
    for entry in KB:
        hay = (entry["topics"] + " " + entry["text"]).lower()
        score = sum(hay.count(t) for t in terms)
        if score:
            scored.append((score, entry))
    if not scored:
        return "No reference entry matched. Answer from general ABAP knowledge and mark it as unverified."
    scored.sort(key=lambda x: -x[0])
    out = []
    for score, e in scored[:3]:
        out.append(f"[{e['id']}] {e['text']}")
    return "\n\n".join(out)


def check_naming(name: str) -> str:
    n = (name or "").strip().upper()
    issues = []
    if not n:
        return json.dumps({"valid": False, "issues": ["empty name"]})
    if not (n.startswith("Z") or n.startswith("Y")):
        issues.append("must use the Z (or Y) customer namespace")
    if len(n) > 30:
        issues.append(f"length {len(n)} exceeds 30 characters")
    if not re.fullmatch(r"[A-Z][A-Z0-9_]*", n):
        issues.append("only A-Z, 0-9 and underscore are allowed; must start with a letter")
    return json.dumps({"valid": not issues, "name": n, "issues": issues,
                       "hint": "Program Z<MODULE>_<PURPOSE>, class ZCL_<AREA>_<PURPOSE>"})


def call_tool(name, args):
    if name == "search_abap_reference":
        return search(str(args.get("query", "")))
    if name == "check_object_naming":
        return check_naming(str(args.get("name", "")))
    raise KeyError(name)


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *a):
        print("mcp:", fmt % a, flush=True)

    def _send(self, code, payload):
        body = json.dumps(payload).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Mcp-Session-Id", "abap-knowledge-1")
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        if not self.path.rstrip("/").endswith("mcp"):
            self._send(404, {"error": "not found"})
            return
        length = int(self.headers.get("Content-Length", 0))
        try:
            req = json.loads(self.rfile.read(length) or b"{}")
        except json.JSONDecodeError:
            self._send(400, {"jsonrpc": "2.0", "error": {"code": -32700, "message": "parse error"}, "id": None})
            return

        method = req.get("method")
        rid = req.get("id")

        if method == "notifications/initialized":
            self.send_response(204)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return

        if method == "initialize":
            result = {
                "protocolVersion": req.get("params", {}).get("protocolVersion", "2025-06-18"),
                "capabilities": {"tools": {"listChanged": False}},
                "serverInfo": {"name": "abap-knowledge", "version": "1.0.0"},
            }
        elif method == "tools/list":
            result = {"tools": TOOLS}
        elif method == "tools/call":
            params = req.get("params", {})
            try:
                text = call_tool(params.get("name"), params.get("arguments") or {})
                result = {"content": [{"type": "text", "text": text}], "isError": False}
            except KeyError:
                result = {"content": [{"type": "text", "text": f"unknown tool {params.get('name')}"}], "isError": True}
        elif method == "ping":
            result = {}
        else:
            self._send(200, {"jsonrpc": "2.0", "id": rid,
                             "error": {"code": -32601, "message": f"unknown method {method}"}})
            return

        self._send(200, {"jsonrpc": "2.0", "id": rid, "result": result})

    def do_GET(self):
        self._send(200, {"server": "abap-knowledge", "tools": [t["name"] for t in TOOLS]})


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--port", type=int, default=8099)
    args = ap.parse_args()
    srv = ThreadingHTTPServer(("0.0.0.0", args.port), Handler)
    print(f"abap-knowledge MCP server on http://localhost:{args.port}/mcp", flush=True)
    srv.serve_forever()
