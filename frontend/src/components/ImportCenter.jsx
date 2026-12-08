import React, { useCallback, useEffect, useRef, useState } from 'react';
import { api } from '../api';
import { downloadText, useToast } from './ui';

const TEMPLATE = `Object,Type,Module,Finding,Priority,Simplification Item / Note,Line
ZFI_AP_AGING_REPORT,PROG,FI,Direct read of the BSEG line item table,1,Simplification List · FI — BSEG replaced by ACDOCA,142
ZSD_PRICING_AUDIT,PROG,SD,Direct read of the KONV condition table,1,SAP Note 2267308 — KONV replaced by PRCD_ELEMENTS,58
ZMM_GOODS_MOVEMENT,PROG,MM,Call of obsolete transaction MB11,2,Simplification List · MM-IM — use MIGO,76
ZMM_STOCK_OVERVIEW,PROG,MM,Hard-coded material number length of 18 characters,1,Material number field length extension to 40,33
ZSD_ORDER_CONFIRM,PROG,SD,Access to VBUK / VBUP document status tables,1,Simplification List · SD — status tables removed,91
ZCC_JOB_MONITOR,CLAS,BASIS,SELECT statement without ORDER BY clause,3,ATC check · SELECT_ORDER,204
`;

export default function ImportCenter({ dash, refresh }) {
  const [findings, setFindings] = useState([]);
  const [q, setQ] = useState('');
  const [pri, setPri] = useState('all');
  const [module, setModule] = useState('all');
  const [imported, setImported] = useState({ atc: null, src: null });
  const [busy, setBusy] = useState(false);
  const toast = useToast();
  const atcInput = useRef(null);
  const srcInput = useRef(null);

  const load = useCallback(() => {
    api.findings({ q, pri, module })
      .then(setFindings)
      .catch((e) => toast('Could not load findings', e.message, 'err'));
  }, [q, pri, module, toast]);

  useEffect(() => {
    const t = setTimeout(load, 220);
    return () => clearTimeout(t);
  }, [load, dash]);

  const uploadAtc = async (file) => {
    if (!file) return;
    setBusy(true);
    try {
      const res = await api.importAtc(file);
      setImported((s) => ({ ...s, atc: res }));
      toast('ATC export imported', `${res.findings} findings from ${res.name} · ${res.modules} modules detected.`, 'ok');
      load();
      refresh();
    } catch (e) {
      toast('Could not read ATC file', e.message, 'err');
    } finally {
      setBusy(false);
    }
  };

  const uploadSources = async (files) => {
    if (!files || !files.length) return;
    setBusy(true);
    try {
      const res = await api.importSources(files);
      setImported((s) => ({ ...s, src: res }));
      if (res.added) {
        toast('Source added', `${res.added} file(s) added to the workbench${res.skipped ? ` · ${res.skipped} skipped` : ''}.`, 'ok');
        refresh();
      } else {
        toast('No ABAP sources found', 'Supported formats: .abap, .txt or a .zip abapGit export.', 'warn');
      }
    } catch (e) {
      toast('Import failed', e.message, 'err');
    } finally {
      setBusy(false);
    }
  };

  const resetSample = async () => {
    setBusy(true);
    try {
      await api.resetSample();
      const d = await refresh();
      toast('Sample dataset loaded',
        d ? `${d.summary.objects} objects · ${d.summary.findings} findings · ${d.summary.activeImpediments} open impediments · 3 workbench files.`
          : 'Sample dataset reloaded.',
        'ok');
      load();
    } catch (e) {
      toast('Reset failed', e.message, 'err');
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <div className="page-head">
        <div>
          <div className="docket"><span>IMPORT CENTER</span><span>MANUAL INGEST</span><span>NO SYSTEM CONNECTION</span></div>
          <h1 className="page-title">Bring in ATC findings <em>and</em> legacy source</h1>
          <p className="page-sub">Upload the ATC export from your ECC system and the custom code to remediate. Files are parsed by your own server — nothing is sent to SAP, and nothing leaves your network.</p>
        </div>
        <div className="page-head-right">
          <button className="btn ghost" onClick={() => { downloadText('ATC_FINDINGS_TEMPLATE.csv', TEMPLATE); toast('Template downloaded', 'ATC_FINDINGS_TEMPLATE.csv', 'ok'); }}>
            Download ATC template
          </button>
          <button className="btn primary" onClick={resetSample} disabled={busy}>Load sample S/4HANA data</button>
        </div>
      </div>

      <div className="import-grid">
        <div
          className="dropzone" tabIndex={0} role="button"
          aria-label="Upload ATC findings CSV or Excel"
          onClick={() => atcInput.current?.click()}
          onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); atcInput.current?.click(); } }}
          onDragOver={(e) => e.preventDefault()}
          onDrop={(e) => { e.preventDefault(); uploadAtc(e.dataTransfer.files[0]); }}
        >
          <div className="dz-icon">
            <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.4"><path d="M3 2h7l3 3v9H3z" /><path d="M6 7h4M6 10h4" /></svg>
          </div>
          <div className="dz-title">ATC findings export</div>
          <div className="dz-sub">Drop a CSV or XLSX file, or browse. Column headers are matched automatically — object, module, check, priority and simplification reference.</div>
          <div className="schema" aria-hidden="true">
            <div><b>Object</b> ZFI_AP_AGING</div>
            <div><b>Module</b> FI</div>
            <div><b>Finding</b> KONV access</div>
            <div><b>Priority</b> 1</div>
            <div><b>SI / Note</b> 2267308</div>
            <div><b>Line</b> 142</div>
          </div>
          <div className="dz-actions">
            <button className="btn small" onClick={(e) => { e.stopPropagation(); atcInput.current?.click(); }} disabled={busy}>Choose file</button>
            <span className="dz-hint">CSV · XLSX · up to 10 MB</span>
            <input ref={atcInput} type="file" accept=".csv,.xlsx,.txt" onChange={(e) => { uploadAtc(e.target.files[0]); e.target.value = ''; }} />
          </div>
          <div className="dz-status">
            {imported.atc
              ? <span className="file-pill"><b>{imported.atc.name}</b><span>{imported.atc.rows} rows · {imported.atc.findings} findings</span></span>
              : 'No ATC export loaded in this session.'}
          </div>
        </div>

        <div
          className="dropzone" tabIndex={0} role="button"
          aria-label="Upload legacy ABAP source files"
          onClick={() => srcInput.current?.click()}
          onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); srcInput.current?.click(); } }}
          onDragOver={(e) => e.preventDefault()}
          onDrop={(e) => { e.preventDefault(); uploadSources(e.dataTransfer.files); }}
        >
          <div className="dz-icon">
            <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.4"><path d="M5.5 4 2 8l3.5 4M10.5 4 14 8l-3.5 4" /><path d="M9 2.5 7 13.5" /></svg>
          </div>
          <div className="dz-title">Legacy ECC ABAP source</div>
          <div className="dz-sub">Drop .abap, .txt, or a .zip abapGit export. Each program is parsed on the server and added to the workbench file rail.</div>
          <div className="schema" aria-hidden="true">
            <div><b>Accepted</b> .abap / .txt</div>
            <div><b>Archive</b> .zip (abapGit)</div>
            <div><b>Encoding</b> UTF-8</div>
            <div><b>Limit</b> 10 MB per file</div>
          </div>
          <div className="dz-actions">
            <button className="btn small" onClick={(e) => { e.stopPropagation(); srcInput.current?.click(); }} disabled={busy}>Choose files</button>
            <span className="dz-hint">Parsed locally, stored in your database</span>
            <input ref={srcInput} type="file" accept=".abap,.txt,.zip" multiple onChange={(e) => { uploadSources(e.target.files); e.target.value = ''; }} />
          </div>
          <div className="dz-status">
            {imported.src
              ? <span className="file-pill"><b>{imported.src.added} files added</b><span>{imported.src.skipped} skipped</span></span>
              : 'No source archive loaded in this session.'}
          </div>
        </div>
      </div>

      <div className="import-summary">
        <div className="isum"><span>Findings parsed</span><b>{findings.length.toLocaleString()}</b></div>
        <div className="isum"><span>Objects with findings</span><b>{new Set(findings.map((f) => f.object)).size}</b></div>
        <div className="isum"><span>Modules detected</span><b>{new Set(findings.map((f) => f.module)).size}</b></div>
        <div className="isum"><span>Auto-fix candidates</span><b className="g">{findings.filter((f) => f.auto).length} <small>findings</small></b></div>
      </div>

      <section className="panel">
        <div className="panel-head">
          <div className="t">
            <h2 className="panel-title">Findings register</h2>
            <span className="panel-note">{findings.length} MATCHING</span>
          </div>
          <div className="panel-actions">
            <input className="select" type="search" placeholder="Search object or check…" style={{ width: 172, height: 26 }} value={q} onChange={(e) => setQ(e.target.value)} aria-label="Search findings" />
            <select className="select" value={pri} onChange={(e) => setPri(e.target.value)} aria-label="Filter findings by priority">
              <option value="all">P · all</option>
              <option value="1">P1</option>
              <option value="2">P2</option>
              <option value="3">P3</option>
            </select>
            <select className="select" value={module} onChange={(e) => setModule(e.target.value)} aria-label="Filter findings by module">
              <option value="all">All modules</option>
              {(dash?.modules || []).map((m) => <option key={m.code} value={m.code}>{m.code}</option>)}
            </select>
          </div>
        </div>
        <div className="table-wrap" style={{ maxHeight: 430 }}>
          <table className="tbl tbl-compact tbl-fixed">
            <thead>
              <tr>
                <th style={{ width: '31%' }}>Object</th>
                <th style={{ width: 52 }}>Module</th>
                <th>Finding / simplification item</th>
                <th style={{ width: 42 }} className="center">P</th>
                <th style={{ width: 72 }}>Source</th>
              </tr>
            </thead>
            <tbody>
              {findings.length === 0 && (
                <tr><td colSpan={5}><div className="empty" style={{ padding: 24 }}><b>No findings match</b><span>Adjust the search or filters.</span></div></td></tr>
              )}
              {findings.slice(0, 120).map((f) => (
                <tr key={f.id}>
                  <td className="obj" title={f.object}>{f.object}</td>
                  <td><span className="mono" style={{ color: 'var(--muted)', fontSize: 9.5 }}>{f.module}</span></td>
                  <td>
                    <div style={{ color: 'var(--text)', fontSize: 11.5, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{f.check}</div>
                    <div className="sub" style={{ color: 'var(--dim)', fontSize: 10, marginTop: 2 }} title={f.si}>
                      {f.si} <span style={{ color: 'var(--line-2)' }}>·</span> <span style={{ color: 'var(--muted)' }}>{f.ref}</span>
                    </div>
                  </td>
                  <td className="center"><span className={'sev ' + (f.priority === 1 ? 'critical' : f.priority === 2 ? 'high' : 'medium')}>P{f.priority}</span></td>
                  <td><span className="mono" style={{ fontSize: 9, color: 'var(--dim)', display: 'block', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }} title={f.source}>{f.source}</span></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        {findings.length > 120 && (
          <div style={{ padding: '9px 16px', borderTop: '1px solid var(--line)', font: '400 9.5px var(--mono)', color: 'var(--dim)' }}>
            SHOWING 120 OF {findings.length} — NARROW THE FILTER TO SEE MORE
          </div>
        )}
      </section>
    </>
  );
}
