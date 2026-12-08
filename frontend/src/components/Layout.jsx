import React from 'react';
import { NavLink } from 'react-router-dom';

const NAV = [
  { to: '/', label: 'Overview', icon: <><rect x="1.7" y="1.7" width="5.3" height="5.3" rx="1" /><rect x="9" y="1.7" width="5.3" height="3.4" rx="1" /><rect x="1.7" y="9" width="5.3" height="5.3" rx="1" /><rect x="9" y="7" width="5.3" height="7.3" rx="1" /></> },
  { to: '/import', label: 'Data import', icon: <><path d="M8 2v8.2M4.6 6.8 8 10.2l3.4-3.4" /><path d="M2.2 11.6v2.2h11.6v-2.2" /></> },
  { to: '/workbench', label: 'Remediation', icon: <><path d="M5.6 4.2 2.2 8l3.4 3.8M10.4 4.2 13.8 8l-3.4 3.8" /><path d="M9.2 2.6 6.8 13.4" /></> },
  { to: '/export', label: 'Delivery', icon: <><path d="M8 10.2V2M4.6 5.4 8 2l3.4 3.4" /><path d="M2.2 11.6v2.2h11.6v-2.2" /></> }
];

export function Rail({ dash }) {
  const approved = dash ? dash.summary.approved : 0;
  return (
    <aside className="rail">
      <div className="brand">
        <div className="brand-mark">S4</div>
        <div className="brand-txt">
          <strong>Remediation</strong>
          <span>COMMAND CENTER · PHASE 1</span>
        </div>
      </div>

      <div className="rail-label">Workspace</div>
      <nav className="nav" aria-label="Primary">
        {NAV.map((item) => (
          <NavLink key={item.to} to={item.to} end={item.to === '/'}
            className={({ isActive }) => 'nav-btn' + (isActive ? ' active' : '')}>
            <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinejoin="round">
              {item.icon}
            </svg>
            {item.label}
            {item.to === '/export' && approved > 0 ? <span className="nav-badge">{approved}</span> : null}
          </NavLink>
        ))}
      </nav>

      <div className="rail-foot">
        <div className="phase-box">
          <div className="k"><span className="dot" /> Phase 1 · standalone</div>
          <div className="v">Manual ATC and source import. No RFC or OData connection to the SAP system.</div>
        </div>
      </div>
    </aside>
  );
}

export function TopBar({ dash }) {
  return (
    <header className="topbar">
      <div className="crumbs">
        <span>Custom code</span><i>/</i><b>Migration cockpit</b>
      </div>
      <div className="top-status">
        <span className="live"><span className="dot" />{dash ? (dash.sourceLabel === 'SAMPLE DATASET' ? 'Demo data' : dash.sourceLabel) : 'Connecting'}</span>
        <span className="sep" />
        <span className="hide-sm">
          {dash ? `${dash.summary.objects} objects · ${dash.summary.findings} findings` : '—'}
        </span>
        <span className="sep hide-sm" />
        <span className="hide-sm">{dash ? dash.target : '—'}</span>
      </div>
      <div className="top-actions">
        <NavLink className="btn ghost small" to="/import">Import</NavLink>
        <NavLink className="btn primary small" to="/workbench">Open workbench</NavLink>
      </div>
    </header>
  );
}

export function Footer({ dash }) {
  return (
    <footer className="site-foot">
      <span>S/4HANA ABAP REMEDIATION COMMAND CENTER · PHASE 1</span>
      <span>SPRING BOOT API · REACT CLIENT · MANUAL IMPORT &amp; EXPORT</span>
      <div className="r">
        <span>{dash ? `DATASET ${dash.dataset}` : 'DATASET —'}</span>
        <span>REFERENCE IDS: VERIFY AGAINST YOUR RELEASE SIMPLIFICATION LIST</span>
      </div>
    </footer>
  );
}
