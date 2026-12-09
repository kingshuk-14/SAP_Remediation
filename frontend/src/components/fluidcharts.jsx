import React, { useEffect, useMemo, useRef, useState } from 'react';

const reduceMotion = () =>
  typeof window !== 'undefined' && window.matchMedia
  && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

const easeOut = (t) => 1 - Math.pow(1 - t, 3);

/** rAF count-up toward a target; snaps instantly when the user asked for reduced motion. */
export function useAnimatedValue(target, duration = 800) {
  const initial = Number.isFinite(target) ? target : 0;
  // First paint shows the true value: a dashboard must never read 0 while it is "warming up".
  const [display, setDisplay] = useState(initial);
  const ref = useRef(initial);
  const firstRun = useRef(true);

  useEffect(() => {
    const to = Number.isFinite(target) ? target : 0;
    if (firstRun.current) { firstRun.current = false; ref.current = to; setDisplay(to); return undefined; }
    if (reduceMotion()) { ref.current = to; setDisplay(to); return undefined; }
    const from = ref.current;
    if (Math.abs(to - from) < 0.001) { ref.current = to; setDisplay(to); return undefined; }
    let raf; let t0 = null;
    const step = (t) => {
      if (t0 === null) t0 = t;
      const p = Math.min(1, (t - t0) / duration);
      const val = from + (to - from) * easeOut(p);
      ref.current = val;
      setDisplay(val);
      if (p < 1) raf = requestAnimationFrame(step);
      else ref.current = to;
    };
    raf = requestAnimationFrame(step);
    return () => cancelAnimationFrame(raf);
  }, [target, duration]);

  return display;
}

export function AnimatedNumber({ value, decimals = 0, suffix = '' }) {
  const v = useAnimatedValue(value);
  return <>{v.toFixed(decimals)}{suffix}</>;
}

/** Catmull-Rom to cubic bezier; clamped so a band never bulges outside its two endpoints. */
function smoothPath(points) {
  if (!points.length) return '';
  if (points.length === 1) return `M ${points[0].x} ${points[0].y}`;
  const T = 0.16;
  let d = `M ${points[0].x} ${points[0].y}`;
  for (let i = 0; i < points.length - 1; i += 1) {
    const p0 = points[i - 1] || points[i];
    const p1 = points[i];
    const p2 = points[i + 1];
    const p3 = points[i + 2] || p2;
    const lo = Math.min(p1.y, p2.y);
    const hi = Math.max(p1.y, p2.y);
    const clamp = (y) => Math.max(lo - 6, Math.min(hi + 6, y));
    const c1x = p1.x + (p2.x - p0.x) * T;
    const c1y = clamp(p1.y + (p2.y - p0.y) * T);
    const c2x = p2.x - (p3.x - p1.x) * T;
    const c2y = clamp(p2.y - (p3.y - p1.y) * T);
    d += ` C ${c1x.toFixed(2)} ${c1y.toFixed(2)}, ${c2x.toFixed(2)} ${c2y.toFixed(2)}, ${p2.x.toFixed(2)} ${p2.y.toFixed(2)}`;
  }
  return d;
}

/**
 * Fluid stacked area across modules. Hover shows a guide + tooltip, click selects a module,
 * legend toggles a series. Every value comes from the API payload — nothing is synthesised.
 */
export function FluidArea({ rows, series, height = 300, onPick, activeCode }) {
  const [hidden, setHidden] = useState({});
  const [hover, setHover] = useState(null);
  const wrapRef = useRef(null);
  const visible = series.filter((s) => !hidden[s.key]);

  const W = 900;
  const H = height;
  const pad = { t: 14, r: 14, b: 42, l: 46 };
  const iw = W - pad.l - pad.r;
  const ih = H - pad.t - pad.b;

  const totals = rows.map((r) => series.reduce((a, s) => a + (r[s.key] || 0), 0));
  const maxTotal = Math.max(1, ...totals);
  const niceMax = Math.ceil(maxTotal / 25) * 25;
  const stepX = rows.length > 1 ? iw / (rows.length - 1) : 0;
  const xOf = (i) => pad.l + (rows.length > 1 ? stepX * i : iw / 2);
  const yOf = (v) => pad.t + ih - (v / niceMax) * ih;

  const bands = useMemo(() => {
    let acc = rows.map(() => 0);
    return visible.map((s) => {
      const bottom = acc.slice();
      acc = acc.map((a, i) => a + (rows[i][s.key] || 0));
      const top = acc.slice();
      const topPts = rows.map((r, i) => ({ x: xOf(i), y: yOf(top[i]) }));
      const botPts = rows.map((r, i) => ({ x: xOf(i), y: yOf(bottom[i]) })).reverse();
      const d = `${smoothPath(topPts)} L ${botPts[0].x} ${botPts[0].y} ${smoothPath(botPts).replace(/^M/, 'L')} Z`;
      return { key: s.key, d, topPts, color: s.color, label: s.label };
    });
  }, [rows, visible.map((s) => s.key).join(), height, niceMax]);

  const onMove = (e) => {
    const box = wrapRef.current && wrapRef.current.getBoundingClientRect();
    if (!box) return;
    const x = ((e.clientX - box.left) / box.width) * W;
    let best = 0; let bestD = Infinity;
    rows.forEach((r, i) => {
      const d = Math.abs(xOf(i) - x);
      if (d < bestD) { bestD = d; best = i; }
    });
    setHover(best);
  };

  const tipRow = hover != null ? rows[hover] : null;
  const tipTotal = tipRow ? series.reduce((a, s) => a + (tipRow[s.key] || 0), 0) : 0;

  return (
    <div className="ex-wrap" ref={wrapRef}
      onMouseMove={onMove} onMouseLeave={() => setHover(null)}>
      <svg className="ex-svg" viewBox={`0 0 ${W} ${H}`} role="img"
        aria-label={`Readiness composition per module: ${rows.map((r) => `${r.code} ${totals[rows.indexOf(r)]}`).join(', ')}`}>
        <defs>
          {series.map((s) => (
            <linearGradient key={s.key} id={`fg-${s.key}`} x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor={s.color} stopOpacity="0.92" />
              <stop offset="100%" stopColor={s.color} stopOpacity="0.55" />
            </linearGradient>
          ))}
          <clipPath id="ex-clip">
            <rect x={pad.l} y={0} width={iw} height={H} />
          </clipPath>
        </defs>

        {[0, 0.25, 0.5, 0.75, 1].map((f) => {
          const y = pad.t + ih - ih * f;
          return (
            <g key={f}>
              <line className="ex-grid" x1={pad.l} y1={y} x2={W - pad.r} y2={y} />
              <text className="ex-axis" x={pad.l - 9} y={y + 3.5} textAnchor="end">{Math.round(niceMax * f)}</text>
            </g>
          );
        })}

        <g clipPath="url(#ex-clip)">
          {bands.map((b) => (
            <path key={b.key} d={b.d} fill={`url(#fg-${b.key})`} className="ex-band"
              onClick={() => hover != null && onPick && onPick(rows[hover].code)} />
          ))}
          {bands.map((b) => (
            <path key={`l-${b.key}`} d={smoothPath(b.topPts)} fill="none" stroke={b.color}
              strokeWidth="1.6" strokeLinecap="round" className="ex-edge" />
          ))}
        </g>

        {rows.map((r, i) => (
          <g key={r.code}>
            <rect x={xOf(i) - (stepX / 2 || iw / 2)} y={pad.t} width={stepX || iw} height={ih}
              fill="transparent" style={{ cursor: 'pointer' }}
              onClick={() => onPick && onPick(r.code)} />
            <text className={'ex-axis xlab' + (activeCode === r.code ? ' on' : '')}
              x={xOf(i)} y={H - 22} textAnchor="middle">{r.code}</text>
            <text className="ex-axis sub" x={xOf(i)} y={H - 8} textAnchor="middle">{totals[i]}</text>
            {activeCode === r.code ? (
              <line className="ex-active" x1={xOf(i)} y1={pad.t} x2={xOf(i)} y2={pad.t + ih} />
            ) : null}
          </g>
        ))}

        {hover != null ? (
          <g>
            <line className="ex-guide" x1={xOf(hover)} y1={pad.t} x2={xOf(hover)} y2={pad.t + ih} />
            <circle cx={xOf(hover)} cy={yOf(totals[hover])} r="4.5" className="ex-dot-mark" />
          </g>
        ) : null}
      </svg>

      {tipRow ? (
        <div className="ex-tip" style={{
          left: `${(xOf(hover) / W) * 100}%`,
          top: `${(pad.t / H) * 100}%`
        }}>
          <b>{tipRow.name}</b>
          <span className="ex-tip-sub">{tipRow.code} · {tipTotal} objects</span>
          {series.map((s) => (
            <span key={s.key} className="ex-tip-row">
              <i style={{ background: s.color }} />
              {s.label}
              <b>{tipRow[s.key] || 0}</b>
            </span>
          ))}
          <em>click to filter</em>
        </div>
      ) : null}

      <div className="ex-legend">
        {series.map((s) => (
          <button key={s.key} type="button"
            className={'ex-lg' + (hidden[s.key] ? ' off' : '')}
            aria-pressed={!hidden[s.key]}
            onClick={() => setHidden((h) => ({ ...h, [s.key]: !h[s.key] }))}>
            <span className="ex-dot" style={{ background: s.color }} />
            {s.label}
          </button>
        ))}
      </div>
    </div>
  );
}

/** Donut whose arcs sweep in and whose segments expand on hover; click filters the dashboard. */
export function FluidDonut({ segments, centreLabel = 'OBJECTS', size = 210, thickness = 24, onPick, activeKey }) {
  const [hover, setHover] = useState(null);
  const [mounted, setMounted] = useState(true);
  const r = (size - thickness) / 2 - 6;
  const c = 2 * Math.PI * r;
  const sum = segments.reduce((a, s) => a + s.value, 0) || 1;

  let offset = 0;
  const arcs = segments.map((s) => {
    const len = (s.value / sum) * c;
    const arc = { ...s, len, offset };
    offset += len;
    return arc;
  });

  const hot = hover ? segments.find((s) => s.key === hover) : null;
  const shownTotal = hot ? hot.value : sum;

  return (
    <div className="ex-donut">
      <div className="ex-donut-svg" style={{ width: size, height: size }}>
        <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} role="img"
          aria-label={segments.map((s) => `${s.label} ${s.value}`).join(', ')}>
          <g transform={`rotate(-90 ${size / 2} ${size / 2})`}>
            <circle className="ex-track" cx={size / 2} cy={size / 2} r={r} strokeWidth={thickness} />
            {arcs.map((a) => {
              const active = hover === a.key || activeKey === a.key;
              const dash = `${Math.max(0, (mounted ? a.len : 0) - 2)} ${c}`;
              return (
                <circle key={a.key} className="ex-arc" cx={size / 2} cy={size / 2} r={r}
                  stroke={a.color}
                  strokeWidth={active ? thickness + 5 : thickness}
                  strokeDasharray={dash}
                  strokeDashoffset={-a.offset}
                  style={{ cursor: 'pointer', opacity: hover && !active ? 0.55 : 1 }}
                  onMouseEnter={() => setHover(a.key)}
                  onMouseLeave={() => setHover(null)}
                  onClick={() => onPick && onPick(a.key)} />
              );
            })}
          </g>
        </svg>
        <div className="ex-donut-mid">
          <b><AnimatedNumber value={shownTotal} /></b>
          <span>{hot ? hot.label : centreLabel}</span>
        </div>
      </div>
      <div className="ex-donut-legend">
        {segments.map((s) => (
          <button key={s.key} type="button"
            className={'ex-dl' + (activeKey === s.key ? ' on' : '')}
            onMouseEnter={() => setHover(s.key)} onMouseLeave={() => setHover(null)}
            onClick={() => onPick && onPick(s.key)}>
            <span className="ex-dot" style={{ background: s.color }} />
            <span className="ex-dl-lab">{s.label}</span>
            <b>{s.value}</b>
          </button>
        ))}
      </div>
    </div>
  );
}

/** 270-degree gauge with an animated sweep and a travelling tip. */
export function FluidGauge({ pct, label, sub, size = 168 }) {
  const v = useAnimatedValue(pct);
  const r = size / 2 - 14;
  const circ = 2 * Math.PI * r;
  const sweep = 0.75 * circ;
  const dash = (Math.min(100, Math.max(0, v)) / 100) * sweep;
  const angle = (-225 + (Math.min(100, Math.max(0, v)) / 100) * 270) * (Math.PI / 180);
  const cx = size / 2 + r * Math.cos(angle);
  const cy = size / 2 + r * Math.sin(angle);

  return (
    <div className="ex-gauge" style={{ width: size }}>
      <div style={{ position: 'relative', width: size, height: size }}>
        <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} role="img"
          aria-label={`${label}: ${Math.round(pct)} percent`}>
          <g transform={`rotate(135 ${size / 2} ${size / 2})`}>
            <circle className="ex-track" cx={size / 2} cy={size / 2} r={r} strokeWidth="12"
              strokeDasharray={`${sweep} ${circ}`} strokeLinecap="round" />
            <circle className="ex-gauge-val" cx={size / 2} cy={size / 2} r={r} strokeWidth="12"
              strokeDasharray={`${dash} ${circ}`} strokeLinecap="round" />
          </g>
          <circle className="ex-gauge-tip" cx={cx} cy={cy} r="5" />
        </svg>
        <div className="ex-gauge-mid">
          <b><AnimatedNumber value={pct} suffix="%" /></b>
          <span>{label}</span>
        </div>
      </div>
      {sub ? <p className="ex-gauge-sub">{sub}</p> : null}
    </div>
  );
}

/** Growing bars with hover lift and click-to-filter. */
export function FluidBars({ rows, series, height = 250, activeCode, onPick }) {
  const [hover, setHover] = useState(null);
  const W = 760;
  const H = height;
  const pad = { t: 16, r: 10, b: 40, l: 40 };
  const iw = W - pad.l - pad.r;
  const ih = H - pad.t - pad.b;
  const totals = rows.map((r) => series.reduce((a, s) => a + (r[s.key] || 0), 0));
  const max = Math.max(1, ...totals);
  const niceMax = Math.ceil(max / 20) * 20;
  const band = iw / Math.max(1, rows.length);
  const bw = Math.min(52, band * 0.5);

  return (
    <div className="ex-wrap" onMouseLeave={() => setHover(null)}>
      <svg className="ex-svg" viewBox={`0 0 ${W} ${H}`} role="img"
        aria-label={`Findings by module: ${rows.map((r, i) => `${r.code} ${totals[i]}`).join(', ')}`}>
        {[0, 0.5, 1].map((f) => {
          const y = pad.t + ih - ih * f;
          return (
            <g key={f}>
              <line className="ex-grid" x1={pad.l} y1={y} x2={W - pad.r} y2={y} />
              <text className="ex-axis" x={pad.l - 9} y={y + 3.5} textAnchor="end">{Math.round(niceMax * f)}</text>
            </g>
          );
        })}
        {rows.map((r, i) => {
          const x = pad.l + band * i + (band - bw) / 2;
          const isHot = hover === r.code || activeCode === r.code;
          let acc = 0;
          return (
            <g key={r.code} onMouseEnter={() => setHover(r.code)}
              onClick={() => onPick && onPick(r.code)} style={{ cursor: 'pointer' }}>
              <rect x={pad.l + band * i} y={pad.t} width={band} height={ih} fill="transparent" />
              {series.map((s) => {
                const v = r[s.key] || 0;
                if (!v) return null;
                const h = (v / niceMax) * ih;
                const y = pad.t + ih - acc - h;
                acc += h;
                return (
                  <rect key={s.key} x={x} y={y} width={bw} height={h} rx="2" fill={s.color}
                    className="ex-bar" style={{
                      opacity: hover && !isHot ? 0.45 : 1,
                      transform: `translateY(${isHot ? -3 : 0}px)`
                    }} />
                );
              })}
              <text className={'ex-axis xlab' + (activeCode === r.code ? ' on' : '')}
                x={x + bw / 2} y={H - 22} textAnchor="middle">{r.code}</text>
              <text className="ex-axis sub" x={x + bw / 2} y={H - 8} textAnchor="middle">{totals[i]}</text>
            </g>
          );
        })}
      </svg>
      {hover ? (
        <div className="ex-tip small" style={{
          left: `${((pad.l + band * rows.findIndex((r) => r.code === hover) + band / 2) / W) * 100}%`,
          top: `${(pad.t / H) * 100}%`
        }}>
          <b>{rows.find((r) => r.code === hover).name}</b>
          {series.map((s) => (
            <span key={s.key} className="ex-tip-row">
              <i style={{ background: s.color }} />{s.label}<b>{rows.find((r) => r.code === hover)[s.key] || 0}</b>
            </span>
          ))}
        </div>
      ) : null}
    </div>
  );
}
