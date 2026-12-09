import React, { useCallback, useEffect, useState } from 'react';
import { Routes, Route } from 'react-router-dom';
import { api, setActor } from './api';
import { Footer, Rail, TopBar } from './components/Layout';
import Dashboard from './components/Dashboard';
import ImportCenter from './components/ImportCenter';
import DecisionWorkbench from './components/DecisionWorkbench';
import ExportCenter from './components/ExportCenter';
import AuditTrail from './components/AuditTrail';
import CodeTransform from './components/CodeTransform';
import CodeGenerator from './components/CodeGenerator';
import AiRemediation from './components/AiRemediation';
import Login from './components/Login';
import { ErrorBox, Loading, ToastProvider } from './components/ui';

export default function App() {
  const [auth, setAuth] = useState(undefined); // undefined = checking, null = signed out
  const [dash, setDash] = useState(null);
  const [error, setError] = useState(null);

  const refresh = useCallback(() => api.dashboard()
    .then((d) => { setDash(d); setError(null); return d; })
    .catch((e) => { setError(e.message); return null; }), []);

  const signOut = useCallback(() => {
    api.logout().catch(() => {}).finally(() => { setAuth(null); setDash(null); });
  }, []);

  useEffect(() => {
    api.authSession()
      .then((u) => { setActor(u.displayName); setAuth(u); })
      .catch(() => setAuth(null));
    const onUnauthorized = () => setAuth(null);
    window.addEventListener('s4cc:unauthorized', onUnauthorized);
    return () => window.removeEventListener('s4cc:unauthorized', onUnauthorized);
  }, []);

  useEffect(() => { if (auth) refresh(); }, [auth, refresh]);

  if (auth === undefined) return <Loading label="Checking your session" />;

  if (!auth) {
    return <Login onSignedIn={(u) => { setActor(u.displayName); setAuth(u); }} />;
  }

  return (
    <ToastProvider>
      <div className="shell">
        <Rail dash={dash} user={auth} onSignOut={signOut} />
        <div className="main">
          <TopBar dash={dash} />
          <main className="content">
            {error && !dash ? <ErrorBox message={error} /> : null}
            {!dash && !error ? <Loading label="Connecting to the remediation API" /> : null}
            {dash ? (
              <Routes>
                <Route path="/" element={<Dashboard dash={dash} refresh={refresh} />} />
                <Route path="/import" element={<ImportCenter dash={dash} refresh={refresh} />} />
                <Route path="/workbench" element={<DecisionWorkbench refresh={refresh} />} />
                <Route path="/transform" element={<CodeTransform />} />
                <Route path="/generate" element={<CodeGenerator />} />
                <Route path="/ai" element={<AiRemediation />} />
                <Route path="/audit" element={<AuditTrail />} />
                <Route path="/export" element={<ExportCenter dash={dash} refresh={refresh} />} />
              </Routes>
            ) : null}
            <Footer dash={dash} />
          </main>
        </div>
      </div>
    </ToastProvider>
  );
}
