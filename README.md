# S/4HANA ABAP Remediation Command Center — Phase 1 (React + Spring Boot)

A full-stack, single-deployable application that tracks SAP ECC → S/4HANA (RISE) custom code
remediation through a **manual import / export** workflow. There is **no live SAP connection**:
ATC exports and ABAP sources are uploaded by a person, and approved artifacts leave as a ZIP for
abapGit or a transport of copies.

```
frontend/   React 18 + Vite client
backend/    Spring Boot 3.3 / Java 21 API, H2 persistence
Dockerfile  multi-stage build (node → maven → jre)
```

## Run it

```bash
# one command: builds the client, bakes it into the jar, starts on :8080
./build.sh

# or with Docker
docker compose up --build
```

Open <http://localhost:8080>. The sample programme (268 objects across 8 modules, 12 impediments,
3 workbench files) seeds itself on first start, so every screen is populated immediately. Finding
counts are derived from the module plans, never hard-coded — read them from `/api/dashboard`.

Development with hot reload:

```bash
cd backend && mvn spring-boot:run          # :8080
cd frontend && npm install && npm run dev  # :5173, proxies /api to :8080
```

## What the API does

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/dashboard` | KPIs, module rows, pipeline, readiness, top items, next actions |
| GET | `/api/meta` | Dataset, target release, counts, last export |
| GET | `/api/findings?q&pri&module` | Findings register with filters |
| GET | `/api/impediments?severity&status&module` | Risk register |
| POST | `/api/impediments/{id}/cycle` | open → mitigating → resolved → open |
| GET | `/api/artifacts` | Workbench file rail with status |
| GET | `/api/artifacts/{id}` | ECC source, current remediated code, notes |
| PUT | `/api/artifacts/{id}/source` | Save edited source (invalidates any approval) |
| POST | `/api/artifacts/{id}/remediate` | Run the rule pack, return notes + line diff |
| POST | `/api/artifacts/{id}/approve` | Approve latest run, move module counts to "ready" |
| DELETE | `/api/artifacts/{id}/approve` | Withdraw from the package |
| GET | `/api/artifacts/{id}/download` | Single `.abap` file |
| POST | `/api/import/atc` | CSV / XLSX ATC export (multipart `file`) |
| POST | `/api/import/source` | `.abap`, `.txt` or `.zip` (multipart `files`) |
| POST | `/api/sample/reset` | Restore the deterministic sample programme |
| GET | `/api/export/package` | Approved remediation ZIP |
| GET | `/api/export/manifest` | Manifest JSON |
| GET | `/api/export/progress.csv` | Module status + open impediments |
| GET | `/api/export/impediments.csv` | Full risk register |
| GET | `/api/export/findings.csv` | Findings extract |
| GET | `/api/export/runbook.md` | Manual import runbook |

## Design decisions

**Workbench artifacts are real objects.** `ZSD_PRICING_AUDIT`, `ZSD_DELIVERY_STATUS` and
`ZMM_GOODS_MOVEMENT` are seeded as genuine Z-objects (forced to `REMEDIATED` by swapping with an
existing slot, so no total shifts) and carry the ATC findings their remediation notes address. That
is why the workbench's "findings covered" panel resolves to the same P1/P2 findings you see in the
register instead of an empty list.

**The server is the source of truth.** The React client holds no duplicated metrics: every card,
table and badge is derived from `DashboardService`, so an approval on one machine is visible to the
next reader after a refresh. That is the main reason this exists as a backend rather than the
original single-file app.

**Approval is the only transition that moves metrics.** Approving copies the latest run into
`artifact.remediatedSource` and marks it approved; the dashboard counts approved artifacts as
`ready` and removes them from `remediated`. Nothing else mutates module state, which keeps totals
from double counting.

**Remediation is deterministic.** `RemediationService` is a transparent regex rule pack, not a
model call. Untouched sample files return curated output so the diff reads like a real refactor;
edited or uploaded files go through the rules. Every note is typed `AUTO` or `REVIEW`, and a file
that matches nothing gets "no deterministic rule matched — manual assessment required" rather than
a false success.

**Parsing happens server-side.** CSV delimiter sniffing, XLSX via Apache POI, and ZIP via
`ZipInputStream` — no browser API dependency, so large exports and abapGit archives behave the same
in every browser.

**Persistence is a single H2 file** (`./data/s4cc.mv.db`) so the app is still a drop-in for a
workshop laptop. Swap `spring.datasource.*` for PostgreSQL when it becomes a team service; the JPA
model is portable.

## Verification performed

- `mvn package` with unit tests (`RemediationServiceTest`, `ImportServiceTest`) — rule rewrites,
  review-only flags, LCS diff, CSV quoting/header mapping, priority normalisation.
- Live smoke test against the running jar: dashboard payload, remediate → notes/diff, approve →
  package download, ZIP entry listing, progress CSV, SPA deep link, ATC CSV import.
- The client was rendered and inspected view by view.

## Phase-1 scope fence

No RFC, no OData, no transport release, no scheduled ATC run. If connectivity is needed later, that
is a separate connector with its own credentials and audit story — do not bolt it onto this API.
