import React, { useEffect, useRef, useState } from 'react';
import { api, links } from '../api';
import { ErrorBox, Loading, useToast } from './ui';

const MODULES = ['FI', 'CO', 'MM', 'SD', 'PP', 'WM', 'HR', 'BASIS'];
const PLATFORMS = [
  { id: 'S4', label: 'S/4HANA', note: 'Clean core · 7.4+ syntax' },
  { id: 'ECC', label: 'SAP ECC', note: 'Classic model · BAdIs' }
];
const ACCEPT = '.pdf,.docx,.xlsx,.xlsm,.txt,.md';

export default function CodeGenerator() {
  const [sys, setSys] = useState(null);
  const [platform, setPlatform] = useState('S4');
  const [requirement, setRequirement] = useState('');
  const [specText, setSpecText] = useState('');
  const [specFiles, setSpecFiles] = useState([]);
  const [specBusy, setSpecBusy] = useState(false);
  const [specOpen, setSpecOpen] = useState(false);
  const [objectName, setObjectName] = useState('');
  const [module, setModule] = useState('MM');
  const [packageName, setPackageName] = useState('');
  const [release, setRelease] = useState('S/4HANA 2023 FPS02');
  const [modern, setModern] = useState(true);
  const [cleanCore, setCleanCore] = useState(true);
  const [header, setHeader] = useState(true);
  const [unitTest, setUnitTest] = useState(false);
  const [useMcp, setUseMcp] = useState(true);
  const [result, setResult] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [loadingSys, setLoadingSys] = useState(true);
  const fileRef = useRef(null);
  const toast = useToast();

  const loadSys = () => {
    setLoadingSys(true);
    api.mcpStatus()
      .then((s) => { setSys(s); setLoadingSys(false); })
      .catch((e) => { setError(e.message); setLoadingSys(false); });
  };

  useEffect(() => { loadSys(); }, []);

  const pickPlatform = (id) => {
    setPlatform(id);
    setRelease(id === 'ECC' ? 'SAP ECC 6.0 EHP8 (SAP_BASIS 7.50)' : 'S/4HANA 2023 FPS02');
    setCleanCore(id === 'S4');
  };

  const onFiles = async (fileList) => {
    const files = Array.from(fileList || []);
    if (!files.length) return;
    setSpecBusy(true);
    setError(null);
    try {
      const r = await api.uploadSpec(files);
      setSpecFiles((prev) => [...prev, ...r.files.map((f) => ({
        fileName: f.fileName, format: f.format, chars: f.chars, truncated: f.truncated
      }))]);
      setSpecText((prev) => (prev ? prev + '\n\n' : '') + r.text);
      setSpecOpen(true);
      toast('Specification read', `${r.chars.toLocaleString()} characters from ${r.files.length} file(s)`, 'ok');
    } catch (e) {
      setError(e.message);
      toast('Could not read specification', e.message, 'err');
    } finally {
      setSpecBusy(false);
      if (fileRef.current) fileRef.current.value = '';
    }
  };

  const dropSpec = (name) => {
    setSpecFiles((prev) => prev.filter((f) => f.fileName !== name));
  };

  const clearSpec = () => { setSpecFiles([]); setSpecText(''); };

  const generate = async () => {
    setBusy(true);
    setError(null);
    setResult(null);
    try {
      const r = await api.generate({
        requirement, specification: specText, specSources: specFiles.map((f) => f.fileName),
        objectName, module, packageName, targetPlatform: platform, targetRelease: release,
        useModernSyntax: modern, includeHeader: header, includeUnitTest: unitTest, useMcp, cleanCore
      });
      setResult(r);
      toast('Object generated', `${r.objectName} · ${r.latencyMs} ms`, 'ok');
    } catch (e) {
      setError(e.message);
      toast('Generation failed', e.message, 'err');
    } finally {
      setBusy(false);
    }
  };

  const mcp = sys ? sys.mcp : null;
  const llm = sys ? sys.llm : null;
  const ready = requirement.trim().length > 0 || specText.trim().length > 0;

  return (
    <>
      <div className="page-head">
        <div>
          <div className="docket"><span>CODE GENERATOR</span><span>FS / TS GROUNDED</span><span>REVIEW BEFORE TRANSPORT</span></div>
          <h1 className="page-title">Generate new <em>ABAP</em></h1>
          <p className="page-sub">Attach a functional or technical specification, or type the requirement. Pick the target — S/4HANA with clean core, or classic ECC — and the generator writes a complete object, grounded on the MCP reference tools, then files it as a new artifact.</p>
        </div>
        <div className={'ai-provider' + (llm && llm.simulated ? ' sim' : ' live')}>
          <span className="ai-pdot" />
          <div>
            <b>{llm ? (llm.simulated ? 'Simulator (no model)' : llm.provider) : '—'}</b>
            <span>{llm ? llm.model : ''} · {mcp ? `${mcp.connectedServers} MCP server(s), ${mcp.toolCount} tool(s)` : ''}</span>
          </div>
        </div>
      </div>

      <div className="panel mcp-bar">
        <span className="eyebrow">Target</span>
        <div className="seg" role="tablist" aria-label="Target platform">
          {PLATFORMS.map((p) => (
            <button key={p.id} role="tab" aria-selected={platform === p.id}
              className={'seg-btn' + (platform === p.id ? ' on' : '')}
              onClick={() => pickPlatform(p.id)}>
              <b>{p.label}</b><i>{p.note}</i>
            </button>
          ))}
        </div>
        <span className="eyebrow" style={{ marginLeft: 'auto' }}>MCP</span>
        {loadingSys ? <span className="hint">Checking…</span> : null}
        {mcp && mcp.servers.length === 0 ? (
          <span className="hint">None configured. Set <code>MCP_KNOWLEDGE_ENABLED=true</code> and run <code>mcp-servers/abap-knowledge/server.py</code>.</span>
        ) : null}
        {mcp ? mcp.servers.map((s) => (
          <span key={s.name} className={'mcp-pill' + (s.connected ? ' on' : ' off')}>
            <i />{s.name}
            <b>{s.connected ? `${s.toolCount} tools` : 'offline'}</b>
          </span>
        )) : null}
        <button className="btn small ghost" onClick={() => api.mcpRefresh().then((s) => { setSys({ ...sys, mcp: s }); toast('MCP refreshed', 'Tool catalogue reloaded', 'ok'); })}>Refresh</button>
      </div>

      {error ? <ErrorBox message={error} /> : null}

      <div className="gen-grid">
        <section className="panel">
          <div className="panel-head"><div className="t"><h2 className="panel-title">Specification &amp; requirement</h2>
            <span className="panel-note">Upload an FS / TS, type the requirement, or use both</span></div></div>
          <div className="panel-body ai-form">

            <div className="dropzone" onClick={() => fileRef.current && fileRef.current.click()}
              onDragOver={(e) => e.preventDefault()}
              onDrop={(e) => { e.preventDefault(); onFiles(e.dataTransfer.files); }}>
              <input ref={fileRef} type="file" multiple accept={ACCEPT} hidden onChange={(e) => onFiles(e.target.files)} />
              <b>{specBusy ? 'Reading specification…' : 'Drop FS / TS here, or click to choose'}</b>
              <span>PDF · DOCX · XLSX · TXT · MD — text is extracted for review, never applied unseen</span>
            </div>

            {specFiles.length ? (
              <div className="spec-chips">
                {specFiles.map((f) => (
                  <span key={f.fileName} className="spec-chip" title={`${f.chars.toLocaleString()} characters extracted`}>
                    <b>{f.fileName}</b>
                    <i>{f.format.toUpperCase()} · {f.chars.toLocaleString()} chars{f.truncated ? ' · truncated' : ''}</i>
                    <button aria-label={`Remove ${f.fileName}`} onClick={() => dropSpec(f.fileName)}>×</button>
                  </span>
                ))}
                <button className="btn small ghost" onClick={clearSpec}>Clear spec</button>
              </div>
            ) : null}

            {specText ? (
              <div className="spec-text">
                <button className="spec-toggle" onClick={() => setSpecOpen((o) => !o)}>
                  {specOpen ? '▾' : '▸'} Extracted specification · {specText.length.toLocaleString()} characters
                  <em>editable — the model reads exactly this</em>
                </button>
                {specOpen ? (
                  <textarea className="input mono" rows={8} value={specText}
                    onChange={(e) => setSpecText(e.target.value)} spellCheck={false} />
                ) : null}
              </div>
            ) : null}

            <div>
              <label className="ai-lab">{specText ? 'Additional notes / clarifications' : 'Requirement'}</label>
              <textarea className="input" rows={specText ? 4 : 7} value={requirement} onChange={(e) => setRequirement(e.target.value)}
                placeholder="e.g. Report that lists open purchase orders per vendor for a plant, with ALV output and a selection screen on vendor, plant and delivery date range." />
            </div>

            <div className="gen-row">
              <div>
                <label className="ai-lab">Object name (optional)</label>
                <input className="input" value={objectName} onChange={(e) => setObjectName(e.target.value)} placeholder="ZMM_OPEN_PO_REPORT" />
              </div>
              <div>
                <label className="ai-lab">Module</label>
                <select className="select" value={module} onChange={(e) => setModule(e.target.value)}>
                  {MODULES.map((m) => <option key={m} value={m}>{m}</option>)}
                </select>
              </div>
            </div>

            <div className="gen-row">
              <div>
                <label className="ai-lab">Package</label>
                <input className="input" value={packageName} onChange={(e) => setPackageName(e.target.value)} placeholder="/SAPZM/" />
              </div>
              <div>
                <label className="ai-lab">Target release</label>
                <input className="input" value={release} onChange={(e) => setRelease(e.target.value)} />
              </div>
            </div>

            <div className="gen-checks">
              <label className="tick"><input type="checkbox" checked={modern} onChange={(e) => setModern(e.target.checked)} /> Modern 7.4+ syntax</label>
              <label className="tick"><input type="checkbox" checked={cleanCore} onChange={(e) => setCleanCore(e.target.checked)} /> Clean core</label>
              <label className="tick"><input type="checkbox" checked={header} onChange={(e) => setHeader(e.target.checked)} /> Program header</label>
              <label className="tick"><input type="checkbox" checked={unitTest} onChange={(e) => setUnitTest(e.target.checked)} /> Test class stub</label>
              <label className="tick"><input type="checkbox" checked={useMcp} onChange={(e) => setUseMcp(e.target.checked)} disabled={!mcp || !mcp.connectedServers} /> Ground with MCP</label>
            </div>

            <button className="btn primary" disabled={busy || !ready} onClick={generate}>
              {busy ? 'Generating…' : `Generate for ${platform === 'ECC' ? 'ECC' : 'S/4HANA'}`}
            </button>
            <p className="hint">The result is created as a new artifact and appears in Code transform and Delivery.</p>
          </div>
        </section>

        <section className="panel">
          {busy ? <Loading label="Reading the specification and writing the object" /> : null}
          {!busy && !result ? <div className="empty">Nothing generated yet.</div> : null}
          {result ? (
            <>
              <div className="panel-head">
                <div className="t">
                  <h2 className="panel-title">{result.objectName}.abap</h2>
                  <span className="panel-note">{result.platform || (platform === 'ECC' ? 'SAP ECC 6.0' : 'S/4HANA')} · {result.model} · {result.module} · {result.latencyMs} ms
                    {result.simulated ? ' · SIMULATED' : ''} · artifact {result.artifactId}</span>
                </div>
                <a className="btn small ghost" href={links.artifactDownload(result.artifactId)}>Download</a>
              </div>
              {result.summary ? <div className="panel-body"><p className="ai-summary">{result.summary}</p></div> : null}

              <div className="panel-body gen-mcp">
                <span className="eyebrow">Inputs used</span>
                <p className="hint" style={{ margin: '0 0 6px' }}>
                  {result.specSources && result.specSources.length
                    ? `Specification: ${result.specSources.join(', ')}`
                    : 'No specification attached — generated from the typed requirement.'}
                </p>
                {result.mcpSources && result.mcpSources.length ? (
                  result.mcpSources.map((s) => (
                    <div key={s.tool} className="gen-mcp-item">
                      <b>{s.tool}</b><span>{s.server}</span>
                      <p>{String(s.result).slice(0, 260)}{String(s.result).length > 260 ? '…' : ''}</p>
                    </div>
                  ))
                ) : (
                  <p className="hint">No MCP grounding was used for this run.</p>
                )}
              </div>

              <pre className="ai-code gen-code">{result.code}</pre>

              <div className="panel-body gen-lists">
                {result.checklist ? (
                  <div><span className="eyebrow">Verify before transport</span>
                    <ul className="warnlist ok">{result.checklist.split('\n').filter(Boolean).map((c) => <li key={c}>{c}</li>)}</ul></div>
                ) : null}
                {result.warnings ? (
                  <div><span className="eyebrow">Warnings</span>
                    <ul className="warnlist">{result.warnings.split('\n').filter(Boolean).map((w) => <li key={w}>{w}</li>)}</ul></div>
                ) : null}
              </div>
            </>
          ) : null}
        </section>
      </div>
    </>
  );
}
