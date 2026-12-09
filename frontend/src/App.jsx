import React, { useCallback, useEffect, useState } from 'react';
import { Routes, Route } from 'react-router-dom';
import { api } from './api';
import { Footer, Rail, TopBar } from './components/Layout';
import Dashboard from './components/Dashboard';
import ImportCenter from './components/ImportCenter';
import DecisionWorkbench from './components/DecisionWorkbench';
import ExportCenter from './components/ExportCenter';
import AuditTrail from './components/AuditTrail';
import CodeTransform from './components/CodeTransform';
import { ErrorBox, Loading, ToastProvider } from './components/ui';

export default function App() {
  const [dash, setDash] = useState(null);
  const [error, setError] = useState(null);

  const refresh = useCallback(() => api.dashboard()
    .then((d) => { setDash(d); setError(null); return d; })
    .catch((e) => { setError(e.message); return null; }), []);

  useEffect(() => { refresh(); }, [refresh]);

  return (
    <ToastProvider>
      <div className="shell">
        <Rail dash={dash} />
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
                <Route path="/export" element={<ExportCenter dash={dash} refresh={refresh} />} />
                <Route path="/transform" element={<CodeTransform />} />
                <Route path="/audit" element={<AuditTrail />} />
              </Routes>
            ) : null}
            <Footer dash={dash} />
          </main>
        </div>
      </div>
    </ToastProvider>
  );
}
