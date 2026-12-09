import React, { useState } from 'react';
import { NavLink } from 'react-router-dom';
import { getActor, setActor } from '../api';

const NAV = [
  { to: '/', label: 'Overview', icon: <><rect x="1.7" y="1.7" width="5.3" height="5.3" rx="1" /><rect x="9" y="1.7" width="5.3" height="3.4" rx="1" /><rect x="1.7" y="9" width="5.3" height="5.3" rx="1" /><rect x="9" y="7" width="5.3" height="7.3" rx="1" /></> },
  { to: '/import', label: 'Data import', icon: <><path d="M8 2v8.2M4.6 6.8 8 10.2l3.4-3.4" /><path d="M2.2 11.6v2.2h11.6v-2.2" /></> },
  { to: '/workbench', label: 'Decisions', icon: <><path d="M5.6 4.2 2.2 8l3.4 3.8M10.4 4.2 13.8 8l-3.4 3.8" /><path d="M9.2 2.6 6.8 13.4" /></> },
  { to: '/transform', label: 'Code transform', icon: <><path d="M4 3.4 2.2 8l1.8 4.6M12 3.4 13.8 8 12 12.6" /><path d="M6.6 8h2.8M10.2 5.9v4.2" /></> },
  { to: '/ai', label: 'AI review', icon: <><path d="M8 2.2l1.5 3.6 3.9.4-2.9 2.6.8 3.9L8 10.8 4.7 12.7l.8-3.9L2.6 6.2l3.9-.4z" /></> },
  { to: '/generate', label: 'Code generator', icon: <><path d="M8 1.8 2.4 8 8 14.2 13.6 8z" /><path d="M6.2 8h3.6M8 6.2v3.6" /></> },
  { to: '/audit', label: 'Audit trail', icon: <><path d="M8 2.2a5.8 5.8 0 1 0 0 11.6A5.8 5.8 0 0 0 8 2.2Z" /><path d="M8 5.2V8l2 1.4" /></> },
  { to: '/export', label: 'Delivery', icon: <><path d="M8 10.2V2M4.6 5.4 8 2l3.4 3.4" /><path d="M2.2 11.6v2.2h11.6v-2.2" /></> }
];

function ActorPicker() {
  const [value, setValue] = useState(getActor());
  return (
    <div className="actor">
      <span className="actor-lbl">Acting as</span>
      <input className="actor-inp" value={value} onChange={(e) => setValue(e.target.value)}
        onBlur={() => { setActor(value); }}
        onKeyDown={(e) => { if (e.key === 'Enter') { setActor(value); e.currentTarget.blur(); } }}
        aria-label="Acting user" />
    </div>
  );
}

export function Rail({ dash, user, onSignOut }) {
  const name = user ? user.displayName : 'Not signed in';
  const approved = dash ? dash.summary.approved : 0;
  return (
    <aside className="rail">
      <div className="brand">
        <div className="brand-mark">S4</div>
        <div className="brand-txt">
          <strong>ABAP Co-Pilot</strong>
          <span>COMMAND CENTER · PHASE 1</span>
        </div>
      </div>

      <div className="actor">
        <span className="actor-lbl">Signed in</span>
        <div className="actor-user">
          <span className="actor-ava">{user ? user.initials : '—'}</span>
          <span className="actor-nm">{name}<small>{user ? user.role : ''}</small></span>
          {onSignOut ? <button className="actor-out" onClick={onSignOut} title="Sign out">⏻</button> : null}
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
      <span>ABAP CO-PILOT · S/4HANA MIGRATION · PHASE 1</span>
      <span>SPRING BOOT API · REACT CLIENT · MANUAL IMPORT &amp; EXPORT</span>
      <div className="r">
        <span>{dash ? `DATASET ${dash.dataset}` : 'DATASET —'}</span>
        <span>REFERENCE IDS: VERIFY AGAINST YOUR RELEASE SIMPLIFICATION LIST</span>
      </div>
    </footer>
  );
}
