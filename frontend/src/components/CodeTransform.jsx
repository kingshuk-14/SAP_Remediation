import React, { useEffect, useMemo, useState } from 'react';
import { api, links } from '../api';
import { ErrorBox, Loading, useToast } from './ui';

const SAFETY_HINT = {
  AUTO: 'Written automatically — statement-local and every removed word is accounted for',
  REVIEW: 'Code was written, but a developer must confirm the semantics',
  GUIDANCE: 'No code changed — a structured TODO was inserted instead'
};

function CodePane({ text, title, lines }) {
  const rows = useMemo(() => (text || '').split('\n'), [text]);
  return (
    <div className="codepane">
      <div className="codehead"><span>{title}</span><span className="panel-note">{rows.length} lines</span></div>
      <pre className="codebody">
        {rows.map((r, i) => (
          <div key={i} className={'cl' + (r.includes('REVIEW REQUIRED') || r.includes('TODO [') ? ' flagged' : '')}>
            <span className="ln">{i + 1}</span><span className="lc">{r || ' '}</span>
          </div>
        ))}
      </pre>
    </div>
  );
}

export default function CodeTransform() {
  const [artifacts, setArtifacts] = useState([]);
  const [id, setId] = useState(null);
  const [result, setResult] = useState(null);
  const [ecc, setEcc] = useState('');
  const [tab, setTab] = useState('changes');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [batch, setBatch] = useState(null);
  const toast = useToast();

  useEffect(() => {
    api.artifacts()
      .then((list) => { setArtifacts(list); setId((s) => s || (list[0] && list[0].id) || null); })
      .catch((e) => setError(e.message));
  }, []);

  const run = async (artifactId) => {
    if (!artifactId) return;
    setBusy(true);
    setError(null);
    try {
      const res = await api.transform(artifactId);
      setResult(res);
      setEcc(res.code ? (await api.artifact(artifactId)).ecc : '');
      setTab('changes');
      toast('Transformation complete', `${res.autoApplied} automatic, ${res.reviewRequired} to review, ${res.guidanceEmitted} guided`, 'ok');
    } catch (e) {
      setError(e.message);
      toast('Transformation failed', e.message, 'err');
    } finally {
      setBusy(false);
    }
  };

  useEffect(() => {
    if (!id) return;
    let alive = true;
    setResult(null);
    api.artifact(id).then((a) => { if (alive) setEcc(a.ecc || ''); }).catch(() => {});
    api.lastTransform(id)
      .then((r) => { if (alive) setResult(r); })
      .catch(() => { /* no run yet — fine */ });
    return () => { alive = false; };
  }, [id]);

  const runAll = async () => {
    setBusy(true);
    try {
      const b = await api.transformBatch();
      setBatch(b);
      toast('Batch complete', `${b.auto} automatic rewrites across ${b.artifacts} artifacts`, 'ok');
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };

  const current = artifacts.find((a) => a.id === id);

  return (
    <>
      <div className="page-head">
        <div>
          <div className="docket"><span>CODE TRANSFORMATION</span><span>RULE PACK 7.40 / S4</span><span>UNCOMPILED — HUMAN REVIEW</span></div>
          <h1 className="page-title">Generate <em>S/4HANA-compatible</em> ABAP</h1>
          <p className="page-sub">Statement-level rewrites: 7.40 syntax modernisation, MATNR length, and guarded table changes. Anything whose semantics cannot be proven is written as a review marker or a TODO, never as silent code.</p>
        </div>
        <div className="page-head-right">
          <div className="snapshot">ENGINE <b>DETERMINISTIC RULES</b><br />NO LLM · NO COMPILER</div>
        </div>
      </div>

      {error ? <ErrorBox message={error} /> : null}

      <div className="panel wk-filters">
        <select className="select" value={id || ''} onChange={(e) => setId(e.target.value)} style={{ maxWidth: 320 }}>
          {artifacts.map((a) => <option key={a.id} value={a.id}>{a.name} · {a.module}</option>)}
        </select>
        <button className="btn primary" disabled={!id || busy} onClick={() => run(id)}>{busy ? 'Working…' : 'Run transformation'}</button>
        <button className="btn ghost" disabled={busy} onClick={runAll}>Run all artifacts</button>
        <a className={'btn ghost' + (result ? '' : ' disabled')} href={result ? links.transformDownload(id) : '#'}
          style={result ? undefined : { pointerEvents: 'none', opacity: .4 }}>Download .abap</a>
        <a className="btn ghost" href={links.transformPackage}>Download package .zip</a>
      </div>

      {batch ? (
        <div className="panel import-result">
          <div className="panel-head"><div className="t"><h2 className="panel-title">Batch result</h2>
            <span className="panel-note">{batch.artifacts} artifacts · {batch.unstable} unstable</span></div></div>
          <div className="panel-body" style={{ padding: 0 }}>
            <table className="table">
              <thead><tr><th>Artifact</th><th>AUTO</th><th>REVIEW</th><th>GUIDANCE</th><th>Fixed point</th></tr></thead>
              <tbody>
                {batch.rows.map((r) => (
                  <tr key={r.artifactId}>
                    <td className="mono">{r.name}</td><td>{r.auto}</td><td>{r.review}</td><td>{r.guidance}</td>
                    <td>{r.stable ? 'stable' : <b className="bad-num">unstable</b>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      ) : null}

      {!artifacts.length ? <Loading label="Loading artifacts" /> : null}

      {current ? (
        <>
          <div className="gstats" style={{ gridTemplateColumns: 'repeat(5,1fr)' }}>
            <div className="gstat"><span className="gk">Automatic rewrites</span><b className="gv">{result ? result.autoApplied : '—'}</b><span className="gs">applied, justified</span></div>
            <div className="gstat warn"><span className="gk">Needs review</span><b className="gv">{result ? result.reviewRequired : '—'}</b><span className="gs">code written, verify</span></div>
            <div className="gstat warn"><span className="gk">Guidance only</span><b className="gv">{result ? result.guidanceEmitted : '—'}</b><span className="gs">TODO inserted</span></div>
            <div className={'gstat ' + (result && result.stable ? 'good' : 'bad')}><span className="gk">Fixed point</span><b className="gv">{result ? (result.stable ? 'Stable' : 'Unstable') : '—'}</b><span className="gs">second pass rewrites nothing</span></div>
            <div className="gstat"><span className="gk">Lines</span><b className="gv">{result ? `${result.linesBefore}→${result.linesAfter}` : '—'}</b><span className="gs">before → after</span></div>
          </div>

          <div className="panel" style={{ padding: 0 }}>
            <div className="tabbar">
              {['changes', 'remediated', 'ecc', 'rules'].map((t) => (
                <button key={t} className={'tabbtn' + (tab === t ? ' on' : '')} onClick={() => setTab(t)}>
                  {t === 'changes' ? `Changes (${result ? result.changes.length : 0})` : t === 'remediated' ? 'Remediated code' : t === 'ecc' ? 'Original ECC' : 'Rule stack'}
                </button>
              ))}
            </div>

            {tab === 'changes' ? (
              !result ? <div className="empty">Run the transformation to see the rewrites.</div> : (
                <table className="table">
                  <thead><tr><th>Line</th><th>Rule</th><th>Safety</th><th>Before → After</th></tr></thead>
                  <tbody>
                    {result.changes.length === 0 ? <tr><td colSpan={4} className="empty">Nothing matched the rule pack.</td></tr> : null}
                    {result.changes.map((c, i) => (
                      <tr key={i}>
                        <td>{c.line}</td>
                        <td><span className="mono">{c.ruleId}</span><div className="hint">{c.ruleTitle}</div></td>
                        <td><span className={'chip s-' + c.safety.toLowerCase()}>{c.safety}</span></td>
                        <td className="mono change-cell">
                          <div className="before">{c.before}</div>
                          <div className="after">{c.after}</div>
                          <div className="hint">{c.rationale} <i>{c.noteRef}</i></div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )
            ) : null}

            {tab === 'remediated' ? (
              result ? <CodePane text={result.code} title={`${result.name} — remediated`} /> : <div className="empty">No run yet.</div>
            ) : null}
            {tab === 'ecc' ? <CodePane text={ecc} title={`${current.name} — original`} /> : null}
            {tab === 'rules' ? (
              <div style={{ padding: 14 }}>
                <p className="hint">Only {SAFETY_HINT.AUTO.toLowerCase()} is applied without reading the diff. A rewrite is rejected outright if the engine cannot account for every word it removes.</p>
                <table className="table">
                  <thead><tr><th>Rule</th><th>Safety</th><th>Reference</th></tr></thead>
                  <tbody>
                    {(result ? result.rulesApplied : []).map((r) => (
                      <tr key={r.id}><td><span className="mono">{r.id}</span><div className="hint">{r.title}</div></td>
                        <td><span className={'chip s-' + r.safety.toLowerCase()}>{r.safety}</span></td><td className="hint">{r.noteRef}</td></tr>
                    ))}
                    {result && !result.rulesApplied.length ? <tr><td colSpan={3} className="empty">Nothing matched.</td></tr> : null}
                  </tbody>
                </table>
              </div>
            ) : null}
          </div>

          {result && result.rejected && result.rejected.length ? (
            <div className="panel import-result">
              <div className="panel-head"><div className="t"><h2 className="panel-title">Rejected rewrites</h2>
                <span className="panel-note">BLOCKED BY THE LOSS CHECK</span></div></div>
              <div className="panel-body"><ul className="warnlist">{result.rejected.map((r) => <li key={r}>{r}</li>)}</ul></div>
            </div>
          ) : null}
        </>
      ) : null}
    </>
  );
}
