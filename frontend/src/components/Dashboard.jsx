import React, { useCallback, useEffect, useState } from 'react';
import { api, links } from '../api';
import { Loading, useToast } from './ui';
import { Donut, StackedColumns, SERIES } from './charts';

const SEV_LABEL = { CRITICAL: 'Critical', HIGH: 'High', MEDIUM: 'Medium' };
const ST_LABEL = { OPEN: 'Open', MITIGATING: 'Mitigating', RESOLVED: 'Resolved' };

function Gauge({ pct, label, size = 132 }) {
  const r = size / 2 - 11;
  const c = 2 * Math.PI * r;
  return (
    <div className="ring" style={{ width: size, height: size, flex: `0 0 ${size}px` }}>
      <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} aria-hidden="true">
        <circle className="gauge-track" cx={size / 2} cy={size / 2} r={r} strokeWidth="11" />
        <circle className="gauge-val" cx={size / 2} cy={size / 2} r={r} strokeWidth="11"
          strokeDasharray={c} strokeDashoffset={c - (Math.min(100, Math.max(0, pct)) / 100) * c} />
      </svg>
      <div className="ring-mid">
        <b>{Math.round(pct)}%</b>
        <span>{label}</span>
      </div>
    </div>
  );
}

function Kpi({ label, value, unit, sub, tag, tone, children }) {
  return (
    <article className="kpi">
      <div className="kpi-top">
        <div className="kpi-lab">{label}</div>
        {tag ? <span className="kpi-tag">{tag}</span> : null}
      </div>
      <div className="kpi-val">
        <b style={tone ? { color: tone } : undefined}>{value}</b>
        {unit ? <small>{unit}</small> : null}
      </div>
      <div className="kpi-sub">{sub}</div>
      {children}
    </article>
  );
}

export default function Dashboard({ dash, refresh }) {
  const [imps, setImps] = useState([]);
  const [sev, setSev] = useState('all');
  const [st, setSt] = useState('all');
  const [mod, setMod] = useState('all');
  const [focus, setFocus] = useState(null);
  const toast = useToast();

  const loadImps = useCallback(() => {
    api.impediments({ severity: sev, status: st, module: mod })
      .then(setImps)
      .catch((e) => toast('Could not load impediments', e.message, 'err'));
  }, [sev, st, mod, toast]);

  useEffect(() => { loadImps(); }, [loadImps, dash]);

  if (!dash) return <Loading />;
  const s = dash.summary;

  const cycle = (id, title) => {
    api.cycleImpediment(id)
      .then((updated) => {
        toast('Impediment updated', `${id} · ${title} → ${ST_LABEL[updated.status]}`, updated.status === 'RESOLVED' ? 'ok' : 'warn');
        loadImps();
        refresh();
      })
      .catch((e) => toast('Update failed', e.message, 'err'));
  };

  const maxModuleTotal = Math.max(1, ...dash.modules.map((m) => m.total));
  const shownImps = focus ? imps.filter((i) => i.module === focus) : imps;
  const active = shownImps.filter((i) => i.status !== 'RESOLVED').length;

  const byModule = dash.findingsByModule || dash.modules.map((m) => ({
    code: m.code, name: m.name, total: 0, p1: 0, p2: 0, p3: 0, auto: 0
  }));

  const autoPctOf = (m) => (m.total ? Math.round((m.auto / m.total) * 100) : 0);

  return (
    <>
      <div className="page-head">
        <div>
          <div className="docket">
            <span>Programme <b>CC-2026-0412</b></span>
            <span>Target <b>{dash.target}</b></span>
            <span>{dash.mode}</span>
          </div>
          <h1 className="page-title">Custom code remediation <em>control</em></h1>
          <p className="page-sub">
            ECC to S/4HANA RISE conversion. Scope, ATC findings, remediation progress and blockers for the
            {` ${s.objects} `} custom objects in this wave.
          </p>
        </div>
        <div className="page-head-right">
          <a className="btn ghost" href={links.progress}>Progress report</a>
          <button className="btn primary" onClick={() => { refresh(); toast('Dashboard refreshed', 'Metrics recomputed from the server.', 'ok'); }}>
            Refresh
          </button>
        </div>
      </div>

      <div className="pipeline" aria-label="Migration pipeline">
        {dash.pipeline.map((stage, i) => (
          <div key={stage.label} className={'pipe-cell' + (i === 5 && stage.value ? ' done' : i === 4 ? ' warn' : '')}>
            <span className="n">{String(i + 1).padStart(2, '0')}</span>
            <div className="pipe-lab">{stage.label}</div>
            <div className="pipe-val"><b>{stage.value.toLocaleString()}</b><span>{stage.unit}</span></div>
            <div className="pipe-bar"><i style={{ width: `${Math.min(100, Math.max(0, stage.pct))}%` }} /></div>
          </div>
        ))}
      </div>

      <div className="kpis">
        <Kpi label="Custom objects" tag="Scope" value={s.objects.toLocaleString()} unit="OBJ"
          sub={<><b>{s.completion}%</b> complete across <b>{dash.modules.length}</b> modules</>}>
          <div className="mini-seg">
            <i style={{ width: `${(s.ready / Math.max(1, s.objects)) * 100}%`, background: '#0070f2' }} />
            <i style={{ width: `${(s.remediated / Math.max(1, s.objects)) * 100}%`, background: '#36a41d' }} />
            <i style={{ width: `${(s.inProgress / Math.max(1, s.objects)) * 100}%`, background: '#e76500' }} />
            <i style={{ width: `${(s.blocked / Math.max(1, s.objects)) * 100}%`, background: '#d20a0a' }} />
          </div>
        </Kpi>

        <Kpi label="ATC findings" tag="Priority" value={s.findings.toLocaleString()} unit="TOTAL"
          sub={<><b>{s.p1}</b> priority 1 · <b>{s.p2}</b> priority 2</>}>
          <div className="pri-chips">
            <div className="pri-chip p1"><span>P1</span><b>{s.p1}</b></div>
            <div className="pri-chip p2"><span>P2</span><b>{s.p2}</b></div>
            <div className="pri-chip p3"><span>P3</span><b>{s.p3}</b></div>
          </div>
        </Kpi>

        <Kpi label="Auto-remediated" tag="Rule pack" value={s.autoPct} unit="%" tone="var(--positive)"
          sub={<><b>{s.auto}</b> of {s.findings} findings covered by rules</>}>
          <div className="mini-seg" style={{ marginTop: 16 }}>
            <i style={{ width: `${s.autoPct}%`, background: '#36a41d' }} />
          </div>
        </Kpi>

        <Kpi label="Effort saved" tag="Estimate" value={s.hours.toLocaleString()} unit="H"
          sub={<>At <b>2.4 h</b> per auto-fixed finding</>}>
          <div className="mini-bars">
            {dash.modules.map((m) => (
              <i key={m.code} className={m.pct > 55 ? 'hot' : ''}
                style={{ height: `${Math.max(12, (m.total / maxModuleTotal) * 100)}%` }}
                title={`${m.code}: ${m.total} objects`} />
            ))}
          </div>
        </Kpi>

        <Kpi label="Ready for export" tag="Queue" value={s.ready.toLocaleString()} unit="OBJ"
          sub={<><b>{s.approved}</b> approved · {dash.readiness.scopePct}% of scope</>}>
          <div className="mini-seg" style={{ marginTop: 16 }}>
            <i style={{ width: `${dash.readiness.scopePct}%`, background: '#0070f2' }} />
          </div>
        </Kpi>

        <Kpi label="Active impediments" tag="Risk" value={s.activeImpediments} unit="OPEN"
          tone={s.activeImpediments ? 'var(--critical)' : undefined}
          sub={<><b>{s.critical}</b> critical · <b>{s.high}</b> high · <b>{s.medium}</b> medium</>}>
          <div className="kpi-dots">
            {Array.from({ length: Math.min(s.critical, 12) }).map((_, i) => (
              <span key={'c' + i} className="sev-dot" style={{ background: '#d20a0a' }} />
            ))}
            {Array.from({ length: Math.min(s.high, 12) }).map((_, i) => (
              <span key={'h' + i} className="sev-dot" style={{ background: '#e76500' }} />
            ))}
            {Array.from({ length: Math.min(s.medium, 12) }).map((_, i) => (
              <span key={'m' + i} className="sev-dot" style={{ background: '#0070f2' }} />
            ))}
          </div>
        </Kpi>
      </div>

      <div className="dash-grid" style={{ gridTemplateColumns: 'minmax(0, 1.65fr) minmax(300px, 1fr)' }}>
        <section className="panel chart-card">
          <div className="panel-head">
            <div className="t">
              <h2 className="panel-title">ATC findings by module</h2>
              <span className="panel-note">Split by priority</span>
            </div>
            <div className="panel-actions">
              <div className="chart-legend">
                {SERIES.priority.map((x) => (
                  <span key={x.key}><i style={{ background: x.color }} />{x.label}</span>
                ))}
              </div>
            </div>
          </div>
          <div className="chart-body">
            <StackedColumns data={byModule} series={SERIES.priority.map((x, i) => ({ ...x, top: i === 0 }))} />
          </div>
        </section>

        <section className="panel chart-card">
          <div className="panel-head">
            <div className="t">
              <h2 className="panel-title">Priority mix</h2>
              <span className="panel-note">Findings</span>
            </div>
          </div>
          <div className="chart-body">
            <Donut
              total={s.findings}
              centreLabel="Findings"
              segments={[
                { label: 'Priority 1', value: s.p1, color: '#d20a0a' },
                { label: 'Priority 2', value: s.p2, color: '#e76500' },
                { label: 'Priority 3', value: s.p3, color: '#0070f2' }
              ]}
            />
            <div className="chart-stats">
              <div className="chart-stat"><span>Auto-fixable</span><b className="g">{s.auto}</b></div>
              <div className="chart-stat"><span>Manual review</span><b className="c">{s.findings - s.auto}</b></div>
            </div>
          </div>
        </section>
      </div>

      <div className="dash-grid">
        <section className="panel">
          <div className="panel-head">
            <div className="t">
              <h2 className="panel-title">Module progress</h2>
              <span className="panel-note">{dash.modules.length} application areas</span>
            </div>
            <div className="panel-actions">
              <div className="legend">
                <span><i style={{ background: '#0070f2' }} />Ready</span>
                <span><i style={{ background: '#36a41d' }} />Remediated</span>
                <span><i style={{ background: '#e76500' }} />In progress</span>
                <span><i style={{ background: '#d20a0a' }} />Blocked</span>
                <span><i style={{ background: '#c7d2e0' }} />Not started</span>
              </div>
            </div>
          </div>
          <div className="modlist">
            {dash.modules.map((m) => (
              <button key={m.code} className={'modrow' + (focus === m.code ? ' on' : '')}
                aria-pressed={focus === m.code}
                onClick={() => setFocus(focus === m.code ? null : m.code)}
                title={`Focus ${m.code}`}>
                <span className="modcode">{m.code}</span>
                <span className="modname">{m.name}</span>
                <span className="modbar" aria-hidden="true">
                  <i style={{ width: `${(m.ready / Math.max(1, m.total)) * 100}%`, background: '#0070f2' }} />
                  <i style={{ width: `${(m.remediated / Math.max(1, m.total)) * 100}%`, background: '#36a41d' }} />
                  <i style={{ width: `${(m.inProgress / Math.max(1, m.total)) * 100}%`, background: '#e76500' }} />
                  <i style={{ width: `${(m.blocked / Math.max(1, m.total)) * 100}%`, background: '#d20a0a' }} />
                  <i style={{ width: `${(m.idle / Math.max(1, m.total)) * 100}%`, background: '#c7d2e0' }} />
                </span>
                <span className="modpct">{Math.round(m.pct)}%</span>
                <span className="modtot">{m.total}</span>
              </button>
            ))}
          </div>
          <div className="panel-head" style={{ minHeight: 38, padding: '8px 18px', borderTop: '1px solid var(--line)' }}>
            <div className="t"><span className="eyebrow">Breakdown</span></div>
            <div className="panel-actions">
              <span className="count-lab">{focus ? `${focus} focused · click again to clear` : 'Click a row to focus'}</span>
            </div>
          </div>
          <div className="table-wrap">
            <table className="tbl tbl-compact">
              <thead>
                <tr>
                  <th>Module</th><th className="num">Objects</th><th className="num">Ready</th>
                  <th className="num">Remediated</th><th className="num">In prog.</th><th className="num">Blocked</th>
                  <th className="num">Not started</th><th>Completion</th>
                </tr>
              </thead>
              <tbody>
                {dash.modules.filter((m) => !focus || m.code === focus).map((m) => (
                  <tr key={m.code}>
                    <td><span className="mono" style={{ fontWeight: 600 }}>{m.code}</span></td>
                    <td className="num">{m.total}</td>
                    <td className="num" style={{ color: 'var(--brand-dark)' }}>{m.ready}</td>
                    <td className="num" style={{ color: 'var(--positive)' }}>{m.remediated}</td>
                    <td className="num" style={{ color: 'var(--warning)' }}>{m.inProgress}</td>
                    <td className="num" style={{ color: 'var(--critical)' }}>{m.blocked}</td>
                    <td className="num muted">{m.idle}</td>
                    <td>
                      <div className="pct-cell">
                        <span className="pct-rail"><i style={{ width: `${m.pct}%` }} /></span>
                        <b>{Math.round(m.pct)}%</b>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>

        <div className="side-stack">
          <section className="panel">
            <div className="panel-head">
              <div className="t"><h2 className="panel-title">Export readiness</h2></div>
              <div className="panel-actions"><span className="panel-note">Live</span></div>
            </div>
            <div className="panel-body">
              <div className="ring-wrap">
                <Gauge pct={dash.readiness.scopePct} label="Scope ready" />
                <div className="ring-stats">
                  <div className="rstat"><span>Approved artifacts</span><b className="g">{dash.readiness.approved}</b></div>
                  <div className="rstat"><span>In review</span><b>{dash.readiness.review}</b></div>
                  <div className="rstat"><span>Blocked objects</span><b>{dash.readiness.blocked}</b></div>
                  <div className="rstat"><span>Effort saved</span><b>{dash.readiness.hours} h</b></div>
                </div>
              </div>
            </div>
          </section>

          <section className="panel">
            <div className="panel-head">
              <div className="t"><h2 className="panel-title">Top simplification items</h2></div>
              <div className="panel-actions"><span className="panel-note">By volume</span></div>
            </div>
            {dash.topItems.map((t) => (
              <div className="find-item" key={t.label}>
                <div className="find-top">
                  <span className="find-name">{t.label}</span>
                  <span className="find-count">{t.count}</span>
                </div>
                <div className="find-meta">
                  <span className="find-ref">{t.ref}</span>
                  <span className={'tag ' + (t.auto ? 'g' : 'a')} style={{ marginLeft: 'auto' }}>
                    {t.auto ? `${Math.round((t.auto / t.count) * 100)}% auto` : 'manual'}
                  </span>
                </div>
                <div className="find-bar"><i style={{ width: `${t.pct}%` }} /></div>
              </div>
            ))}
          </section>

          <section className="panel">
            <div className="panel-head">
              <div className="t"><h2 className="panel-title">Next actions</h2></div>
              <div className="panel-actions"><span className="panel-note">Prioritised</span></div>
            </div>
            <div className="next-list">
              {dash.nextActions.map((a) => (
                <a className="next-row" key={a.num}
                  href={a.act === 'blockers' ? '#impediments' : (a.act === 'import' ? '/import' : a.act === 'workbench' ? '/workbench' : '/export')}>
                  <span className="next-num">{a.num}</span>
                  <span className="next-main"><b>{a.title}</b><span>{a.sub}</span></span>
                  <span className="next-go">›</span>
                </a>
              ))}
            </div>
          </section>
        </div>
      </div>

      <section className="panel" id="impediments">
        <div className="panel-head">
          <div className="t">
            <h2 className="panel-title">Impediments and risks</h2>
            <span className="panel-note">{active} active</span>
          </div>
          <div className="panel-actions">
            <a className="btn ghost small" href={links.impediments}>Export blockers</a>
          </div>
        </div>
        <div className="filterbar">
          <div className="fgroup">
            <span className="fl">Severity</span>
            {['all', 'CRITICAL', 'HIGH', 'MEDIUM'].map((v) => (
              <button key={v} className={'chip' + (sev === v ? ' on' : '')} onClick={() => setSev(v)}>
                {v !== 'all' && <span className="sev-dot" style={{ background: v === 'CRITICAL' ? '#d20a0a' : v === 'HIGH' ? '#e76500' : '#0070f2' }} />}
                {v === 'all' ? 'All' : SEV_LABEL[v]}
              </button>
            ))}
          </div>
          <div className="fgroup" style={{ marginLeft: 6 }}>
            <span className="fl">Status</span>
            {['all', 'OPEN', 'MITIGATING', 'RESOLVED'].map((v) => (
              <button key={v} className={'chip' + (st === v ? ' on' : '')} onClick={() => setSt(v)}>
                {v === 'all' ? 'All' : ST_LABEL[v]}
              </button>
            ))}
          </div>
          <select className="select" value={mod} onChange={(e) => setMod(e.target.value)} aria-label="Filter by module">
            <option value="all">All modules</option>
            {dash.modules.map((m) => <option key={m.code} value={m.code}>{m.code} — {m.name}</option>)}
          </select>
          <span className="filter-spacer" />
          <span className="count-lab">{shownImps.length} items · {active} active</span>
        </div>
        <div className="table-wrap">
          <table className="tbl">
            <thead>
              <tr>
                <th style={{ width: 96 }}>Severity</th><th>Impediment</th><th style={{ width: 78 }}>Module</th>
                <th style={{ width: 168 }}>Owner</th><th style={{ width: 132 }}>Status</th><th style={{ width: 64 }} />
              </tr>
            </thead>
            <tbody>
              {shownImps.length === 0 && (
                <tr><td colSpan={6}>
                  <div className="empty"><b>No blockers match this filter</b><span>Clear the severity, status or module filter.</span></div>
                </td></tr>
              )}
              {shownImps.map((i) => (
                <tr key={i.id}>
                  <td><span className={'sev ' + i.severity.toLowerCase()}>{SEV_LABEL[i.severity]}</span></td>
                  <td>
                    <div className="imp-title">{i.title}</div>
                    <div className="imp-detail">{i.detail}</div>
                    <div className="imp-id" style={{ marginTop: 4 }}>{i.id} · {i.age} days open</div>
                  </td>
                  <td><span className="modcode" style={{ display: 'inline-block', padding: '4px 8px' }}>{i.module}</span></td>
                  <td><span className="owner"><span className="avatar">{i.initials}</span><span>{i.owner}</span></span></td>
                  <td>
                    <button className="status-btn" onClick={() => cycle(i.id, i.title)} title="Cycle open → mitigating → resolved">
                      <span className={'st ' + i.status.toLowerCase()}><i />{ST_LABEL[i.status]}</span>
                    </button>
                  </td>
                  <td className="imp-actions">
                    <span className={'toggle-mini' + (i.status !== 'RESOLVED' ? ' on' : '')}
                      role="button" tabIndex={0}
                      aria-label={`Toggle resolved state for ${i.title}`}
                      onClick={() => cycle(i.id, i.title)}
                      onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); cycle(i.id, i.title); } }} />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </>
  );
}
