const API_BASE = (import.meta.env.VITE_API_BASE || '').replace(/\/+$/, '');
export const apiUrl = (path) => `${API_BASE}${path}`;
export const FETCH_CREDENTIALS = API_BASE ? 'include' : 'same-origin';
const ACTOR_KEY = 's4cc.actor';

export const getActor = () => localStorage.getItem(ACTOR_KEY) || 'S. Iyer';
export const setActor = (name) => localStorage.setItem(ACTOR_KEY, name.trim() || 'S. Iyer');

const onUnauthorized = () => {
  if (typeof window !== 'undefined') window.dispatchEvent(new CustomEvent('s4cc:unauthorized'));
};

const request = async (url, init) => {
  const isLlmCall = url.startsWith('/api/generate') || url.startsWith('/api/ai/propose');
  const timeoutMs = isLlmCall ? 120000 : 60000;
  const maxAttempts = isLlmCall ? 1 : 3;
  let lastError = null;
  for (let attempt = 0; attempt < maxAttempts; attempt += 1) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    try {
      const headers = { 'X-Actor': getActor(), ...((init && init.headers) || {}) };
      const res = await fetch(apiUrl(url), { ...(init || {}), headers, credentials: FETCH_CREDENTIALS, signal: controller.signal });
      if (res.status === 401 && !url.startsWith('/api/auth/')) onUnauthorized();
      return res;
    } catch (e) {
      lastError = e;
      if (attempt < maxAttempts - 1) await new Promise((r) => setTimeout(r, 300 * (attempt + 1)));
    } finally {
      clearTimeout(timer);
    }
  }
  throw new Error(lastError && lastError.name === 'AbortError'
    ? `The API did not answer within ${Math.round(timeoutMs / 1000)}s — is the Spring Boot service running?`
    : 'Could not reach the API — is the Spring Boot service running?');
};

const json = async (res) => {
  if (!res.ok) {
    let message = `${res.status} ${res.statusText}`;
    try {
      const body = await res.json();
      message = body.message || body.error || message;
    } catch (e) {
      /* non-JSON error body */
    }
    throw new Error(message);
  }
  const type = res.headers.get('content-type') || '';
  return type.includes('json') ? res.json() : res.text();
};

const qs = (params) => {
  const entries = Object.entries(params || {}).filter(([, v]) => v != null && v !== '');
  return entries.length ? '?' + new URLSearchParams(entries).toString() : '';
};

const put = (url, body) => request(url, {
  method: 'PUT',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify(body)
}).then(json);

export const api = {
  dashboard: () => request('/api/dashboard').then(json),
  meta: () => request('/api/meta').then(json),
  scope: () => request('/api/scope').then(json),
  findings: (params) => request('/api/findings' + qs(params)).then(json),
  finding: (id) => request(`/api/findings/${id}`).then(json),
  setDecision: (id, decision, deletionTransport, note) =>
    put(`/api/findings/${id}/decision`, { decision, deletionTransport, note }),
  setOwner: (id, owner, note) => put(`/api/findings/${id}/owner`, { owner, note }),
  setVerification: (id, status, evidence) => put(`/api/findings/${id}/verification`, { status, evidence }),
  impediments: (params) => request('/api/impediments' + qs(params)).then(json),
  cycleImpediment: (id) => request(`/api/impediments/${id}/cycle`, { method: 'POST' }).then(json),
  artifacts: () => request('/api/artifacts').then(json),
  artifact: (id) => request(`/api/artifacts/${id}`).then(json),
  approve: (id) => request(`/api/artifacts/${id}/approve`, { method: 'POST' }).then(json),
  unapprove: (id) => request(`/api/artifacts/${id}/approve`, { method: 'DELETE' }).then(json),
  batches: () => request('/api/import/batches').then(json),
  audit: (params) => request('/api/audit' + qs(params)).then(json),
  importAtc: (file, mode) => {
    const fd = new FormData();
    fd.append('file', file);
    return request('/api/import/atc' + qs({ mode }), { method: 'POST', body: fd }).then(json);
  },
  importUsage: (file) => {
    const fd = new FormData();
    fd.append('file', file);
    return request('/api/import/usage', { method: 'POST', body: fd }).then(json);
  },
  importSources: (files) => {
    const fd = new FormData();
    Array.from(files).forEach((f) => fd.append('files', f));
    return request('/api/import/source', { method: 'POST', body: fd }).then(json);
  },
  authSession: () => request('/api/auth/session').then(json),
  logout: () => request('/api/auth/logout', { method: 'POST' }).then(json),
  aiStatus: () => request('/api/ai/status').then(json),
  aiPropose: (body) => request('/api/ai/propose', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body)
  }).then(json),
  aiProposals: (artifactId) => request('/api/ai/proposals' + qs({ artifactId })).then(json),
  aiProposal: (id) => request(`/api/ai/proposals/${id}`).then(json),
  aiDecide: (id, accept) => request(`/api/ai/proposals/${id}/${accept ? 'accept' : 'reject'}`,
    { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: '{}' }).then(json),
  mcpStatus: () => request('/api/mcp/status').then(json),
  mcpRefresh: () => request('/api/mcp/refresh', { method: 'POST' }).then(json),
  uploadSpec: async (files) => {
    const fd = new FormData();
    files.forEach((f) => fd.append('files', f));
    const res = await fetch(apiUrl('/api/generate/spec'), { method: 'POST', body: fd, credentials: FETCH_CREDENTIALS });
    const body = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(body.message || body.error || `Upload failed (${res.status})`);
    return body;
  },
  generate: (body) => request('/api/generate', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body)
  }).then(json),
  transform: (id, source) => request(`/api/artifacts/${id}/transform`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ source: source || null })
  }).then(json),
  lastTransform: (id) => request(`/api/artifacts/${id}/transform`).then(json),
  transformBatch: () => request('/api/remediation/batch', { method: 'POST' }).then(json),
  resetSample: () => request('/api/sample/reset', { method: 'POST' }).then(json),
  manifest: () => request('/api/export/manifest').then(json)
};

export const links = {
  pkg: apiUrl('/api/export/package'),
  progress: apiUrl('/api/export/progress.csv'),
  impediments: apiUrl('/api/export/impediments.csv'),
  findings: apiUrl('/api/export/findings.csv'),
  runbook: apiUrl('/api/export/runbook.md'),
  transformPackage: apiUrl('/api/remediation/package'),
  artifactDownload: (id) => apiUrl(`/api/artifacts/${id}/download`),
  transformDownload: (id) => apiUrl(`/api/artifacts/${id}/transform/download`)
};
