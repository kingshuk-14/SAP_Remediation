import React, { useEffect, useState } from 'react';
import { api, links } from '../api';
import { ErrorBox, Loading, useToast } from './ui';

export default function Workbench({ refresh }) {
  const [artifacts, setArtifacts] = useState([]);
  const [id, setId] = useState(null);
  const [detail, setDetail] = useState(null);
  const [code, setCode] = useState('');
  const [result, setResult] = useState(null);
  const [busy, setBusy] = useState(false);
  const [phase, setPhase] = useState(0);
  const [loadError, setLoadError] = useState(null);
  const [reloadKey, setReloadKey] = useState(0);
  const toast = useToast();

  const loadList = (keepId) => api.artifacts().then((list) => {
    setArtifacts(list);
    if (!keepId && list.length) setId(list[0].id);
  });

  useEffect(() => { loadList().catch((e) => toast('Could not load artifacts', e.message, 'err')); }, []);

  useEffect(() => {
    if (!id) return;
    let alive = true;
    setDetail(null);
    setResult(null);
    setLoadError(null);
    api.artifact(id)
      .then((a) => { if (alive) { setDetail(a); setCode(a.ecc); } })
      .catch((e) => { if (alive) { setLoadError(e.message); toast('Could not open artifact', e.message, 'err'); } });
    return () => { alive = false; };
  }, [id, reloadKey]);

  const simulate = async () => {
    if (!detail) return;
    setBusy(true);
    setPhase(1);
    const timers = [1, 2, 3, 4].map((n) => setTimeout(() => setPhase(n), n * 240));
    try {
      await api.saveSource(id, code);
      const res = await api.remediate(id, code);
      setResult(res);
      toast('Remediation simulated', `${res.notes.length} simplification note(s) applied to ${detail.summary.name}.`, 'ok');
      const fresh = await api.artifact(id);
      setDetail(fresh);
      loadList(id);
      refresh();
    } catch (e) {
      toast('Remediation failed', e.message, 'err');
    } finally {
      timers.forEach(clearTimeout);
      setBusy(false);
      setPhase(0);
    }
  };

  const approve = async () => {
    try {
      await api.approve(id);
      const fresh = await api.artifact(id);
      setDetail(fresh);
      loadList(id);
      refresh();
      toast('Approved and queued', `${fresh.summary.name} added to the export package. Dashboard metrics updated.`, 'ok');
    } catch (e) {
      toast('Approval failed', e.message, 'err');
    }
  };

  const unapprove = async () => {
    try {
      await api.unapprove(id);
      setDetail(await api.artifact(id));
      loadList(id);
      refresh();
      toast('Removed from package', 'The artifact stays in the workbench.', 'warn');
    } catch (e) {
      toast('Could not unapprove', e.message, 'err');
    }
  };

  const notes = result ? result.notes : detail ? detail.notes : [];
  const approved = detail?.summary?.approved;

  return (
    <>
      <div className="page-head">
        <div>
          <div className="docket"><span>REMEDIATION WORKBENCH</span><span>RULE PACK 2023_FPS02</span><span>HUMAN APPROVAL REQUIRED</span></div>
          <h1 className="page-title">AI-assisted ABAP <em>remediation</em></h1>
          <p className="page-sub">Transform legacy ECC statements into S/4HANA and Clean Core compliant ABAP, review the diff against the simplification reference, then approve the artifact for manual export.</p>
        </div>
        <div className="page-head-right">
          <div className="snapshot">ENGINE <b>SERVER-SIDE RULE PACK</b><br />NO CODE LEAVES YOUR NETWORK</div>
        </div>
      </div>

      <div className="wb">
        <aside className="filerail">
          <section className="panel">
            <div className="panel-head" style={{ minHeight: 40, padding: '10px 12px' }}>
              <div className="t"><span className="eyebrow">Source artifacts</span></div>
              <div className="panel-actions"><span className="count-lab">{artifacts.length}</span></div>
            </div>
            <div className="panel-body" style={{ padding: 7 }}>
              {artifacts.map((a) => (
                <button key={a.id} className={'filebtn' + (a.id === id ? ' on' : '') + (a.approved ? ' done' : '')} onClick={() => setId(a.id)} title={a.name}>
                  <svg className="fic" viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.4"><path d="M3 2h7l3 3v9H3z" /><path d="M10 2v3h3" /></svg>
                  <span className="fmeta">
                    <span className="fname">{a.name}</span>
                    <span className="fsub">{a.module} · {a.uploaded ? 'IMPORTED' : 'SAMPLE'} · {a.lines} L</span>
                  </span>
                  <span className="fdot" style={{ background: a.approved ? '#2fd39a' : undefined }} />
                </button>
              ))}
            </div>
          </section>
        </aside>

        <div style={{ minWidth: 0 }}>
          <div className="wb-toolbar">
            <div className="wb-select">
              <label htmlFor="fileSelect">Active file</label>
              <select id="fileSelect" className="select" style={{ maxWidth: 280 }} value={id || ''} onChange={(e) => setId(e.target.value)}>
                {artifacts.map((a) => <option key={a.id} value={a.id}>{a.name} · {a.module}</option>)}
              </select>
            </div>
            <span className="wb-note"><i /> Simulated remediation · verify before transport</span>
            {loadError ? <button className="btn small ghost" onClick={() => setReloadKey((k) => k + 1)}>Retry</button> : null}
            <div className="spacer" style={{ marginLeft: 'auto' }} />
            <button className="btn small ghost" onClick={() => navigator.clipboard?.writeText(result?.code || detail?.s4 || '').then(() => toast('Copied to clipboard', 'Remediated ABAP source.', 'ok')).catch(() => toast('Clipboard blocked', 'Select the result pane and copy manually.', 'warn'))}>Copy result</button>
            <button className="btn primary" onClick={simulate} disabled={!detail || busy}>Simulate AI remediation</button>
            {approved
              ? <button className="btn approve" onClick={unapprove}>Approved · remove</button>
              : <button className="btn approve" onClick={approve} disabled={!result}>Approve &amp; queue for export</button>}
            <a className={'btn ghost' + (detail ? '' : ' disabled')} href={detail ? links.artifactDownload(detail.summary.id) : '#'} style={detail ? undefined : { pointerEvents: 'none', opacity: 0.4 }}>.abap</a>
          </div>

          {loadError ? (
            <ErrorBox message={`Could not open ${id}: ${loadError}`} />
          ) : !detail ? <Loading label="Opening artifact" /> : (
            <div className="editors">
              <section className="panel ed">
                <div className="ed-head">
                  <span className="ed-tag ecc">ECC</span>
                  <span className="ed-title">{detail.summary.name}</span>
                  <span className="ed-meta"><span>{code.split('\n').length} lines</span><span>·</span><span>editable</span></span>
                </div>
                <div className="ed-body">
                  <div className="ed-gutter" aria-hidden="true">
                    {Array.from({ length: code.split('\n').length }, (_, i) => <span key={i}>{i + 1}</span>)}
                  </div>
                  <textarea className="ed-code" spellCheck="false" aria-label="Legacy ECC ABAP source code" value={code} onChange={(e) => setCode(e.target.value)} />
                </div>
              </section>

              <section className="panel ed ticked">
                <div className="ed-head">
                  <span className="ed-tag s4">S/4</span>
                  <span className="ed-title">{detail.summary.name.replace(/\.abap$/, '')}_S4.abap</span>
                  <span className="ed-meta"><span>{approved ? 'approved' : result ? 'diff ready' : 'not run'}</span></span>
                </div>
                <div className="ed-body" style={{ position: 'relative' }}>
                  <div className="codeview" style={{ width: '100%', maxHeight: 520 }}>
                    {result ? result.diff.map((d, i) => (
                      <div key={i} className={'cl ' + (d.type === 'same' ? '' : d.type)}>
                        <span className="ln">{d.type === 'del' ? '' : d.line}</span>
                        <span className="lc">{d.text}</span>
                      </div>
                    )) : detail.s4 ? (
                      detail.s4.split('\n').map((line, i) => (
                        <div key={i} className="cl"><span className="ln">{i + 1}</span><span className="lc">{line}</span></div>
                      ))
                    ) : (
                      <div className="placeholder">
                        <div className="ph-glyph">⌁</div>
                        <b>No remediation run yet</b>
                        <span>Run the simulation to apply the S/4HANA rule pack and inspect the line-level diff.</span>
                      </div>
                    )}
                  </div>
                  {busy && (
                    <div className="sim-overlay">
                      <div className="sim-title"><span className="dot" /> Applying rule pack</div>
                      {['Parsing ABAP statement blocks', 'Matching ATC checks to simplification items', 'Rewriting obsolete table and transaction access', 'Checking ABAP release syntax and Clean Core rules'].map((step, i) => (
                        <div key={step} className={'sim-step' + (phase > i ? ' done' : phase === i ? ' on' : '')}>
                          <span className="tick">{phase > i ? '✓' : i + 1}</span> {step}
                        </div>
                      ))}
                      <div className="sim-bar"><i style={{ width: `${phase * 25}%` }} /></div>
                    </div>
                  )}
                </div>
              </section>
            </div>
          )}

          <div className="analysis">
            <section className="panel">
              <div className="panel-head">
                <div className="t">
                  <h2 className="panel-title">Simplification notes applied</h2>
                  <span className="panel-note">{notes.length} NOTE{notes.length === 1 ? '' : 'S'}</span>
                </div>
              </div>
              <div className="notes-list">
                {notes.length === 0 && <div className="empty" style={{ padding: '22px 16px' }}><b>No analysis yet</b><span>Notes and references appear after the simulation.</span></div>}
                {notes.map((n, i) => (
                  <div className="note-row" key={i}>
                    <span className={'note-ic' + (n.type === 'REVIEW' ? ' rev' : '')}>{n.type === 'REVIEW' ? '!' : '✓'}</span>
                    <div className="note-body">
                      <div className="note-title">{n.title}</div>
                      <div className="note-ref">REF · <b>{n.ref}</b></div>
                      <div className="note-ref">{n.detail}</div>
                      <div className="note-conf">
                        {(n.tags || '').split(',').filter(Boolean).map((t) => (
                          <span key={t} className={'tag ' + (t.includes('Auto') ? 'g' : t.startsWith('P1') ? 'b' : 'a')}>{t}</span>
                        ))}
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            </section>

            <section className="panel">
              <div className="panel-head">
                <div className="t"><h2 className="panel-title">Run summary</h2></div>
                <div className="panel-actions"><span className="panel-note">{result ? 'COMPLETE' : 'IDLE'}</span></div>
              </div>
              <div className="stat-rows">
                <div className="srow"><span>Lines changed</span><b>{result ? result.linesChanged : '—'}</b></div>
                <div className="srow"><span>Rules applied</span><b className={result ? 'g' : ''}>{result ? result.rulesApplied : '—'}</b></div>
                <div className="srow"><span>Auto vs review</span><b>{result ? `${result.notes.filter((n) => n.type === 'AUTO').length} / ${result.notes.filter((n) => n.type === 'REVIEW').length}` : '—'}</b></div>
                <div className="srow"><span>ATC findings addressed</span><b className={result ? 'g' : ''}>{result ? result.findings.length : '—'}</b></div>
                <div className="srow"><span>Est. manual effort</span><b>{detail ? `${detail.summary.hours} h` : '—'}</b></div>
              </div>
              <div className="panel-body" style={{ borderTop: '1px solid var(--line)', padding: '11px 16px' }}>
                <div className="eyebrow" style={{ marginBottom: 7 }}>Findings covered</div>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
                  {result && result.findings.length === 0 && <span className="inline-meta">No linked ATC finding for this artifact. Notes are derived from the source pattern.</span>}
                  {result && result.findings.map((f) => (
                    <div key={f.id} style={{ display: 'flex', gap: 7, alignItems: 'flex-start' }}>
                      <span className={'sev ' + (f.priority === 1 ? 'critical' : f.priority === 2 ? 'high' : 'medium')} style={{ flex: '0 0 auto' }}>P{f.priority}</span>
                      <span style={{ lineHeight: 1.4, color: 'var(--text-2)', fontSize: 10.5 }}>{f.check}</span>
                    </div>
                  ))}
                  {!result && <span className="inline-meta">—</span>}
                </div>
              </div>
            </section>
          </div>
        </div>
      </div>
    </>
  );
}
