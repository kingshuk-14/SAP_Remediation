import React, { useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import { ErrorBox, Loading } from './ui';

const ACTIONS = ['ATC_IMPORT', 'USAGE_IMPORT', 'DECISION_SET', 'OWNER_SET', 'VERIFICATION_SET', 'VERIFICATION_CONTRADICTED', 'ARTIFACT_APPROVED', 'ARTIFACT_UNAPPROVED'];

export default function AuditTrail() {
  const [rows, setRows] = useState([]);
  const [loaded, setLoaded] = useState(false);
  const [error, setError] = useState(null);
  const [action, setAction] = useState('all');
  const [q, setQ] = useState('');

  useEffect(() => {
    api.audit({ limit: 500 })
      .then((r) => { setRows(r); setLoaded(true); })
      .catch((e) => { setError(e.message); setLoaded(true); });
  }, []);

  const filtered = useMemo(() => rows.filter((r) => {
    if (action !== 'all' && r.action !== action) return false;
    if (!q) return true;
    const t = q.toLowerCase();
    return r.entityId.toLowerCase().includes(t) || (r.detail || '').toLowerCase().includes(t)
      || (r.actor || '').toLowerCase().includes(t);
  }), [rows, action, q]);

  const actors = useMemo(() => Array.from(new Set(rows.map((r) => r.actor))).sort(), [rows]);

  return (
    <>
      <div className="page-head">
        <div>
          <div className="docket"><span>AUDIT TRAIL</span><span>APPEND-ONLY</span><span>NO EDIT · NO DELETE</span></div>
          <h1 className="page-title">Who changed <em>what</em></h1>
          <p className="page-sub">Every decision, owner change, verification and import is written here with the acting user, a timestamp and the before/after value. The table has no update or delete route.</p>
        </div>
      </div>

      <div className="panel wk-filters">
        <input className="input" placeholder="Search entity, detail or actor" value={q} onChange={(e) => setQ(e.target.value)} />
        <select className="select" value={action} onChange={(e) => setAction(e.target.value)}>
          <option value="all">All actions</option>
          {ACTIONS.map((a) => <option key={a} value={a}>{a.replace(/_/g, ' ').toLowerCase()}</option>)}
        </select>
        <span className="panel-note" style={{ marginLeft: 'auto' }}>{filtered.length} entries · {actors.length} actors</span>
      </div>

      {error ? <ErrorBox message={error} /> : null}
      {!loaded ? <Loading label="Loading audit trail" /> : null}

      {loaded && !error ? (
        <section className="panel">
          <div className="panel-body" style={{ padding: 0 }}>
            <table className="table audit">
              <thead>
                <tr><th>When</th><th>Actor</th><th>Action</th><th>Entity</th><th>Field</th><th>Change</th><th>Detail</th></tr>
              </thead>
              <tbody>
                {filtered.length === 0 ? <tr><td colSpan={7} className="empty">Nothing recorded for this filter.</td></tr> : null}
                {filtered.map((r) => (
                  <tr key={r.id}>
                    <td>{new Date(r.at).toLocaleString()}</td>
                    <td>{r.actor}</td>
                    <td><span className="chip">{r.action.replace(/_/g, ' ').toLowerCase()}</span></td>
                    <td className="mono">{r.entityId}</td>
                    <td>{r.field || '—'}</td>
                    <td className="mono">{r.field ? `${r.before || '—'} → ${r.after || '—'}` : '—'}</td>
                    <td className="detail">{r.detail || '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      ) : null}
    </>
  );
}
