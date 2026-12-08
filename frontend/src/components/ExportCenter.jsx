import React, { useCallback, useEffect, useState } from 'react';
import { api, links } from '../api';
import { Modal, useToast } from './ui';

export default function ExportCenter({ dash, refresh }) {
  const [artifacts, setArtifacts] = useState([]);
  const [loaded, setLoaded] = useState(false);
  const [manifest, setManifest] = useState(null);
  const [open, setOpen] = useState(false);
  const toast = useToast();

  const load = useCallback(() => {
    api.artifacts().then((list) => { setArtifacts(list); setLoaded(true); })
      .catch((e) => { setLoaded(true); toast('Could not load artifacts', e.message, 'err'); });
  }, [toast]);

  useEffect(() => { load(); }, [load, dash]);

  const approved = artifacts.filter((a) => a.approved);
  const pending = artifacts.length - approved.length;
  const pct = artifacts.length ? (approved.length / artifacts.length) * 100 : 0;
  const size = approved.reduce((sum, a) => sum + a.lines * 42 + 700, 0);

  const openManifest = async () => {
    try {
      setManifest(await api.manifest());
      setOpen(true);
    } catch (e) {
      toast('Manifest unavailable', e.message, 'err');
    }
  };

  return (
    <>
      <div className="page-head">
        <div>
          <div className="docket"><span>EXPORT CENTER</span><span>ABAPGIT READY</span><span>MANUAL TRANSPORT</span></div>
          <h1 className="page-title">Package approved <em>remediation</em></h1>
          <p className="page-sub">Download approved ABAP artifacts and leadership reports. The package is structured for manual import via abapGit or a transport of copies — no live SAP connection is used.</p>
        </div>
        <div className="page-head-right">
          <div className="snapshot">FORMAT <b>.ZIP / .ABAP / .CSV</b><br />STATUS <b>{approved.length ? 'READY' : 'DRAFT'}</b></div>
        </div>
      </div>

      <div className="export-hero">
        <section className="panel ticked">
          <div className="pkg-box">
            <div className="pkg-glyph">PKG</div>
            <div className="pkg-txt">
              <div className="eyebrow">Manual import package</div>
              <div className="pkg-title">ZCC_W1_REMEDIATION_{new Date().toISOString().slice(0, 10).replace(/-/g, '')}.zip</div>
              <div className="pkg-sub">Approved /src artifacts, remediation notes and a manifest for abapGit import into the S/4HANA development client.</div>
              <div className="pkg-actions">
                {approved.length
                  ? <a className="pkg-link" href={links.pkg}>Download approved package</a>
                  : <button className="btn primary" disabled>Download approved package</button>}
                <button className="btn ghost" onClick={openManifest} disabled={!approved.length}>View manifest</button>
              </div>
              <div className="pkg-meta">
                <span>ARTIFACTS <b>{approved.length}</b></span>
                <span>SIZE <b>{(size / 1024).toFixed(1)} KB</b></span>
                <span>ROOT <b>/src/&lt;module&gt;/</b></span>
                <span>MODE <b>MANUAL</b></span>
              </div>
            </div>
          </div>
        </section>

        <section className="panel">
          <div className="panel-head"><div className="t"><h2 className="panel-title">Approval ledger</h2></div><div className="panel-actions"><span className="panel-note">THIS SESSION</span></div></div>
          <div className="panel-body">
            <div className="ring-wrap">
              <div className="ring" style={{ width: 96, height: 96, flex: '0 0 96px' }}>
                <svg width="96" height="96" viewBox="0 0 96 96" aria-hidden="true">
                  <circle className="ring-bg" cx="48" cy="48" r="40" style={{ strokeWidth: 8 }} />
                  <circle className="ring-fg" cx="48" cy="48" r="40" strokeDasharray="251.33"
                    strokeDashoffset={251.33 - (pct / 100) * 251.33} style={{ strokeWidth: 8 }} />
                </svg>
                <div className="ring-mid"><b style={{ fontSize: 21 }}>{Math.round(pct)}%</b><span>of queue</span></div>
              </div>
              <div className="ring-stats">
                <div className="rstat"><span>Queued artifacts</span><b className="g">{approved.length}</b></div>
                <div className="rstat"><span>Awaiting approval</span><b>{pending}</b></div>
                <div className="rstat"><span>Est. hours saved</span><b>{approved.reduce((s, a) => s + a.hours, 0)} h</b></div>
              </div>
            </div>
          </div>
        </section>
      </div>

      <div className="export-cols">
        <section className="panel">
          <div className="panel-head">
            <div className="t"><h2 className="panel-title">Approved artifacts</h2><span className="panel-note">{loaded ? `${approved.length} FILE${approved.length === 1 ? '' : 'S'}` : 'LOADING'}</span></div>
            <div className="panel-actions"><a className="btn ghost small" href="/workbench">Add from workbench</a></div>
          </div>
          <div className="appr-list">
            {approved.length === 0 && <div className="empty" style={{ padding: '28px 18px' }}><b>Nothing approved yet</b><span>Approve remediated files in the workbench to build the package.</span></div>}
            {approved.map((a) => (
              <div className="appr-row" key={a.id}>
                <span className="appr-ic">ABAP</span>
                <div className="appr-main">
                  <div className="appr-name">{a.name}</div>
                  <div className="appr-meta">{a.module} · {a.noteCount} notes · {a.hours} h saved · {a.approvedAt ? new Date(a.approvedAt).toLocaleString() : ''}</div>
                </div>
                <a className="btn small ghost" href={links.artifactDownload(a.id)}>.abap</a>
              </div>
            ))}
          </div>
        </section>

        <section className="panel">
          <div className="panel-head"><div className="t"><h2 className="panel-title">Reports for leadership</h2></div><div className="panel-actions"><span className="panel-note">CSV</span></div></div>
          <div>
            <div className="report-card">
              <div className="report-ic">CSV</div>
              <div className="report-main">
                <div className="report-title">Progress &amp; impediment report</div>
                <div className="report-sub">Module-wise objects, remediation status, completion % and every open blocker with owner.</div>
                <a className="btn small ghost" href={links.progress}>Export progress report</a>
              </div>
            </div>
            <div className="report-card">
              <div className="report-ic">CSV</div>
              <div className="report-main">
                <div className="report-title">Impediment register</div>
                <div className="report-sub">All blockers with severity, module, owner, status and age.</div>
                <a className="btn small ghost" href={links.impediments}>Export impediments</a>
              </div>
            </div>
            <div className="report-card">
              <div className="report-ic">CSV</div>
              <div className="report-main">
                <div className="report-title">ATC findings extract</div>
                <div className="report-sub">Full findings register with priority and simplification reference for offline triage.</div>
                <a className="btn small ghost" href={links.findings}>Export findings</a>
              </div>
            </div>
          </div>
        </section>
      </div>

      <section className="panel">
        <div className="panel-head">
          <div className="t"><h2 className="panel-title">Manual import runbook</h2><span className="panel-note">S/4HANA DEVELOPMENT CLIENT</span></div>
          <div className="panel-actions"><a className="btn ghost small" href={links.runbook}>Download runbook</a></div>
        </div>
        <ol className="import-steps">
          <li><span><b>Unpack the package</b> and review <code className="mono-code">manifest.json</code>. Every artifact carries its source object, module, applied notes and approver.</span></li>
          <li><span><b>Import into a development client</b> with abapGit, or create a transport of copies and attach the <code className="mono-code">/src</code> files to the corresponding objects.</span></li>
          <li><span><b>Run ATC again</b> with the S/4HANA check variant. Confirm the findings cleared and no new Clean Core violations were introduced.</span></li>
          <li><span><b>Unit test and sign off</b> with the functional owner listed on each remediation note, then release to QA through your normal transport path.</span></li>
        </ol>
      </section>

      <Modal
        title="Package manifest"
        open={open}
        onClose={() => setOpen(false)}
        footer={manifest ? <a className="btn primary" href={links.pkg}>Download package</a> : null}
      >
        {manifest ? <pre style={{ margin: 0 }}>{JSON.stringify(manifest, null, 2)}</pre> : null}
      </Modal>
    </>
  );
}
