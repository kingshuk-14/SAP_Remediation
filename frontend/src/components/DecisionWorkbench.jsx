import React, { useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import { ErrorBox, Loading, useToast } from './ui';

const DECISIONS = [
  { key: 'FIX', label: 'Fix in place', hint: 'Adapt the code against the referenced simplification item' },
  { key: 'RETIRE', label: 'Retire', hint: 'Delete with a deletion transport — needs the transport number' },
  { key: 'REPLACE', label: 'Replace with standard', hint: 'Standard SAP or Fiori covers the requirement' },
  { key: 'KEEP', label: 'Keep as-is', hint: 'No change needed; record why' }
];

const BAND_CLASS = { HOT: 'band-hot', WARM: 'band-warm', COLD: 'band-cold', UNUSED: 'band-unused', UNKNOWN: 'band-unknown' };

const priLabel = (p) => (p === 1 ? 'P1' : p === 2 ? 'P2' : 'P3');

function Stat({ label, value, sub, tone }) {
  return (
    <div className={'gstat' + (tone ? ' ' + tone : '')}>
      <span className="gk">{label}</span>
      <b className="gv">{value}</b>
      {sub ? <span className="gs">{sub}</span> : null}
    </div>
  );
}

export default function DecisionWorkbench({ refresh }) {
  const [scope, setScope] = useState(null);
  const [items, setItems] = useState([]);
  const [loaded, setLoaded] = useState(false);
  const [error, setError] = useState(null);
  const [selected, setSelected] = useState(null);
  const [detail, setDetail] = useState(null);
  const [busy, setBusy] = useState(false);
  const [q, setQ] = useState('');
  const [module, setModule] = useState('all');
  const [pri, setPri] = useState('all');
  const [decision, setDecision] = useState('all');
  const [band, setBand] = useState('all');
  const [showClosed, setShowClosed] = useState(false);
  const [transport, setTransport] = useState('');
  const [ownerDraft, setOwnerDraft] = useState('');
  const [evidence, setEvidence] = useState('');
  const toast = useToast();

  const loadScope = () => api.scope().then(setScope).catch(() => {});
  const loadItems = () => api.findings({ status: 'all' })
    .then((list) => { setItems(list); setLoaded(true); setError(null); setSelected((s) => s || (list[0] && list[0].id) || null); })
    .catch((e) => { setError(e.message); setLoaded(true); });

  useEffect(() => { loadItems(); loadScope(); }, []);

  useEffect(() => {
    if (!selected) { setDetail(null); return; }
    let alive = true;
    api.finding(selected)
      .then((d) => { if (alive) { setDetail(d); setOwnerDraft(d.item.owner || ''); setTransport(d.item.deletionTransport || ''); setEvidence(d.item.evidence || ''); } })
      .catch((e) => toast('Could not open work item', e.message, 'err'));
    return () => { alive = false; };
  }, [selected]);

  const modules = useMemo(() => Array.from(new Set(items.map((i) => i.module))).sort(), [items]);

  const filtered = useMemo(() => items.filter((i) => {
    if (!showClosed && i.closed) return false;
    if (module !== 'all' && i.module !== module) return false;
    if (pri !== 'all' && String(i.priority) !== pri) return false;
    if (decision !== 'all' && i.decision !== decision) return false;
    if (band !== 'all' && i.usageBand !== band) return false;
    if (q) {
      const t = q.toLowerCase();
      return i.object.toLowerCase().includes(t) || i.check.toLowerCase().includes(t)
        || (i.noteNo || '').includes(t) || (i.owner || '').toLowerCase().includes(t);
    }
    return true;
  }), [items, module, pri, decision, band, showClosed, q]);

  const apply = async (fn, okMsg) => {
    if (!selected) return;
    setBusy(true);
    try {
      await fn();
      const fresh = await api.finding(selected);
      setDetail(fresh);
      setItems((list) => list.map((i) => (i.id === fresh.item.id ? fresh.item : i)));
      loadScope();
      if (refresh) refresh();
      toast('Recorded', okMsg, 'ok');
    } catch (e) {
      toast('Not recorded', e.message, 'err');
    } finally {
      setBusy(false);
    }
  };

  const item = detail ? detail.item : items.find((i) => i.id === selected) || null;

  return (
    <>
      <div className="page-head">
        <div>
          <div className="docket"><span>DECISION &amp; VERIFICATION</span><span>ATC EVIDENCE AS-IS</span><span>APPEND-ONLY AUDIT</span></div>
          <h1 className="page-title">Triage every <em>finding</em></h1>
          <p className="page-sub">Each ATC finding is one work item. Decide fix, retire, replace or keep, assign an owner, then close it only with evidence from a re-check run. This layer records decisions — it does not rewrite ABAP.</p>
        </div>
      </div>

      <div className="gstats">
        <Stat label="Open findings" value={scope ? scope.open : '—'} sub={scope ? `${scope.total} on file` : ''} />
        <Stat label="Undecided" value={scope ? scope.undecided : '—'} sub="no decision recorded" tone={scope && scope.undecided > 0 ? 'warn' : ''} />
        <Stat label="Retire" value={scope ? scope.retire : '—'} sub="with deletion transport" />
        <Stat label="Verified" value={scope ? scope.verified : '—'} sub={scope ? `${scope.failed} contradicted` : ''} tone={scope && scope.failed > 0 ? 'bad' : 'good'} />
        <Stat label="Quick fix available" value={scope ? scope.quickFixAvailable : '—'} sub="ATC-advertised only" />
        <Stat label="Unused objects" value={scope ? scope.unusedObjects : '—'} sub="0 calls in usage data" tone={scope && scope.unusedObjects > 0 ? 'warn' : ''} />
      </div>

      <div className="panel wk-filters">
        <input className="input" placeholder="Search object, check, note, owner" value={q} onChange={(e) => setQ(e.target.value)} />
        <select className="select" value={module} onChange={(e) => setModule(e.target.value)}>
          <option value="all">All modules</option>
          {modules.map((m) => <option key={m} value={m}>{m}</option>)}
        </select>
        <select className="select" value={pri} onChange={(e) => setPri(e.target.value)}>
          <option value="all">All priorities</option>
          <option value="1">P1 critical</option>
          <option value="2">P2 high</option>
          <option value="3">P3 medium</option>
        </select>
        <select className="select" value={decision} onChange={(e) => setDecision(e.target.value)}>
          <option value="all">All decisions</option>
          {['UNDECIDED', ...DECISIONS.map((d) => d.key)].map((d) => <option key={d} value={d}>{d === 'UNDECIDED' ? 'Undecided' : DECISIONS.find((x) => x.key === d).label}</option>)}
        </select>
        <select className="select" value={band} onChange={(e) => setBand(e.target.value)}>
          <option value="all">All usage bands</option>
          <option value="HOT">Hot</option>
          <option value="WARM">Warm</option>
          <option value="COLD">Cold</option>
          <option value="UNUSED">Unused</option>
          <option value="UNKNOWN">No usage data</option>
        </select>
        <label className="tick"><input type="checkbox" checked={showClosed} onChange={(e) => setShowClosed(e.target.checked)} /> Closed</label>
        <span className="panel-note" style={{ marginLeft: 'auto' }}>{filtered.length} shown</span>
      </div>

      {error ? <ErrorBox message={error} /> : null}
      {!loaded ? <Loading label="Loading work items" /> : null}

      {loaded && !error ? (
        <div className="wk">
          <section className="panel wk-list">
            <div className="wt wtable-head">
              <span>P</span><span>Object / check</span><span>Decision</span><span>Owner</span><span>Usage</span><span>Verified</span>
            </div>
            <div className="wk-scroll">
              {filtered.length === 0 ? <div className="empty">No work items match these filters.</div> : null}
              {filtered.map((i) => (
                <button key={i.id} className={'wt wrow' + (i.id === selected ? ' on' : '') + (i.closed ? ' closed' : '')} onClick={() => setSelected(i.id)}>
                  <span className={'pri p' + i.priority}>{priLabel(i.priority)}</span>
                  <span className="wc">
                    <b>{i.object}</b>
                    <small>{i.checkId ? i.checkId + ' · ' : ''}{i.check}{i.closed ? ' · closed' : ''}</small>
                  </span>
                  <span className={'dec d-' + i.decision.toLowerCase()}>{i.decision === 'UNDECIDED' ? '—' : DECISIONS.find((d) => d.key === i.decision)?.label || i.decision}</span>
                  <span className="wo">{i.owner || '—'}</span>
                  <span className={'band ' + (BAND_CLASS[i.usageBand] || 'band-unknown')}>{i.usageBand === 'UNKNOWN' ? 'n/a' : i.usageBand.toLowerCase()}</span>
                  <span className={'ver v-' + i.verification.toLowerCase()}>{i.verification === 'NOT_REQUIRED' ? 'n/a' : i.verification.toLowerCase().replace('_', ' ')}</span>
                </button>
              ))}
            </div>
          </section>

          <aside className="panel wk-detail">
            {!item ? <div className="empty">Select a work item to record a decision.</div> : (
              <>
                <div className="wd-head">
                  <span className={'pri p' + item.priority}>{priLabel(item.priority)}</span>
                  <div>
                    <h2 className="wd-title">{item.object}</h2>
                    <span className="wd-sub">{item.moduleName} · {item.objectType || 'object'} {item.pkg ? '· ' + item.pkg : ''}</span>
                  </div>
                </div>

                <div className="wd-block">
                  <span className="eyebrow">ATC evidence</span>
                  <dl className="kv">
                    <dt>Check</dt><dd>{item.checkId || '—'}</dd>
                    <dt>Message</dt><dd>{item.check}</dd>
                    <dt>Line</dt><dd>{item.line || '—'}</dd>
                    <dt>SAP note</dt><dd>{item.noteNo || '—'}</dd>
                    <dt>Quick fix</dt><dd>{item.quickFix ? 'Advertised by ATC' : 'No — manual'}</dd>
                    <dt>Usage</dt><dd>{item.usageCalls < 0 ? 'no usage data' : item.usageCalls + ' calls'}{item.lastUsed ? ' · last ' + item.lastUsed : ''}</dd>
                  </dl>
                </div>

                <div className="wd-block">
                  <span className="eyebrow">Decision</span>
                  <div className="dgrid">
                    {DECISIONS.map((d) => (
                      <button key={d.key} className={'dbtn' + (item.decision === d.key ? ' on' : '')} disabled={busy}
                        title={d.hint} onClick={() => apply(() => api.setDecision(item.id, d.key, d.key === 'RETIRE' ? transport : null, null), `${d.label} recorded`)}>
                        {d.label}
                      </button>
                    ))}
                  </div>
                  {item.decision === 'RETIRE' || transport ? (
                    <input className="input" placeholder="Deletion transport (needed to retire)" value={transport}
                      onChange={(e) => setTransport(e.target.value)} />
                  ) : null}
                  {item.deletionTransport ? <p className="hint">Retirement transport on file: <b>{item.deletionTransport}</b></p> : null}
                </div>

                <div className="wd-block">
                  <span className="eyebrow">Owner</span>
                  <div className="row">
                    <input className="input" placeholder="Functional or technical owner" value={ownerDraft} onChange={(e) => setOwnerDraft(e.target.value)} />
                    <button className="btn small" disabled={busy || !ownerDraft.trim()} onClick={() => apply(() => api.setOwner(item.id, ownerDraft, null), 'Owner assigned')}>Assign</button>
                  </div>
                </div>

                <div className="wd-block">
                  <span className="eyebrow">Verification</span>
                  <p className="hint">Close a finding only with evidence that ATC no longer reports it. A re-check import flips anything still reported back to failed.</p>
                  <textarea className="input" rows={2} placeholder="Evidence: re-check run, transport, test ID" value={evidence} onChange={(e) => setEvidence(e.target.value)} />
                  <div className="row">
                    <button className="btn small ghost" disabled={busy} onClick={() => apply(() => api.setVerification(item.id, 'IN_PROGRESS', evidence || null), 'Marked in progress')}>In progress</button>
                    <button className="btn small primary" disabled={busy || !evidence.trim()} onClick={() => apply(() => api.setVerification(item.id, 'DONE', evidence), 'Verified with evidence')}>Verified</button>
                    <button className="btn small ghost" disabled={busy} onClick={() => apply(() => api.setVerification(item.id, 'FAILED', evidence || null), 'Marked failed')}>Failed</button>
                  </div>
                  {item.verifiedAt ? <p className="hint">Last evidence state change {new Date(item.verifiedAt).toLocaleString()}</p> : null}
                </div>

                <div className="wd-block">
                  <span className="eyebrow">Trail for this item</span>
                  {detail && detail.audit.length ? (
                    <ul className="timeline">
                      {detail.audit.slice(0, 8).map((a) => (
                        <li key={a.id}>
                          <b>{a.action.replace(/_/g, ' ').toLowerCase()}</b>
                          <span>{a.field ? `${a.field}: ${a.before || '—'} → ${a.after || '—'}` : (a.detail || '')}</span>
                          <small>{a.actor} · {new Date(a.at).toLocaleString()}</small>
                        </li>
                      ))}
                    </ul>
                  ) : <p className="hint">No entries yet.</p>}
                </div>
              </>
            )}
          </aside>
        </div>
      ) : null}
    </>
  );
}
