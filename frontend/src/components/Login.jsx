import React, { useState } from 'react';
import { apiUrl, FETCH_CREDENTIALS } from '../api';

export default function Login({ onSignedIn, message }) {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(message || '');
  const [showHint, setShowHint] = useState(false);

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      const res = await fetch(apiUrl('/api/auth/login'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        credentials: FETCH_CREDENTIALS,
        body: JSON.stringify({ username, password })
      });
      if (!res.ok) {
        const body = await res.json().catch(() => ({}));
        setError(body.message || 'Sign-in failed. Check your credentials.');
        return;
      }
      onSignedIn(await res.json());
    } catch (err) {
      setError('Could not reach the server. Is the backend running?');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="login">
      <aside className="login-brand">
        <div className="brand-mark lg">S4</div>
        <h1>S/4HANA ABAP<br /><em>Remediation</em> Command Center</h1>
        <p>Scope, triage, transform and prove closure for your ECC custom code — with an audit trail a
          change board will accept.</p>
        <ul>
          <li>ATC and SCMON imports, no live SAP connection</li>
          <li>Deterministic rewrites with review markers</li>
          <li>Optional LLM proposals, always human-approved</li>
          <li>Append-only audit of every decision</li>
        </ul>
        <span className="login-foot">Phase 1 · manual import / export</span>
      </aside>

      <main className="login-main">
        <form className="login-card" onSubmit={submit}>
          <h2>Sign in</h2>
          <p className="login-sub">Credentials are required to open the dashboard.</p>

          {error ? <div className="login-err" role="alert">{error}</div> : null}

          <label className="login-lab" htmlFor="u">Username</label>
          <input id="u" className="login-inp" autoComplete="username" autoFocus value={username}
            onChange={(e) => setUsername(e.target.value)} placeholder="e.g. architect" />

          <label className="login-lab" htmlFor="p">Password</label>
          <input id="p" className="login-inp" type="password" autoComplete="current-password" value={password}
            onChange={(e) => setPassword(e.target.value)} placeholder="••••••••" />

          <button className="btn primary login-btn" type="submit" disabled={busy || !username || !password}>
            {busy ? 'Signing in…' : 'Sign in'}
          </button>

          <button type="button" className="login-hint-toggle" onClick={() => setShowHint((v) => !v)}>
            {showHint ? 'Hide demo accounts' : 'Demo accounts'}
          </button>
          {showHint ? (
            <div className="login-hint">
              <code>architect / Architect#2026</code>
              <code>developer / Developer#2026</code>
              <code>viewer / Viewer#2026</code>
              <p>Seeded on first start. Disable with <code>APP_AUTH_DEMO_PASSWORDS=false</code>.</p>
            </div>
          ) : null}
        </form>
        <p className="login-legal">Sessions expire with the browser session. All decisions are attributed to your account.</p>
      </main>
    </div>
  );
}
