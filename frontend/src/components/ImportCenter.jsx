import React, { useEffect, useRef, useState } from 'react';
import { api } from '../api';
import { ErrorBox, downloadText, useToast } from './ui';

const ATC_TEMPLATE = [
  'Object,Object Type,Module,Check ID,Message,Priority,Line,SAP Note,Simplification Item,Quick Fix,Package',
  'ZSD_PRICING_AUDIT,PROG,SD,DB_OPERATION,"Direct read of KONV (see Note 2220005)",1,42,2220005,SD-Pricing,KONV,/SAPZS/',
  'ZMM_GOODS_MOVEMENT,PROG,MM,CALL_TRANSACTION,"CALL TRANSACTION MB11 is obsolete",1,118,2845368,MM-IM,,/SAPZM/',
  'ZFI_AP_AGING,PROG,FI,SELECT_ORDER,"SELECT without ORDER BY on BSEG",3,64,,,'
].join('\n');

const USAGE_TEMPLATE = [
  'Object,Calls,Last Used,Source',
  'ZSD_PRICING_AUDIT,4821,2026-11-30,SCMON',
  'ZMM_GOODS_MOVEMENT,1284,2026-12-02,SCMON',
  'ZFI_AP_AGING,0,,SUSG'
].join('\n');

function Dropzone({ id, label, hint, accept, multiple, onFiles, disabled }) {
  const ref = useRef(null);
  const [over, setOver] = useState(false);
  return (
    <div className={'dropzone' + (over ? ' over' : '') + (disabled ? ' disabled' : '')}
      onDragOver={(e) => { e.preventDefault(); setOver(true); }}
      onDragLeave={() => setOver(false)}
      onDrop={(e) => { e.preventDefault(); setOver(false); if (!disabled && e.dataTransfer.files.length) onFiles(e.dataTransfer.files); }}
      onClick={() => !disabled && ref.current && ref.current.click()}>
      <input id={id} ref={ref} type="file" accept={accept} multiple={multiple}
        onChange={(e) => { if (e.target.files.length) onFiles(e.target.files); e.target.value = ''; }} />
      <span className="dz-label">{label}</span>
      <span className="dz-hint">{hint}</span>
      <span className="btn small ghost">Choose {multiple ? 'files' : 'file'}</span>
    </div>
  );
}

function Result({ result, kind }) {
  if (!result) return null;
  const isAtc = kind === 'atc';
  return (
    <div className="panel import-result">
      <div className="panel-head"><div className="t"><h2 className="panel-title">{isAtc ? 'Import delta' : 'Usage import'}</h2>
        <span className="panel-note">{result.fileName} · {result.actor}</span></div></div>
      <div className="panel-body">
        <div className="rgrid">
          {isAtc ? (
            <>
              <div><b>{result.inserted}</b><span>new findings</span></div>
              <div><b>{result.updated}</b><span>re-seen</span></div>
              <div><b>{result.reopened}</b><span>reopened</span></div>
              <div><b>{result.closed}</b><span>closed by absence</span></div>
              <div><b>{result.markedDoneNotClosed}</b><span>verified but still reported</span></div>
              <div><b>{result.quickFixAvailable}</b><span>with quick fix</span></div>
            </>
          ) : (
            <>
              <div><b>{result.matched}</b><span>matched objects</span></div>
              <div><b>{result.hot}</b><span>hot</span></div>
              <div><b>{result.warm}</b><span>warm</span></div>
              <div><b>{result.cold}</b><span>cold</span></div>
              <div><b>{result.unused}</b><span>unused</span></div>
              <div><b>{result.unmatched}</b><span>unmatched</span></div>
            </>
          )}
        </div>
        {result.closedSamples && result.closedSamples.length ? (
          <div className="rlist"><span className="eyebrow">Closed by absence</span>
            <ul>{result.closedSamples.map((s) => <li key={s}>{s}</li>)}</ul></div>
        ) : null}
        {result.warnings && result.warnings.length ? (
          <ul className="warnlist">{result.warnings.map((w) => <li key={w}>{w}</li>)}</ul>
        ) : null}
      </div>
    </div>
  );
}

const kindLabel = { ATC: 'ATC', USAGE: 'USAGE' };

export default function ImportCenter() {
  const [mode, setMode] = useState('initial');
  const [atcResult, setAtcResult] = useState(null);
  const [usageResult, setUsageResult] = useState(null);
  const [sourceResult, setSourceResult] = useState(null);
  const [batches, setBatches] = useState([]);
  const [busy, setBusy] = useState('');
  const [error, setError] = useState(null);
  const toast = useToast();

  const loadBatches = () => api.batches().then(setBatches).catch(() => {});
  useEffect(() => { loadBatches(); }, []);

  const run = async (label, fn, onDone) => {
    setBusy(label);
    setError(null);
    try {
      const res = await fn();
      onDone(res);
      loadBatches();
      toast('Import complete', label, 'ok');
    } catch (e) {
      setError(e.message);
      toast('Import failed', e.message, 'err');
    } finally {
      setBusy('');
    }
  };

  return (
    <>
      <div className="page-head">
        <div>
          <div className="docket"><span>DATA IMPORT</span><span>MANUAL UPLOAD ONLY</span><span>NO SAP CONNECTION</span></div>
          <h1 className="page-title">Load the real <em>evidence</em></h1>
          <p className="page-sub">Three exports drive everything: the S/4HANA readiness ATC result, SCMON/SUSG usage counters, and optionally the ABAP sources. Column names are detected automatically.</p>
        </div>
      </div>

      {error ? <ErrorBox message={error} /> : null}

      <div className="panel mode-panel">
        <span className="eyebrow">ATC run type</span>
        <label className="tick"><input type="radio" checked={mode === 'initial'} onChange={() => setMode('initial')} /> First analysis</label>
        <label className="tick"><input type="radio" checked={mode === 'recheck'} onChange={() => setMode('recheck')} /> Re-check after remediation</label>
        <span className="hint" style={{ marginLeft: 'auto' }}>A re-check is what proves closure — anything still reported is reopened or flagged.</span>
      </div>

      <div className="dz-grid">
        <Dropzone id="atc" label="ATC / Custom Code Migration export" hint=".xlsx or .csv — needs object + check + message columns"
          accept=".xlsx,.xlsm,.csv,.txt" disabled={busy === 'ATC'}
          onFiles={(files) => run('ATC import', () => api.importAtc(files[0], mode), setAtcResult)} />
        <Dropzone id="usage" label="SCMON / SUSG usage data" hint=".csv or .xlsx — object + call count columns"
          accept=".xlsx,.xlsm,.csv,.txt" disabled={busy === 'USAGE'}
          onFiles={(files) => run('Usage import', () => api.importUsage(files[0]), setUsageResult)} />
        <Dropzone id="src" label="ABAP sources (optional)" hint=".abap / .txt / .zip — for read-only evidence"
          accept=".abap,.txt,.zip" multiple disabled={busy === 'SOURCE'}
          onFiles={(files) => run('Source import', () => api.importSources(files), setSourceResult)} />
      </div>

      <div className="tpl-links">
        <span className="eyebrow">Need the column layout?</span>
        <button className="btn small ghost" onClick={() => downloadText('atc-findings-template.csv', ATC_TEMPLATE)}>ATC template</button>
        <button className="btn small ghost" onClick={() => downloadText('usage-template.csv', USAGE_TEMPLATE)}>Usage template</button>
        {busy ? <span className="hint">Working… {busy}</span> : null}
      </div>

      <Result result={atcResult} kind="atc" />
      <Result result={usageResult} kind="usage" />

      {sourceResult ? (
        <div className="panel import-result">
          <div className="panel-head"><div className="t"><h2 className="panel-title">Sources</h2>
            <span className="panel-note">{sourceResult.added} added · {sourceResult.skipped} skipped</span></div></div>
          {sourceResult.warnings && sourceResult.warnings.length ? (
            <div className="panel-body"><ul className="warnlist">{sourceResult.warnings.map((w) => <li key={w}>{w}</li>)}</ul></div>
          ) : null}
        </div>
      ) : null}

      <section className="panel">
        <div className="panel-head">
          <div className="t"><h2 className="panel-title">Import history</h2>
            <span className="panel-note">EVERY RUN KEEPS ITS DELTA</span></div>
        </div>
        <div className="panel-body" style={{ padding: 0 }}>
          <table className="table">
            <thead>
              <tr><th>When</th><th>Type</th><th>File</th><th>By</th><th>Rows</th><th>New</th><th>Re-seen</th><th>Closed</th><th>Contradicted</th></tr>
            </thead>
            <tbody>
              {batches.length === 0 ? <tr><td colSpan={9} className="empty">No imports yet.</td></tr> : null}
              {batches.map((b) => (
                <tr key={b.id}>
                  <td>{new Date(b.at).toLocaleString()}</td>
                  <td><span className={'kind k-' + b.kind.toLowerCase()}>{kindLabel[b.kind] || b.kind}</span></td>
                  <td className="mono">{b.fileName}</td>
                  <td>{b.actor}</td>
                  <td>{b.rows}</td>
                  <td>{b.inserted}</td>
                  <td>{b.updated}</td>
                  <td>{b.closed}</td>
                  <td className={b.markedDoneNotClosed > 0 ? 'bad-num' : ''}>{b.markedDoneNotClosed}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </>
  );
}
