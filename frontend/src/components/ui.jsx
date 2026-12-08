import React, { createContext, useCallback, useContext, useEffect, useState } from 'react';

const ToastCtx = createContext(() => {});
export const useToast = () => useContext(ToastCtx);

export function ToastProvider({ children }) {
  const [items, setItems] = useState([]);
  const push = useCallback((title, detail, type = 'ok') => {
    const id = Math.random().toString(36).slice(2);
    setItems((list) => [...list, { id, title, detail, type }]);
    setTimeout(() => setItems((list) => list.filter((t) => t.id !== id)), 5200);
  }, []);
  const dismiss = (id) => setItems((list) => list.filter((t) => t.id !== id));

  return (
    <ToastCtx.Provider value={push}>
      {children}
      <div className="toasts" aria-live="polite">
        {items.map((t) => (
          <div key={t.id} className={'toast ' + t.type}>
            <span className="tic">{t.type === 'ok' ? 'OK' : t.type === 'warn' ? '!' : '×'}</span>
            <div className="tbody">
              <b>{t.title}</b>
              {t.detail ? <span>{t.detail}</span> : null}
            </div>
            <button className="tx" aria-label="Dismiss" onClick={() => dismiss(t.id)}>×</button>
          </div>
        ))}
      </div>
    </ToastCtx.Provider>
  );
}

export function Modal({ title, open, onClose, children, footer }) {
  useEffect(() => {
    if (!open) return undefined;
    const onKey = (e) => { if (e.key === 'Escape') onClose(); };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [open, onClose]);

  if (!open) return null;
  return (
    <div className="modal-back on" role="dialog" aria-modal="true" aria-label={title} onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}>
      <div className="modal">
        <div className="modal-head">
          <div className="modal-title">{title}</div>
          <button className="modal-close" onClick={onClose} aria-label="Close dialog">×</button>
        </div>
        <div className="modal-body">{children}</div>
        <div className="modal-foot">
          {footer}
          <button className="btn ghost" onClick={onClose}>Close</button>
        </div>
      </div>
    </div>
  );
}

export function Loading({ label = 'Loading programme data' }) {
  return (
    <div className="loading">
      {label}
      <div className="bar"><i /></div>
    </div>
  );
}

export function ErrorBox({ message }) {
  return <div className="err-box">Could not reach the backend: {message}</div>;
}

export function downloadText(name, text, type = 'text/csv;charset=utf-8') {
  const blob = new Blob([text], { type });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = name;
  document.body.appendChild(a);
  a.click();
  setTimeout(() => { URL.revokeObjectURL(url); a.remove(); }, 1200);
}
