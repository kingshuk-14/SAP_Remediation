#!/usr/bin/env python3
"""Verification harness for the SAP MCP server.

Speaks the real protocol on both transports — a line-delimited JSON-RPC client over stdio, and
a Streamable HTTP client with Mcp-Session-Id — and asserts the tool results are non-empty and
carry the expected shape. This is the same handshake Claude and ABAP Co-Pilot perform.

    python3 test_client.py            # both transports, demo mode
"""

from __future__ import annotations

import json
import os
import subprocess
import sys
import time
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
PY = sys.executable
PASS, FAIL = [], []


def check(label: str, ok: bool, detail: str = "") -> None:
    (PASS if ok else FAIL).append(label)
    print(f"  {'PASS' if ok else 'FAIL'}  {label}" + (f"  — {detail}" if detail else ""))


# --------------------------------------------------------------------------- stdio

def test_stdio() -> None:
    print("\n[1] stdio transport (Claude Desktop / Claude Code)")
    env = dict(os.environ, SAP_MODE="demo")
    proc = subprocess.Popen([PY, os.path.join(HERE, "server.py"), "--transport", "stdio"],
                            stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                            text=True, bufsize=1, env=env)
    nid = [0]

    def rpc(method, params=None, notify=False):
        msg = {"jsonrpc": "2.0", "method": method}
        if params is not None:
            msg["params"] = params
        if not notify:
            nid[0] += 1
            msg["id"] = nid[0]
        proc.stdin.write(json.dumps(msg) + "\n")
        proc.stdin.flush()
        if notify:
            return None
        line = proc.stdout.readline()
        if not line:
            stderr = proc.stderr.read(2000)
            raise RuntimeError(f"no response to {method}; stderr={stderr}")
        return json.loads(line)

    init = rpc("initialize", {"protocolVersion": "2025-06-18", "capabilities": {},
                              "clientInfo": {"name": "test", "version": "1"}})
    res = init.get("result", {})
    check("initialize returns protocolVersion", bool(res.get("protocolVersion")), res.get("protocolVersion", ""))
    check("serverInfo name is abap-copilot-sap", res.get("serverInfo", {}).get("name") == "abap-copilot-sap")
    check("capabilities advertise tools", "tools" in res.get("capabilities", {}))

    rpc("notifications/initialized", {}, notify=True)

    tl = rpc("tools/list")["result"]["tools"]
    check("tools/list returns 7 tools", len(tl) == 7, f"{len(tl)} tools")
    names = {t["name"] for t in tl}
    check("search_sap_reference advertised (grounding tool)", "search_sap_reference" in names)

    def call(name, args):
        r = rpc("tools/call", {"name": name, "arguments": args})["result"]
        text = "".join(c.get("text", "") for c in r.get("content", []))
        return r.get("isError", False), text

    err, text = call("get_sap_system", {})
    check("get_sap_system reports demo mode", not err and "DEMO FIXTURES" in text)

    err, text = call("search_sap_objects", {"query": "goods movement"})
    check("search_sap_objects finds ZMM objects", not err and "ZMM_GOODS_MOVEMENT" in text)

    err, text = call("read_abap_source", {"objectName": "ZSD_PRICING_AUDIT"})
    check("read_abap_source returns ABAP", not err and "REPORT zsd_pricing_audit" in text, f"{len(text)} chars")

    err, text = call("get_table_metadata", {"tableName": "EKPO"})
    check("get_table_metadata returns EKPO fields", not err and "ebeln" in text and "wemng" in text)

    err, text = call("run_atc_check", {"objects": ["ZSD_PRICING_AUDIT"]})
    ok = not err
    if ok:
        data = json.loads(text)
        ok = data["findingCount"] >= 3 and data["findings"][0]["checkId"] == "KONV"
    check("run_atc_check returns structured findings", ok, f"{len(text)} chars")

    err, text = call("search_sap_reference", {"query": "report on EKKO and EKPO open purchase orders"})
    check("search_sap_reference grounds with table metadata",
          not err and "EKKO" in text and "ebeln" in text, f"{len(text)} chars")

    err, text = call("read_abap_source", {"objectName": "Z_DOES_NOT_EXIST"})
    check("unknown object returns isError, not silence", err and "no source" in text.lower())

    proc.stdin.close()
    proc.wait(timeout=10)
    check("stdio process exits cleanly", proc.returncode == 0, f"rc={proc.returncode}")


# --------------------------------------------------------------------------- http

def test_http(port: int = 0) -> None:
    print("\n[2] Streamable HTTP transport (ABAP Co-Pilot backend)")
    import socket
    if not port:
        with socket.socket() as s0:
            s0.bind(("127.0.0.1", 0))
            port = s0.getsockname()[1]
    env = dict(os.environ, SAP_MODE="demo")
    proc = subprocess.Popen([PY, os.path.join(HERE, "server.py"), "--transport", "http",
                             "--port", str(port), "--host", "127.0.0.1"],
                            stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, env=env)
    base = f"http://127.0.0.1:{port}"
    for _ in range(60):
        try:
            with urllib.request.urlopen(base + "/health", timeout=1) as r:
                health = json.load(r)
            break
        except Exception:
            time.sleep(0.25)
    else:
        proc.kill()
        raise RuntimeError("HTTP server did not start: " + proc.stderr.read().decode()[:500])

    check("/health reports ok", health.get("status") == "ok", f"{health.get('tools')} tools")
    check("/health reports demo sap", health.get("sap", {}).get("demo") is True)

    def post(msg, sid=None):
        data = json.dumps(msg).encode()
        req = urllib.request.Request(base + "/mcp", data=data, method="POST",
                                     headers={"Content-Type": "application/json",
                                              "Accept": "application/json, text/event-stream",
                                              **({"Mcp-Session-Id": sid} if sid else {})})
        with urllib.request.urlopen(req, timeout=30) as r:
            body = r.read()
            # A notification is answered 202 with no body — that is correct, not a failure.
            return (json.loads(body) if body.strip() else {}), r.headers.get("Mcp-Session-Id")

    init, sid = post({"jsonrpc": "2.0", "id": 1, "method": "initialize",
                      "params": {"protocolVersion": "2025-06-18", "capabilities": {},
                                 "clientInfo": {"name": "test", "version": "1"}}})
    check("initialize issues Mcp-Session-Id", bool(sid), sid or "")
    post({"jsonrpc": "2.0", "method": "notifications/initialized"}, sid)

    tl, _ = post({"jsonrpc": "2.0", "id": 2, "method": "tools/list"}, sid)
    check("session-scoped tools/list works", len(tl["result"]["tools"]) == 7)

    r, _ = post({"jsonrpc": "2.0", "id": 3, "method": "tools/call",
                 "params": {"name": "search_sap_reference",
                            "arguments": {"query": "ACDOCA reconciliation"}}}, sid)
    text = r["result"]["content"][0]["text"]
    check("tools/call over HTTP returns grounding", ("ACDOCA" in text) and not r["result"]["isError"],
          f"{len(text)} chars")

    proc.terminate()
    proc.wait(timeout=10)
    check("HTTP server stops", proc.returncode is not None, f"rc={proc.returncode}")


def main() -> int:
    print("SAP MCP server — protocol verification")
    test_stdio()
    test_http()
    print(f"\n{len(PASS)} passed, {len(FAIL)} failed")
    if FAIL:
        print("failed:", ", ".join(FAIL))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
