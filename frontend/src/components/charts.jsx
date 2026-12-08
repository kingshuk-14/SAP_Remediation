import React, { useId, useState } from 'react';

const PALETTE = {
  p1: '#d20a0a',
  p2: '#e76500',
  p3: '#0070f2',
  ready: '#0070f2',
  remediated: '#36a41d',
  progress: '#e76500',
  blocked: '#d20a0a',
  idle: '#c7d2e0'
};

/** Donut with a centre total. Segments are arcs; hover shows the exact value. */
export function Donut({ segments, total, centreLabel = 'TOTAL', size = 190, thickness = 22 }) {
  const [hover, setHover] = useState(null);
  const r = (size - thickness) / 2;
  const c = 2 * Math.PI * r;
  const sum = segments.reduce((a, s) => a + s.value, 0) || 1;
  let offset = 0;

  return (
    <div className="donut-wrap" style={{ display: 'flex', alignItems: 'center', gap: 22, flexWrap: 'wrap' }}>
      <div style={{ position: 'relative', width: size, height: size, flex: `0 0 ${size}px` }}>
        <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} role="img"
          aria-label={segments.map((s) => `${s.label}: ${s.value}`).join(', ')}>
          <g transform={`rotate(-90 ${size / 2} ${size / 2})`}>
            <circle className="donut-track" cx={size / 2} cy={size / 2} r={r} strokeWidth={thickness} />
            {segments.map((s) => {
              const len = (s.value / sum) * c;
              const dash = `${Math.max(0, len - 2)} ${c - Math.max(0, len - 2)}`;
              const el = (
                <circle
                  key={s.label}
                  className="donut-seg"
                  cx={size / 2} cy={size / 2} r={r}
                  stroke={s.color}
                  strokeWidth={hover === s.label ? thickness + 4 : thickness}
                  strokeDasharray={dash}
                  strokeDashoffset={-offset}
                  onMouseEnter={() => setHover(s.label)}
                  onMouseLeave={() => setHover(null)}
                  style={{ cursor: 'pointer' }}
                >
                  <title>{`${s.label}: ${s.value} (${Math.round((s.value / sum) * 100)}%)`}</title>
                </circle>
              );
              offset += len;
              return el;
            })}
          </g>
        </svg>
        <div style={{
          position: 'absolute', inset: 0, display: 'flex', flexDirection: 'column',
          alignItems: 'center', justifyContent: 'center', textAlign: 'center', pointerEvents: 'none'
        }}>
          <span className="donut-center-num">{hover ? segments.find((s) => s.label === hover).value : total}</span>
          <span className="donut-center-lab">{hover || centreLabel}</span>
        </div>
      </div>
      <div style={{ flex: 1, minWidth: 150 }}>
        {segments.map((s) => (
          <div key={s.label}
            onMouseEnter={() => setHover(s.label)}
            onMouseLeave={() => setHover(null)}
            style={{
              display: 'flex', alignItems: 'center', gap: 9, padding: '7px 0',
              borderBottom: '1px solid var(--line)', cursor: 'default'
            }}>
            <span style={{ width: 9, height: 9, borderRadius: 2, background: s.color, flex: '0 0 9px' }} />
            <span style={{ fontSize: 11.5, color: 'var(--muted)', flex: 1 }}>{s.label}</span>
            <b style={{ font: '600 12px/1 var(--sans)', color: 'var(--text)' }}>{s.value}</b>
            <span style={{ font: '500 10.5px/1 var(--mono)', color: 'var(--dim)', width: 36, textAlign: 'right' }}>
              {Math.round((s.value / sum) * 100)}%
            </span>
          </div>
        ))}
      </div>
    </div>
  );
}

/** Stacked column chart: one column per module, one segment per priority. */
export function StackedColumns({ data, series, height = 250, labelKey = 'code' }) {
  const gid = useId().replace(/:/g, '');
  const W = 720;
  const H = height;
  const pad = { top: 12, right: 8, bottom: 34, left: 34 };
  const innerW = W - pad.left - pad.right;
  const innerH = H - pad.top - pad.bottom;
  const max = Math.max(1, ...data.map((d) => series.reduce((a, s) => a + (d[s.key] || 0), 0)));
  const niceMax = Math.ceil(max / 10) * 10 || 10;
  const band = innerW / Math.max(1, data.length);
  const barW = Math.min(46, band * 0.56);
  const ticks = 4;

  return (
    <svg className="svg-chart" viewBox={`0 0 ${W} ${H}`} role="img"
      aria-label={`Findings by module, split by priority: ${data.map((d) => `${d[labelKey]} ${series.reduce((a, s) => a + (d[s.key] || 0), 0)}`).join(', ')}`}>
      <defs>
        <linearGradient id={'g' + gid} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor="#4d9bf5" />
          <stop offset="100%" stopColor="#0070f2" />
        </linearGradient>
      </defs>
      {Array.from({ length: ticks + 1 }).map((_, i) => {
        const y = pad.top + (innerH / ticks) * i;
        const val = Math.round(niceMax - (niceMax / ticks) * i);
        return (
          <g key={i}>
            <line className="grid-line" x1={pad.left} y1={y} x2={W - pad.right} y2={y} />
            <text className="axis-label" x={pad.left - 8} y={y + 3.5} textAnchor="end">{val}</text>
          </g>
        );
      })}
      {data.map((d, i) => {
        const x = pad.left + band * i + (band - barW) / 2;
        let acc = 0;
        return (
          <g key={d[labelKey] || i}>
            {series.map((s) => {
              const v = d[s.key] || 0;
              if (!v) return null;
              const h = (v / niceMax) * innerH;
              const y = pad.top + innerH - acc - h;
              acc += h;
              return (
                <rect
                  key={s.key}
                  className="bar-seg"
                  x={x} y={y} width={barW} height={Math.max(1, h)}
                  fill={s.color} rx={s.top ? 3 : 0}
                >
                  <title>{`${d.name || d[labelKey]} · ${s.label}: ${v}`}</title>
                </rect>
              );
            })}
            <text className="axis-label mid" x={x + barW / 2} y={H - 20} textAnchor="middle" style={{ fontWeight: 600 }}>
              {d[labelKey]}
            </text>
            <text className="axis-label" x={x + barW / 2} y={H - 7} textAnchor="middle">
              {series.reduce((a, s) => a + (d[s.key] || 0), 0)}
            </text>
          </g>
        );
      })}
      <line className="axis-line" x1={pad.left} y1={H - pad.bottom} x2={W - pad.right} y2={H - pad.bottom} />
    </svg>
  );
}

/** Horizontal 100% bar: one row per module, split by remediation state. */
export function CoverageBars({ rows, segments, showValues = true }) {
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
      {rows.map((r) => {
        const total = Math.max(1, segments.reduce((a, s) => a + (r[s.key] || 0), 0));
        return (
          <div key={r.code} style={{ display: 'grid', gridTemplateColumns: '58px 1fr 46px', gap: 10, alignItems: 'center' }}>
            <span style={{ font: '600 10.5px/1 var(--sans)', color: 'var(--text-2)', letterSpacing: '.04em' }}>{r.code}</span>
            <div style={{ height: 12, borderRadius: 6, background: 'var(--surface-3)', display: 'flex', overflow: 'hidden' }}
              title={segments.map((s) => `${s.label}: ${r[s.key] || 0}`).join(' · ')}>
              {segments.map((s) => (
                <i key={s.key} className="bar-seg" style={{ width: `${((r[s.key] || 0) / total) * 100}%`, background: s.color, display: 'block' }} />
              ))}
            </div>
            <span style={{ font: '600 11px/1 var(--mono)', color: 'var(--text)', textAlign: 'right' }}>
              {showValues ? Math.round((((r.ready || 0) + (r.remediated || 0)) / total) * 100) + '%' : ''}
            </span>
          </div>
        );
      })}
    </div>
  );
}

export const SERIES = {
  priority: [
    { key: 'p1', label: 'Priority 1', color: PALETTE.p1 },
    { key: 'p2', label: 'Priority 2', color: PALETTE.p2 },
    { key: 'p3', label: 'Priority 3', color: PALETTE.p3 }
  ],
  status: [
    { key: 'ready', label: 'Ready for export', color: PALETTE.ready },
    { key: 'remediated', label: 'Remediated', color: PALETTE.remediated },
    { key: 'inProgress', label: 'In progress', color: PALETTE.progress },
    { key: 'blocked', label: 'Blocked', color: PALETTE.blocked },
    { key: 'idle', label: 'Not started', color: PALETTE.idle }
  ]
};
