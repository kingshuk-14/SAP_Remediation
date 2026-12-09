import React, { useEffect, useState } from 'react';
import { api } from '../api';
import { ErrorBox, Loading, useToast } from './ui';

const STRATEGIES = [
  { key: 'minimal', label: 'Minimal fix', hint: 'Smallest change that runs on S/4HANA' },
  { key: 'modernize', label: 'Modernise 7.40+', hint: 'Constructor expressions, inline declarations' },
  { key: 'simplification', label: 'Simplification only', hint: 'Removed tables, lengths, transactions' },
  { key: 'clean-core', label: 'Clean core', hint: 'Prefer released APIs, flag what cannot move' },
  { key: 'explain', label: 'Explain only', hint: 'No code change — analysis' }
];

function DiffPane({ diff }) {
  return (
    <div className="ai-diff">
      {diff.map((l, i) => (
        <div key={i} className={'ai-line ' + l.type}>
          <span className="ai-ln">{l.type === 'add' ? '' : l.lineNo}</span>
          <span className="ai-lc">{l.type === 'add' ? '+' : l.type === 'del' ? '−' : ' '} {l.text || ' '}</span>
        </div>
      ))}
    </div>
  );
}

export default function AiRemediation() {
  const [status, setStatus] = useState(null);
  const [artifacts, setArtifacts] = useState([]);
  const [artifactId, setArtifactId] = useState('');
  const [strategy, setStrategy] = useState('minimal');
  const [instructions, setInstructions] = useState('');
  const [proposal, setProposal] = useState(null);
  const [history, setHistory] = useState([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [tab, setTab] = useState('diff');
  const toast = useToast();

  const loadHistory = () => api.aiProposals(artifactId || null).then(setHistory).catch(() => {});

  useEffect(() => {
    api.aiStatus().then(setStatus).catch((e) => setError(e.message));
    api.artifacts().then((list) => {
      setArtifacts(list);
      if (list.length) setArtifactId((v) => v || list[0].id);
    }).catch((e) => setError(e.message));
  }, []);

  useEffect(() => { if (artifactId) loadHistory(); }, [artifactId]);

  const run = async () => {
    setBusy(true);
    setError(null);
    setProposal(null);
    try {
      const p = await api.aiPropose({ artifactId, strategy, instructions });
      setProposal(p);
      setTab('diff');
      loadHistory();
      toast('Proposal ready', `${p.model} · ${p.latencyMs} ms`, 'ok');
    } catch (e) {
      setError(e.message);
      toast('Proposal failed', e.message, 'err');
    } finally {
      setBusy(false);
    }
  };

  const decide = async (accept) => {
    if (!proposal) return;
    setBusy(true);
    try {
      const updated = await api.aiDecide(proposal.id, accept);
      setProposal({ ...proposal, ...updated });
      loadHistory();
      toast(accept ? 'Proposal accepted' : 'Proposal rejected',
        accept ? 'Code stored as the remediated source — still needs compile and ATC re-check.' : 'Nothing was changed.',
        'ok');
    } catch (e) {
      toast('Decision failed', e.message, 'err');
    } finally {
      setBusy(false);
    }
  };

  if (error && !status) return <ErrorBox message={error} />;

  return (
    <>
      <div className="page-head">
        <div>
          <div className="docket"><span>AI REMEDIATION</span><span>HUMAN APPROVAL REQUIRED</span><span>PROPOSALS ONLY</span></div>
          <h1 className="page-title">Model-assisted <em>remediation</em></h1>
          <p className="page-sub">Send a source object to a configured language model and receive a proposal. Nothing is applied until you accept it, and every acceptance is audited against your account.</p>
        </div>
        {status ? (
          <div className={'ai-provider' + (status.simulated ? ' sim' : ' live')}>
            <span className="ai-pdot" />
            <div>
              <b>{status.simulated ? 'Simulator (no model)' : status.provider}</b>
              <span>{status.model} · {status.local ? 'local' : 'cloud'} · timeout {status.timeoutSeconds}s</span>
            </div>
          </div>
        ) : null}
      </div>

      {status && status.simulated ? (
        <div className="ai-banner">
          <b>No model is configured.</b> Requests are answered by the built-in deterministic simulator, and
          every proposal is labelled <em>SIMULATED</em>. Set <code>LLM_PROVIDER</code>,
          <code>LLM_BASE_URL</code>, <code>LLM_MODEL</code> and <code>LLM_API_KEY</code> to use a real model —
          Ollama on <code>localhost:11434</code> needs no key.
        </div>
      ) : null}

      <div className="ai-grid">
        <section className="panel ai-left">
          <div className="panel-head"><div className="t"><h2 className="panel-title">Request</h2></div></div>
          <div className="panel-body ai-form">
            <label className="ai-lab">Source object</label>
            <select className="select" value={artifactId} onChange={(e) => setArtifactId(e.target.value)}>
              {artifacts.map((a) => <option key={a.id} value={a.id}>{a.name} · {a.module}</option>)}
            </select>

            <label className="ai-lab">Strategy</label>
            <div className="ai-strats">
              {STRATEGIES.map((s) => (
                <button key={s.key} type="button" className={'ai-strat' + (strategy === s.key ? ' on' : '')}
                  onClick={() => setStrategy(s.key)}>
                  <b>{s.label}</b><span>{s.hint}</span>
                </button>
              ))}
            </div>

            <label className="ai-lab">Extra instruction (optional)</label>
            <textarea className="input" rows={2} value={instructions} onChange={(e) => setInstructions(e.target.value)}
              placeholder="e.g. keep the ALV field catalogue untouched" />

            <button className="btn primary" disabled={busy || !artifactId} onClick={run}>
              {busy ? 'Model working…' : 'Generate proposal'}
            </button>
            {status ? <p className="hint">Temperatures and token budget come from the server config; the key is never sent to the browser.</p> : null}
          </div>
        </section>

        <section className="panel ai-right">
          {busy && !proposal ? <Loading label="Waiting for the model" /> : null}
          {!proposal && !busy ? (
            <div className="empty">No proposal yet. Pick an object and generate one.</div>
          ) : null}
          {proposal ? (
            <>
              <div className="panel-head">
                <div className="t">
                  <h2 className="panel-title">{proposal.artifactName}</h2>
                  <span className="panel-note">
                    {proposal.model} · {proposal.strategy} · {proposal.latencyMs} ms
                    {proposal.simulated ? ' · SIMULATED' : ''}
                  </span>
                </div>
                <span className={'ai-status s-' + proposal.status.toLowerCase()}>{proposal.status}</span>
              </div>
              <div className="panel-body">
                {proposal.summary ? <p className="ai-summary">{proposal.summary}</p> : null}
                {proposal.rationale ? <p className="ai-rationale">{proposal.rationale}</p> : null}
                {proposal.warnings ? (
                  <ul className="warnlist">{proposal.warnings.split('\n').filter(Boolean).map((w) => <li key={w}>{w}</li>)}</ul>
                ) : null}
              </div>

              <div className="tabbar">
                {['diff', 'proposed', 'original'].map((t) => (
                  <button key={t} className={'tabbtn' + (tab === t ? ' on' : '')} onClick={() => setTab(t)}>
                    {t === 'diff' ? 'Diff' : t === 'proposed' ? 'Proposed' : 'Original'}
                  </button>
                ))}
              </div>
              {tab === 'diff' ? <DiffPane diff={proposal.diff || []} /> : null}
              {tab === 'proposed' ? <pre className="ai-code">{proposal.proposedCode}</pre> : null}
              {tab === 'original' ? <pre className="ai-code">{proposal.originalCode}</pre> : null}

              {proposal.status === 'PENDING' ? (
                <div className="ai-actions">
                  <button className="btn primary" disabled={busy} onClick={() => decide(true)}>Accept proposal</button>
                  <button className="btn ghost" disabled={busy} onClick={() => decide(false)}>Reject</button>
                  <span className="hint">Accepting stores the code as the remediated source; it is not compiled or activated.</span>
                </div>
              ) : (
                <p className="hint ai-decided">Decided by {proposal.decidedBy || '—'} · {proposal.status.toLowerCase()}</p>
              )}
            </>
          ) : null}
        </section>
      </div>

      <section className="panel">
        <div className="panel-head"><div className="t"><h2 className="panel-title">Proposal history</h2>
          <span className="panel-note">{history.length} ENTRIES</span></div></div>
        <div className="panel-body" style={{ padding: 0 }}>
          <table className="table">
            <thead><tr><th>When</th><th>Object</th><th>Model</th><th>Strategy</th><th>Status</th><th>By</th><th>Latency</th></tr></thead>
            <tbody>
              {history.length === 0 ? <tr><td colSpan={7} className="empty">Nothing generated yet.</td></tr> : null}
              {history.map((h) => (
                <tr key={h.id}>
                  <td>{h.createdAt ? new Date(h.createdAt).toLocaleString() : '—'}</td>
                  <td className="mono">{h.artifactName}</td>
                  <td>{h.model}{h.simulated ? <span className="ai-sim-tag">SIM</span> : null}</td>
                  <td>{h.strategy}</td>
                  <td><span className={'ai-status s-' + String(h.status).toLowerCase()}>{h.status}</span></td>
                  <td>{h.createdBy || '—'}</td>
                  <td>{h.latencyMs} ms</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </>
  );
}
