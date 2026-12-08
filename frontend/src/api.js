const API_BASE = (import.meta.env.VITE_API_BASE || '').replace(/\/+$/, '');
const apiUrl = (path) => `${API_BASE}${path}`;

const request = async (url, init) => {
  let lastError = null;
  for (let attempt = 0; attempt < 3; attempt += 1) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 15000);
    try {
      return await fetch(apiUrl(url), { ...(init || {}), signal: controller.signal });
    } catch (e) {
      lastError = e;
      if (attempt < 2) await new Promise((r) => setTimeout(r, 300 * (attempt + 1)));
    } finally {
      clearTimeout(timer);
    }
  }
  throw new Error(lastError && lastError.name === 'AbortError'
    ? 'The API did not answer within 15s — is the Spring Boot service running?'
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

export const api = {
  dashboard: () => request('/api/dashboard').then(json),
  meta: () => request('/api/meta').then(json),
  findings: (params) => request('/api/findings' + qs(params)).then(json),
  impediments: (params) => request('/api/impediments' + qs(params)).then(json),
  cycleImpediment: (id) => request(`/api/impediments/${id}/cycle`, { method: 'POST' }).then(json),
  artifacts: () => request('/api/artifacts').then(json),
  artifact: (id) => request(`/api/artifacts/${id}`).then(json),
  saveSource: (id, source) =>
    request(`/api/artifacts/${id}/source`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ source })
    }).then(json),
  remediate: (id, source) =>
    request(`/api/artifacts/${id}/remediate`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ source })
    }).then(json),
  approve: (id) => request(`/api/artifacts/${id}/approve`, { method: 'POST' }).then(json),
  unapprove: (id) => request(`/api/artifacts/${id}/approve`, { method: 'DELETE' }).then(json),
  importAtc: (file) => {
    const fd = new FormData();
    fd.append('file', file);
    return request('/api/import/atc', { method: 'POST', body: fd }).then(json);
  },
  importSources: (files) => {
    const fd = new FormData();
    Array.from(files).forEach((f) => fd.append('files', f));
    return request('/api/import/source', { method: 'POST', body: fd }).then(json);
  },
  resetSample: () => request('/api/sample/reset', { method: 'POST' }).then(json),
  manifest: () => request('/api/export/manifest').then(json)
};

export const links = {
  pkg: apiUrl('/api/export/package'),
  progress: apiUrl('/api/export/progress.csv'),
  impediments: apiUrl('/api/export/impediments.csv'),
  findings: apiUrl('/api/export/findings.csv'),
  runbook: apiUrl('/api/export/runbook.md'),
  artifactDownload: (id) => apiUrl(`/api/artifacts/${id}/download`)
};
