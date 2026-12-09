import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { api, links } from '../api';
import { Loading, useToast } from './ui';
import { AnimatedNumber, FluidArea, FluidBars, FluidDonut, FluidGauge } from './fluidcharts';

const SEV_LABEL = { CRITICAL: 'Critical', HIGH: 'High', MEDIUM: 'Medium' };
const ST_LABEL = { OPEN: 'Open', MITIGATING: 'Mitigating', RESOLVED: 'Resolved' };
const DECISION_COLORS = {
  FIX: '#0070f2',
  RETIRE: '#e76500',
  REPLACE: '#7a4ddb',
  KEEP: '#8fa3b8',
  UNDECIDED: '#c7d2e0'
};
const STATUS_SERIES = [
  { key: 'ready', label: 'Ready', color: '#0070f2' },
  { key: 'remediated', label: 'Remediated', color: '#36a41d' },
  { key: 'inProgress', label: 'In progress', color: '#e76500' },
  { key: 'blocked', label: 'Blocked', color: '#d20a0a' },
  { key: 'idle', label: 'Not started', color: '#c7d2e0' }
];

function Kpi({ label, value, unit, sub, tag, tone, children }) {
  return (
    <article className="ex-kpi">
      <div className="ex-kpi-top">
        <span className="ex-kpi-lab">{label}</span>
        {tag ? <span className="ex-kpi-tag">{tag}</span> : null}
      </div>
      <div className="ex-kpi-val">
        <b style={tone ? { color: tone } : undefined}><AnimatedNumber value={value} /></b>
        {unit ? <small>{unit}</small> : null}
      </div>
      <div className="ex-kpi-sub">{sub}</div>
      {children}
    </article>
  );
}

export default function Dashboard({ dash, refresh }) {
  const [imps, setImps] = useState([]);
  const [sev, setSev] = useState('all');
  const [st, setSt] = useState('all');
  const [active, setActive] = useState(null);
  const [scope, setScope] = useState(null);
  const [live, setLive] = useState(false);
  const toast = useToast();

  const loadImps = useCallback(() => {
    api.impediments({ severity: sev, status: st, module: active || 'all' })
      .then(setImps)
      .catch((e) => toast('Could not load impediments', e.message, 'err'));
  }, [sev, st, active, toast]);

  useEffect(() => { loadImps(); }, [loadImps, dash]);
  useEffect(() => { api.scope().then(setScope).catch(() => {}); }, [dash]);

  useEffect(() => {
    if (!live) return undefined;
    const id = setInterval(() => refresh(), 20000);
    return () => clearInterval(id);
  }, [live, refresh]);

  if (!dash) return <Loading />;

  const s = dash.summary;
  const modules = dash.modules || [];
  const byModule = dash.findingsByModule || modules.map((m) => ({
    code: m.code, name: m.name, total: m.total, p1: 0, p2: 0, p3: 0, auto: 0
  }));
  const selected = active ? modules.find((m) => m.code === active) : null;

  const decisionSegments = useMemo(() => {
    if (!scope) return [];
    return [
      { key: 'FIX', label: 'Fix in place', value: scope.fix, color: DECISION_COLORS.FIX },
      { key: 'RETIRE', label: 'Retire', value: scope.retire, color: DECISION_COLORS.RETIRE },
      { key: 'REPLACE', label: 'Replace', value: scope.replace, color: DECISION_COLORS.REPLACE },
      { key: 'KEEP', label: 'Keep', value: scope.keep, color: DECISION_COLORS.KEEP },
      { key: 'UNDECIDED', label: 'Undecided', value: scope.undecided, color: DECISION_COLORS.UNDECIDED }
    ].filter((d) => d.value > 0);
  }, [scope]);

  const moduleSegments = byModule
    .filter((m) => m.total > 0)
    .map((m) => ({
      key: m.code,
      label: `${m.code} · ${m.name}`,
      value: m.total,
      color: (modules.find((x) => x.code === m.code) || {}).color || '#0070f2'
    }));

  const pick = (code) => setActive((prev) => (prev === code ? null : code));

  const shownImps = imps.filter((i) => (active ? i.module === active : true));
  const activeImps = shownImps.filter((i) => i.status !== 'RESOLVED').length;

  const kpiScope = selected
    ? { objects: selected.total, ready: selected.ready, remediated: selected.remediated, blocked: selected.blocked, hours: Math.round(s.hours * (selected.total / Math.max(1, s.objects))) }
    : { objects: s.objects, ready: s.ready, remediated: s.remediated, blocked: s.blocked, hours: s.hours };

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
            {s.objects} custom objects, {s.findings} ATC findings, {s.hours} h estimated.
            Click any chart segment or module code to filter the whole page.
          </p>
        </div>
        <div className="page-head-right">
          <button className={'ex-live' + (live ? ' on' : '')} onClick={() => setLive((v) => !v)}
            aria-pressed={live} title="Refresh every 20 seconds">
            <i /> {live ? 'Live' : 'Live off'}
          </button>
          <a className="btn ghost" href={links.progress}>Progress report</a>
          <button className="btn primary" onClick={() => { refresh(); api.scope().then(setScope).catch(() => {}); toast('Dashboard refreshed', 'Metrics recomputed from the server.', 'ok'); }}>
            Refresh
          </button>
        </div>
      </div>

      {active ? (
        <div className="ex-chiprow">
          <span className="ex-chip">
            Filtered to <b>{active}</b> · {selected && selected.name}
            <button onClick={() => setActive(null)} aria-label="Clear filter">✕</button>
          </span>
          <span className="ex-chip-ghost">{activeImps} active impediments in this module</span>
        </div>
      ) : null}

      <div className="ex-flow" aria-label="Migration pipeline">
        {dash.pipeline.map((stage, i) => (
          <div key={stage.label} className="ex-flow-cell">
            <span className="ex-flow-n">{String(i + 1).padStart(2, '0')}</span>
            <span className="ex-flow-lab">{stage.label}</span>
            <span className="ex-flow-val"><b><AnimatedNumber value={stage.value} /></b>{stage.unit}</span>
            <span className="ex-flow-track"><i style={{ width: `${Math.min(100, Math.max(0, stage.pct))}%` }} /></span>
          </div>
        ))}
      </div>

      <div className="ex-kpis">
        <Kpi label="Custom objects" tag={active || 'Scope'} value={kpiScope.objects} unit="OBJ"
          sub={<><b>{s.completion}%</b> complete · {modules.length} modules</>}>
          <span className="ex-mini"><i style={{ width: `${Math.min(100, s.completion)}%` }} /></span>
        </Kpi>
        <Kpi label="ATC findings" tag="Evidence" value={s.findings} unit="FIND"
          sub={<><b>{s.p1}</b> P1 · <b>{s.p2}</b> P2 · <b>{s.p3}</b> P3</>} />
        <Kpi label="Ready for export" tag="Approved" value={kpiScope.ready} unit="OBJ" tone="var(--brand-dark)"
          sub={<>of {kpiScope.objects} in scope</>} />
        <Kpi label="Remediated" value={kpiScope.remediated} unit="OBJ" tone="var(--positive)"
          sub={<><b>{s.autoPct}%</b> automated by rule pack</>} />
        <Kpi label="Blocked" value={kpiScope.blocked} unit="OBJ" tone="var(--critical)"
          sub={<><b>{s.activeImpediments}</b> active impediments</>} />
        <Kpi label="Effort" value={kpiScope.hours} unit="HRS" sub={<>across {modules.length} modules</>} />
      </div>

      <div className="ex-grid ex-2">
        <section className="ex-card">
          <header className="ex-head">
            <h2 className="ex-title">Readiness composition by module</h2>
            <span className="ex-note">Hover to inspect · click to filter</span>
          </header>
          <div className="ex-body">
            <FluidArea rows={modules} series={STATUS_SERIES} activeCode={active} onPick={pick} height={290} />
          </div>
        </section>

        <section className="ex-card">
          <header className="ex-head">
            <h2 className="ex-title">Findings share</h2>
            <span className="ex-note">CLICK A MODULE</span>
          </header>
          <div className="ex-body">
            <FluidDonut segments={moduleSegments} centreLabel="FINDINGS"
              activeKey={active} onPick={pick} size={200} />
          </div>
        </section>
      </div>

      <div className="ex-grid ex-2b">
        <section className="ex-card">
          <header className="ex-head">
            <h2 className="ex-title">Findings by priority</h2>
            <span className="ex-note">PER MODULE</span>
          </header>
          <div className="ex-body">
            <FluidBars rows={byModule}
              series={[
                { key: 'p1', label: 'P1 critical', color: '#d20a0a' },
                { key: 'p2', label: 'P2 high', color: '#e76500' },
                { key: 'p3', label: 'P3 medium', color: '#0070f2' }
              ]}
              activeCode={active} onPick={pick} height={240} />
          </div>
        </section>

        <section className="ex-card">
          <header className="ex-head">
            <h2 className="ex-title">Delivery readiness</h2>
          </header>
          <div className="ex-body ex-gauge-wrap">
            <FluidGauge pct={dash.readiness.scopePct} label="IN SCOPE READY"
              sub={`${dash.readiness.approved} approved · ${dash.readiness.review} in review · ${dash.readiness.hours} h`} />
          </div>
        </section>

        <section className="ex-card">
          <header className="ex-head">
            <h2 className="ex-title">Decision mix</h2>
            <span className="ex-note">{scope ? `${scope.total} FINDINGS` : 'LOADING'}</span>
          </header>
          <div className="ex-body">
            {decisionSegments.length ? (
              <div className="ex-mix">
                {decisionSegments.map((d) => {
                  const tot = decisionSegments.reduce((a, x) => a + x.value, 0) || 1;
                  return (
                    <div key={d.key} className="ex-mix-row">
                      <span className="ex-mix-lab">{d.label}</span>
                      <span className="ex-mix-track">
                        <i style={{ width: `${(d.value / tot) * 100}%`, background: d.color }} />
                      </span>
                      <b>{d.value}</b>
                    </div>
                  );
                })}
              </div>
            ) : <p className="ex-empty">No decision data yet.</p>}
          </div>
        </section>
      </div>

      <div className="ex-grid ex-2c">
        <section className="ex-card">
          <header className="ex-head">
            <h2 className="ex-title">Module tracker</h2>
            <span className="ex-note">CLICK A ROW TO FILTER</span>
          </header>
          <div className="ex-tablewrap">
            <table className="ex-table">
              <thead>
                <tr><th>Module</th><th>Total</th><th>Ready</th><th>Remediated</th><th>Blocked</th><th>Progress</th></tr>
              </thead>
              <tbody>
                {modules.map((m) => (
                  <tr key={m.code} className={active === m.code ? 'on' : ''} onClick={() => pick(m.code)}>
                    <td><span className="ex-dot" style={{ background: m.color }} /> <b>{m.code}</b> <span className="ex-dim">{m.name}</span></td>
                    <td>{m.total}</td>
                    <td>{m.ready}</td>
                    <td>{m.remediated}</td>
                    <td className={m.blocked ? 'bad-num' : ''}>{m.blocked}</td>
                    <td>
                      <span className="ex-track2"><i style={{ width: `${Math.min(100, m.pct)}%` }} /></span>
                      <span className="ex-pct">{Math.round(m.pct)}%</span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>

        <section className="ex-card">
          <header className="ex-head">
            <h2 className="ex-title">Impediments</h2>
            <div className="ex-seg">
              {['all', 'CRITICAL', 'HIGH', 'MEDIUM'].map((v) => (
                <button key={v} className={sev === v ? 'on' : ''} onClick={() => setSev(v)}>
                  {v === 'all' ? 'All' : SEV_LABEL[v]}
                </button>
              ))}
            </div>
          </header>
          <ul className="ex-imps">
            {shownImps.length === 0 ? <li className="ex-empty">Nothing matches this filter.</li> : null}
            {shownImps.slice(0, 6).map((i) => (
              <li key={i.id} className="ex-imp">
                <span className={'ex-sev s-' + i.severity.toLowerCase()}>{SEV_LABEL[i.severity]}</span>
                <div className="ex-imp-body">
                  <b>{i.title}</b>
                  <span>{i.module} · {i.owner} · {i.age}d · {i.status}</span>
                </div>
                <button className="ex-imp-btn" onClick={() => api.cycleImpediment(i.id)
                  .then(() => { loadImps(); refresh(); toast('Impediment advanced', `${i.id} → ${ST_LABEL[i.status]}`, 'ok'); })
                  .catch((e) => toast('Update failed', e.message, 'err'))}>Advance</button>
              </li>
            ))}
          </ul>
        </section>
      </div>
    </>
  );
}
