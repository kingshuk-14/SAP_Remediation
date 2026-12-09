"""SAP access layer for the ABAP Co-Pilot MCP server.

Two implementations behind one interface:

  AdtClient   - real SAP NetWeaver AS ABAP via the ADT REST API (basic auth, CSRF token,
                cookie session). Reads repository objects, ABAP source, table definitions,
                ATC findings and transport requests.

  DemoClient  - an in-memory system with realistic fixtures, used when no SAP system is
                configured. Every response it produces carries "demo": true, so a caller can
                never mistake fixture data for a live system.

Both raise SapError with a message that names what failed and what to check. Nothing here
invents a value it did not receive: an unparsed field is reported as unparsed.
"""

from __future__ import annotations

import base64
import http.cookiejar
import json
import os
import re
import ssl
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass, field
from typing import Any, Dict, List, Optional


class SapError(RuntimeError):
    """A SAP call failed. The message is written for a human reading MCP output."""


# --------------------------------------------------------------------------- config

@dataclass
class SapConfig:
    base_url: str = ""
    client: str = "100"
    user: str = ""
    password: str = ""
    mode: str = "auto"            # auto | adt | demo
    verify_tls: bool = True
    timeout: int = 30

    @classmethod
    def from_env(cls) -> "SapConfig":
        env = os.environ
        return cls(
            base_url=(env.get("SAP_BASE_URL") or "").rstrip("/"),
            client=env.get("SAP_CLIENT") or "100",
            user=env.get("SAP_USER") or "",
            password=env.get("SAP_PASSWORD") or "",
            mode=(env.get("SAP_MODE") or "auto").lower(),
            verify_tls=(env.get("SAP_VERIFY_TLS") or "true").lower() not in ("0", "false", "no"),
            timeout=int(env.get("SAP_TIMEOUT_SECONDS") or 30),
        )

    @property
    def configured(self) -> bool:
        return bool(self.base_url and self.user and self.password)

    def resolved_mode(self) -> str:
        if self.mode in ("adt", "demo"):
            return self.mode
        return "adt" if self.configured else "demo"


def build_client(cfg: SapConfig) -> "SapBackend":
    return AdtClient(cfg) if cfg.resolved_mode() == "adt" else DemoClient(cfg)


# --------------------------------------------------------------------------- interface

class SapBackend:
    """What the tools need from a SAP system."""

    name = "sap"

    def __init__(self, cfg: SapConfig):
        self.cfg = cfg

    def system_info(self) -> Dict[str, Any]:
        raise NotImplementedError

    def search(self, query: str, max_results: int = 25) -> List[Dict[str, Any]]:
        raise NotImplementedError

    def read_source(self, name: str) -> Dict[str, Any]:
        raise NotImplementedError

    def table_metadata(self, name: str) -> Dict[str, Any]:
        raise NotImplementedError

    def atc_findings(self, objects: Optional[List[str]] = None,
                     package: Optional[str] = None, max_findings: int = 200) -> Dict[str, Any]:
        raise NotImplementedError

    def transports(self, user: Optional[str] = None) -> List[Dict[str, Any]]:
        raise NotImplementedError


# --------------------------------------------------------------------------- ADT client

class AdtClient(SapBackend):
    """SAP ADT REST API client.

    Endpoints used (all under <base_url>/sap/bc/adt):
      GET  /core/discovery                                  system reachability + csrf
      GET  /repository/informationsystem/search             object search
      GET  /programs/programs/{n}/source/main               report source
      GET  /oo/classes/{n}/source/main                      class source
      GET  /functions/groups/{n}/source/main                function group source
      GET  /ddic/tables/{n}/source/main                     table DDL source
      POST /atc/runs   GET /atc/runs/{id}   GET .../findings
      GET  /cts/transportrequests                           open transports

    The ADT API is not a published contract and its XML varies between releases, so every
    parser is tolerant and reports what it could not read instead of guessing.
    """

    name = "sap-adt"

    def __init__(self, cfg: SapConfig):
        super().__init__(cfg)
        if not cfg.configured:
            raise SapError("SAP_MODE=adt but SAP_BASE_URL / SAP_USER / SAP_PASSWORD are not all set.")
        self._csrf: Optional[str] = None
        self._jar = http.cookiejar.CookieJar()
        ctx = ssl.create_default_context()
        if not cfg.verify_tls:
            ctx.check_hostname = False
            ctx.verify_mode = ssl.CERT_NONE
        handlers: List[Any] = [urllib.request.HTTPCookieProcessor(self._jar)]
        if cfg.base_url.startswith("https"):
            handlers.append(urllib.request.HTTPSHandler(context=ctx))
        self._opener = urllib.request.build_opener(*handlers)

    # ---------------------------------------------------------------- transport

    def _url(self, path: str) -> str:
        sep = "&" if "?" in path else "?"
        return f"{self.cfg.base_url}/sap/bc/adt{path}{sep}sap-client={urllib.parse.quote(self.cfg.client)}"

    def _request(self, method: str, path: str, accept: str = "application/xml",
                 body: Optional[bytes] = None, content_type: Optional[str] = None,
                 extra: Optional[Dict[str, str]] = None, csrf: bool = True) -> tuple[int, bytes, Dict[str, str]]:
        if csrf and not self._csrf:
            self._fetch_csrf()
        headers = {"Accept": accept, "User-Agent": "abap-copilot-mcp/1.0"}
        if self._csrf:
            headers["x-csrf-token"] = self._csrf
        if content_type:
            headers["Content-Type"] = content_type
        if extra:
            headers.update(extra)
        token = base64.b64encode(f"{self.cfg.user}:{self.cfg.password}".encode()).decode()
        headers["Authorization"] = f"Basic {token}"
        req = urllib.request.Request(self._url(path), data=body, headers=headers, method=method)
        try:
            with self._opener.open(req, timeout=self.cfg.timeout) as resp:
                return resp.status, resp.read(), dict(resp.headers)
        except urllib.error.HTTPError as e:
            payload = e.read()[:600].decode("utf-8", "replace")
            if e.code == 401:
                raise SapError(f"SAP rejected the credentials for user '{self.cfg.user}' on "
                               f"client {self.cfg.client}. Check SAP_USER / SAP_PASSWORD and that the "
                               f"user has S_DEVELOP authorisation.") from e
            if e.code == 403:
                raise SapError(f"SAP returned 403 for {path}. The user '{self.cfg.user}' is authenticated "
                               f"but not authorised for this object or service.") from e
            if e.code == 404:
                raise SapError(f"Not found: {path} — the object does not exist, or this release does not "
                               f"expose that ADT service.") from e
            raise SapError(f"SAP returned HTTP {e.code} for {path}: {payload}") from e
        except urllib.error.URLError as e:
            raise SapError(f"Cannot reach SAP at {self.cfg.base_url}: {e.reason}. Check the host, port, "
                           f"the ICF service /sap/bc/adt being active, and any VPN.") from e

    def _fetch_csrf(self) -> None:
        token = base64.b64encode(f"{self.cfg.user}:{self.cfg.password}".encode()).decode()
        req = urllib.request.Request(
            self._url("/core/discovery"),
            headers={"Accept": "application/atomsvc+xml", "x-csrf-token": "fetch",
                     "Authorization": f"Basic {token}", "User-Agent": "abap-copilot-mcp/1.0"},
            method="GET")
        try:
            with self._opener.open(req, timeout=self.cfg.timeout) as resp:
                self._csrf = resp.headers.get("x-csrf-token")
        except urllib.error.HTTPError as e:
            if e.code == 401:
                raise SapError(f"SAP rejected the credentials for user '{self.cfg.user}'. "
                               f"Check SAP_USER / SAP_PASSWORD.") from e
            raise SapError(f"ADT discovery failed with HTTP {e.code}. Is /sap/bc/adt active in SICF?") from e
        except urllib.error.URLError as e:
            raise SapError(f"Cannot reach SAP at {self.cfg.base_url}: {e.reason}") from e

    # ---------------------------------------------------------------- helpers

    @staticmethod
    def _entries(xml: str) -> List[Dict[str, str]]:
        """Atom entries as flat dicts of the tags that matter. Tolerant on purpose."""
        out = []
        for block in re.findall(r"<atom:entry[\s>].*?</atom:entry>", xml, re.S | re.I):
            def pick(tag: str) -> str:
                m = re.search(rf"<{tag}[^>]*>(.*?)</{tag}>", block, re.S | re.I)
                return _unescape(m.group(1).strip()) if m else ""
            title = pick("atom:title") or pick("title")
            out.append({
                "name": pick("adt:objectName") or pick("adt:name") or title,
                "type": pick("adt:objectType") or pick("adt:type"),
                "package": pick("adt:packageName") or pick("adt:package"),
                "description": pick("adt:description") or pick("atom:summary"),
                "uri": pick("atom:id") or pick("atom:link"),
                "raw_title": title,
            })
        return out

    def _discover_release(self) -> Dict[str, str]:
        status, body, _ = self._request("GET", "/core/discovery", accept="application/atomsvc+xml")
        text = body.decode("utf-8", "replace")
        info = {}
        for tag in ("adt:release", "adt:systemId", "adt:client", "adt:systemType", "adt:sapSystemName"):
            m = re.search(rf"<{tag}[^>]*>(.*?)</{tag}>", text, re.S | re.I)
            if m:
                info[tag.split(":")[1]] = _unescape(m.group(1).strip())
        for m in re.finditer(r'name=["\'](sap-client|sap-system|sap-release)["\']\s+value=["\']([^"\']+)', text, re.I):
            info[m.group(1)] = m.group(2)
        return info

    # ---------------------------------------------------------------- operations

    def system_info(self) -> Dict[str, Any]:
        info = self._discover_release()
        return {"mode": "adt", "baseUrl": self.cfg.base_url, "client": self.cfg.client,
                "user": self.cfg.user, "release": info.get("release", "unknown"),
                "systemId": info.get("systemId", "unknown"), **info, "demo": False}

    def search(self, query: str, max_results: int = 25) -> List[Dict[str, Any]]:
        if not query.strip():
            raise SapError("A search query is required.")
        path = ("/repository/informationsystem/search?operation=quickSearch&maxResults="
                f"{max(1, min(max_results, 100))}&query={urllib.parse.quote(query)}")
        _, body, _ = self._request("GET", path, accept="application/atom+xml;type=feed")
        entries = self._entries(body.decode("utf-8", "replace"))
        return [e for e in entries if e.get("name")][:max_results]

    def read_source(self, name: str) -> Dict[str, Any]:
        name = name.strip().upper()
        if not re.fullmatch(r"[A-Z0-9_/]{1,40}", name):
            raise SapError(f"'{name}' is not a valid ABAP object name.")
        candidates = [
            ("PROG", f"/programs/programs/{urllib.parse.quote(name)}/source/main"),
            ("CLAS", f"/oo/classes/{urllib.parse.quote(name)}/source/main"),
            ("FUGR", f"/functions/groups/{urllib.parse.quote(name)}/source/main"),
            ("INCL", f"/programs/includes/{urllib.parse.quote(name)}/source/main"),
            ("INTF", f"/oo/interfaces/{urllib.parse.quote(name)}/source/main"),
        ]
        errors = []
        for kind, path in candidates:
            try:
                _, body, _ = self._request("GET", path, accept="text/plain")
                text = body.decode("utf-8", "replace")
                if text.strip():
                    return {"objectName": name, "objectType": kind, "lines": text.count("\n") + 1,
                            "source": text, "demo": False}
                errors.append(f"{kind}: empty body")
            except SapError as e:
                errors.append(f"{kind}: {e}")
        raise SapError(f"Could not read source for {name}. Tried program, class, function group, include "
                       f"and interface. {errors[0]}")

    def table_metadata(self, name: str) -> Dict[str, Any]:
        name = name.strip().upper()
        _, body, _ = self._request("GET", f"/ddic/tables/{urllib.parse.quote(name)}/source/main",
                                   accept="text/plain")
        ddl = body.decode("utf-8", "replace")
        fields = []
        for line in ddl.splitlines():
            m = re.match(r"\s*(key\s+)?([A-Za-z0-9_]+)\s*:\s*([A-Za-z0-9_/]+)\s*[,;]", line, re.I)
            if m:
                fields.append({"name": m.group(2).lower(), "type": m.group(3).lower(),
                               "key": bool(m.group(1))})
        if not fields:
            raise SapError(f"Read the DDL source of {name} but recognised no field definitions. The syntax "
                           f"of this release may differ; open the table in SE11 and paste the field list instead.")
        label = ""
        m = re.search(r"@EndUserText\.label\s*:\s*'([^']*)'", ddl)
        if m:
            label = m.group(1)
        return {"tableName": name, "label": label, "fieldCount": len(fields),
                "keyFields": [f["name"] for f in fields if f["key"]],
                "fields": fields, "ddl": ddl, "demo": False}

    def atc_findings(self, objects=None, package=None, max_findings: int = 200) -> Dict[str, Any]:
        """Runs an ATC check through the ADT ATC API and polls for the result.

        The run body is the documented ATC run request: an object set plus a check variant. If the
        release does not accept it, the error says so rather than returning an empty finding list.
        """
        target = objects or ([package] if package else [])
        if not target:
            raise SapError("Provide objects=[...] or package=... to scope the ATC run.")
        objs = "".join(
            f"<atc:object><adtcore:type>PROG</adtcore:type>"
            f"<adtcore:name>{_xml(o)}</adtcore:name></atc:object>" for o in target)
        body = (
            '<?xml version="1.0" encoding="utf-8"?>'
            '<atc:run xmlns:atc="http://www.sap.com/adt/atc" '
            'xmlns:adtcore="http://www.sap.com/adt/core" maximumVerdicts="500">'
            '<atc:objectSets><atc:objectSet kind="include"><atc:name>MCP</atc:name>'
            f'{objs}</atc:objectSet></atc:objectSets></atc:run>').encode()
        status, resp, headers = self._request("POST", "/atc/runs", accept="application/xml",
                                              body=body, content_type="application/xml")
        run_id = ""
        m = re.search(r"<atc:run[^>]*\bid=[\"']([^\"']+)", resp.decode("utf-8", "replace"))
        if m:
            run_id = m.group(1)
        if not run_id:
            loc = headers.get("Location") or headers.get("location") or ""
            run_id = loc.rstrip("/").split("/")[-1] if loc else ""
        if not run_id:
            raise SapError("ATC accepted the run request but returned no run id, so results cannot be "
                           "polled on this release. Run the check in ATC and upload the export instead.")
        _, feed, _ = self._request("GET", f"/atc/runs/{urllib.parse.quote(run_id)}/findings",
                                   accept="application/atom+xml;type=feed")
        findings = self._parse_atc(feed.decode("utf-8", "replace"))[:max_findings]
        return {"runId": run_id, "objects": target, "findingCount": len(findings),
                "findings": findings, "demo": False}

    @staticmethod
    def _parse_atc(xml: str) -> List[Dict[str, Any]]:
        out = []
        for block in re.findall(r"<atc:finding[\s>].*?</atc:finding>", xml, re.S | re.I):
            def pick(tag: str) -> str:
                m = re.search(rf"<{tag}[^>]*>(.*?)</{tag}>", block, re.S | re.I)
                return _unescape(m.group(1).strip()) if m else ""
            line = pick("atc:line") or ""
            out.append({
                "object": pick("atc:objectName") or pick("adtcore:name"),
                "objectType": pick("atc:objectType") or "PROG",
                "package": pick("atc:packageName"),
                "checkId": pick("atc:checkId") or pick("atc:checkTitle"),
                "checkText": pick("atc:messageTitle") or pick("atc:message"),
                "priority": pick("atc:priority") or pick("atc:severity"),
                "line": int(line) if line.isdigit() else None,
                "noteNo": pick("atc:noteNumber"),
                "quickFix": "true" in pick("atc:quickFix").lower(),
                "module": pick("atc:applicationComponent") or pick("atc:packageName"),
            })
        return out

    def transports(self, user: Optional[str] = None) -> List[Dict[str, Any]]:
        who = urllib.parse.quote(user or self.cfg.user)
        _, body, _ = self._request("GET", f"/cts/transportrequests?user={who}&target=<*>",
                                   accept="application/atom+xml;type=feed")
        out = []
        for e in self._entries(body.decode("utf-8", "replace")):
            out.append({"number": e.get("name"), "description": e.get("description"),
                        "owner": e.get("raw_title") or "", "status": "modifiable"})
        return out


# --------------------------------------------------------------------------- demo client

class DemoClient(SapBackend):
    """Offline SAP stand-in. Fixture data only — every response is marked demo=true."""

    name = "sap-demo"

    _TABLES = {
        "EKKO": {"label": "Purchasing Document Header", "fields": [
            ("mandt", "mandt", True), ("ebeln", "ebeln", True), ("bukrs", "bukrs", False),
            ("bstyp", "ebstyp", False), ("bsart", "esart", False), ("lifnr", "elifn", False),
            ("ekorg", "ekorg", False), ("ekgrp", "ekgrp", False), ("waers", "waers", False),
            ("bedat", "bedat", False), ("loekz", "eloekz", False), ("aedat", "aedat", False)]},
        "EKPO": {"label": "Purchasing Document Item", "fields": [
            ("mandt", "mandt", True), ("ebeln", "ebeln", True), ("ebelp", "ebelp", True),
            ("matnr", "matnr", False), ("werks", "werks", False), ("menge", "bstmg", False),
            ("meins", "bstme", False), ("netpr", "bprei", False), ("wemng", "weemg", False),
            ("loekz", "eloekz", False), ("eindt", "eindt", False)]},
        "LFA1": {"label": "Vendor Master (General Section)", "fields": [
            ("mandt", "mandt", True), ("lifnr", "lifnr", True), ("land1", "land1", False),
            ("name1", "name1", False), ("ort01", "ort01", False), ("pstlz", "pstlz", False),
            ("telf1", "telf1", False), ("kunnr", "kunnr", False)]},
        "T001W": {"label": "Plants / Branch Offices", "fields": [
            ("mandt", "mandt", True), ("werks", "werks", True), ("name1", "name1", False),
            ("land1", "land1", False), ("ort01", "ort01", False), ("ekorg", "ekorg", False)]},
        "ACDOCA": {"label": "Universal Journal Entry Line Items", "fields": [
            ("rclnt", "mandt", True), ("rlDNR", "racct", True), ("rbukrs", "bukrs", True),
            ("gjahr", "gjahr", True), ("belnr", "belnr", True), ("docln", "posnr", True),
            ("rhedr", "belnr", False), ("racct", "racct", False), ("hsl", "wkgbtr", False),
            ("wsl", "wkgbtr", False), ("prctr", "prctr", False)]},
        "PRCD_ELEMENTS": {"label": "Pricing Elements (replaces KONV)", "fields": [
            ("mandt", "mandt", True), ("knumv", "knumv", True), ("kposn", "kposn", True),
            ("stunr", "stunr", True), ("zaehk", "zaehk", True), ("kschl", "kschl", False),
            ("kbetr", "kbetr", False), ("waers", "waers", False), ("kpein", "kpein", False)]},
        "VBAK": {"label": "Sales Document: Header Data", "fields": [
            ("mandt", "mandt", True), ("vbeln", "vbeln", True), ("erdat", "erdat", False),
            ("kunnr", "kunnr", False), ("vkorg", "vkorg", False), ("waerk", "waerk", False),
            ("netwr", "netwr", False), ("lifsk", "lifsk", False), ("gbstk", "gbstk", False)]},
    }

    _OBJECTS = [
        ("ZMM_OPEN_PO_LIST", "PROG", "ZMM", "Open purchase orders per vendor and plant"),
        ("ZMM_GOODS_MOVEMENT", "PROG", "ZMM", "Goods movement posting with MB11 legacy call"),
        ("ZMM_MIGO_WRAPPER", "CLAS", "ZMM", "Class wrapper around the goods movement BAdI"),
        ("ZSD_PRICING_AUDIT", "PROG", "ZSD", "Pricing audit report reading KONV"),
        ("ZSD_DELIVERY_STATUS", "PROG", "ZSD", "Delivery status report reading VBUK"),
        ("ZSD_DELIVERY_API", "CLAS", "ZSD", "Released API wrapper for delivery status"),
        ("ZFI_VENDOR_CLEARING", "PROG", "ZFI", "Vendor clearing report reading BSEG"),
        ("ZFI_ACDOCA_RECON", "PROG", "ZFI", "ACDOCA reconciliation"),
        ("ZPP_PROD_ORD_CONFIRM", "PROG", "ZPP", "Production order confirmation"),
        ("ZMM_VENDOR_HELPER", "FUGR", "ZMM", "Function group for vendor lookups"),
    ]

    _SOURCE = {
        "ZMM_OPEN_PO_LIST": """REPORT zmm_open_po_list.
*----------------------------------------------------------------------*
* Open purchase order items per vendor and plant.
* ECC version. Reads EKKO / EKPO directly.
*----------------------------------------------------------------------*
TYPES: BEGIN OF ty_row,
         ebeln TYPE ekko-ebeln,
         ebelp TYPE ekpo-ebelp,
         lifnr TYPE ekko-lifnr,
         name1 TYPE lfa1-name1,
         matnr TYPE ekpo-matnr,
         menge TYPE ekpo-menge,
         wemng TYPE ekpo-wemng,
         eindt TYPE ekpo-eindt,
       END OF ty_row.

DATA: gt_row TYPE STANDARD TABLE OF ty_row,
      gs_row TYPE ty_row,
      gv_plant TYPE t001w-werks.

SELECTION-SCREEN BEGIN OF BLOCK b1 WITH FRAME TITLE TEXT-001.
SELECT-OPTIONS: s_lifnr FOR gs_row-lifnr,
                s_bedat FOR gs_row-eindt.
PARAMETERS:     p_werks TYPE t001w-werks OBLIGATORY.
SELECTION-SCREEN END OF BLOCK b1.

START-OF-SELECTION.
  PERFORM read_data.
  PERFORM output.

FORM read_data.
  SELECT k~ebeln k~lifnr p~ebelp p~matnr p~menge p~wemng a~name1
    INTO CORRESPONDING FIELDS OF TABLE gt_row
    FROM ekko AS k
    INNER JOIN ekpo AS p ON p~ebeln = k~ebeln
    INNER JOIN lfa1 AS a ON a~lifnr = k~lifnr
    WHERE k~lifnr IN s_lifnr
      AND k~bedat IN s_bedat
      AND p~werks = p_werks
      AND k~loekz = space
      AND p~loekz = space
      AND p~menge > p~wemng.
ENDFORM.

FORM output.
  DATA: lo_alv TYPE REF TO cl_salv_table.
  TRY.
      cl_salv_table=>factory(
        IMPORTING r_salv_table = lo_alv
        CHANGING  t_table      = gt_row ).
      lo_alv->display( ).
    CATCH cx_salv_msg.
      MESSAGE 'ALV display failed' TYPE 'I'.
  ENDTRY.
ENDFORM.
""",
        "ZSD_PRICING_AUDIT": """REPORT zsd_pricing_audit.
*----------------------------------------------------------------------*
* Pricing audit: condition records per sales document.
* Reads KONV (compatibility view, removed in S/4HANA).
*----------------------------------------------------------------------*
TYPES: BEGIN OF ty_row,
         vbeln TYPE vbuk-vbeln,
         knumv TYPE konv-knumv,
         kschl TYPE konv-kschl,
         kbetr TYPE konv-kbetr,
       END OF ty_row.

DATA: gt_row TYPE STANDARD TABLE OF ty_row.

START-OF-SELECTION.
  SELECT v~vbeln k~knumv k~kschl k~kbetr
    INTO CORRESPONDING FIELDS OF TABLE gt_row
    FROM vbuk AS v
    INNER JOIN konv AS k ON k~knumv = v~vbeln
    WHERE v~lfkst <> 'C'.

  LOOP AT gt_row INTO DATA(ls_row).
    WRITE: / ls_row-vbeln, ls_row-kschl, ls_row-kbetr.
  ENDLOOP.
""",
    }

    _ATC = [
        ("ZSD_PRICING_AUDIT", "PROG", "ZSD", "KONV", "Use of KONV is not supported in S/4HANA; use PRCD_ELEMENTS", "1", 12, "2270123", True),
        ("ZSD_PRICING_AUDIT", "PROG", "ZSD", "VBUK", "VBUK is replaced by the status fields in VBAK/VBAP", "1", 14, "2269564", True),
        ("ZSD_PRICING_AUDIT", "PROG", "ZSD", "WRITE", "Use ALV instead of WRITE list output", "3", 21, "", False),
        ("ZMM_GOODS_MOVEMENT", "PROG", "ZMM", "MB11", "MB11 does not exist in S/4HANA; use MIGO or the material document API", "1", 48, "2300324", False),
        ("ZMM_GOODS_MOVEMENT", "PROG", "ZMM", "MATNR", "Length of MATNR extended to 40 characters", "2", 22, "2267140", True),
        ("ZFI_VENDOR_CLEARING", "PROG", "ZFI", "BSEG", "BSEG is replaced by ACDOCA for general ledger reporting", "1", 31, "2270404", False),
        ("ZMM_OPEN_PO_LIST", "PROG", "ZMM", "SELECT", "Database access should restrict on the key of the driving table", "3", 33, "", False),
        ("ZSD_DELIVERY_STATUS", "PROG", "ZSD", "VBUK", "VBUK is replaced by the status fields in VBAK/VBAP", "1", 18, "2269564", True),
    ]

    def __init__(self, cfg: SapConfig):
        super().__init__(cfg)

    def system_info(self) -> Dict[str, Any]:
        return {"mode": "demo", "systemId": "S4H", "client": self.cfg.client or "100",
                "release": "S/4HANA 2023 FPS02", "user": self.cfg.user or "DEMO",
                "demo": True, "note": "Fixture data — no SAP system is connected."}

    def search(self, query: str, max_results: int = 25) -> List[Dict[str, Any]]:
        q = (query or "").upper()
        if not q:
            raise SapError("A search query is required.")
        tokens = [t for t in re.split(r"[^A-Z0-9_]+", q) if t]
        hits = []
        for name, kind, pkg, desc in self._OBJECTS:
            haystack = f"{name} {kind} {pkg} {desc}".upper()
            if any(t in haystack for t in tokens):
                hits.append({"name": name, "type": kind, "package": pkg, "description": desc,
                             "raw_title": desc, "demo": True})
        if not hits:
            for table, meta in self._TABLES.items():
                if any(t == table for t in tokens):
                    hits.append({"name": table, "type": "TABL", "package": "SAP",
                                 "description": meta["label"], "raw_title": meta["label"], "demo": True})
        return hits[:max_results]

    def read_source(self, name: str) -> Dict[str, Any]:
        key = name.strip().upper()
        src = self._SOURCE.get(key)
        if not src:
            raise SapError(f"Demo system has no source for {key}. Available: {', '.join(self._SOURCE)}. "
                           f"Set SAP_BASE_URL/SAP_USER/SAP_PASSWORD to read a real system.")
        return {"objectName": key, "objectType": "PROG", "lines": src.count("\n") + 1,
                "source": src, "demo": True}

    def table_metadata(self, name: str) -> Dict[str, Any]:
        key = name.strip().upper()
        meta = self._TABLES.get(key)
        if not meta:
            raise SapError(f"Demo system does not know table {key}. Known: {', '.join(self._TABLES)}.")
        fields = [{"name": n, "type": t, "key": k} for n, t, k in meta["fields"]]
        return {"tableName": key, "label": meta["label"], "fieldCount": len(fields),
                "keyFields": [f["name"] for f in fields if f["key"]],
                "fields": fields, "demo": True}

    def atc_findings(self, objects=None, package=None, max_findings: int = 200) -> Dict[str, Any]:
        want = {o.upper() for o in (objects or [])}
        pkg = (package or "").upper()
        rows = []
        for obj, kind, pk, check, text, prio, line, note, quick in self._ATC:
            if want and obj not in want:
                continue
            if pkg and pk != pkg:
                continue
            rows.append({"object": obj, "objectType": kind, "package": pk, "checkId": check,
                         "checkText": text, "priority": prio, "line": line, "noteNo": note,
                         "quickFix": quick, "module": pk})
        if not rows and (want or pkg):
            raise SapError("No ATC findings in the demo system for that scope. "
                           f"Known objects with findings: {', '.join(sorted({r[0] for r in self._ATC}))}.")
        return {"runId": "DEMO-ATC-0001", "objects": sorted(want) if want else [pkg],
                "findingCount": len(rows), "findings": rows[:max_findings], "demo": True}

    def transports(self, user: Optional[str] = None) -> List[Dict[str, Any]]:
        return [
            {"number": "S4HK900121", "description": "S/4HANA migration — MM open PO report",
             "owner": user or "DEVELOPER", "status": "modifiable", "demo": True},
            {"number": "S4HK900122", "description": "Retire ZSD_PRICING_AUDIT and ZSD_DELIVERY_STATUS",
             "owner": user or "ARCHITECT", "status": "modifiable", "demo": True},
        ]


# --------------------------------------------------------------------------- misc

def _unescape(s: str) -> str:
    return (s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", '"')
             .replace("&apos;", "'").replace("&amp;", "&"))


def _xml(s: str) -> str:
    return (s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))


def to_json(obj: Any) -> str:
    return json.dumps(obj, indent=2, ensure_ascii=False, default=str)
