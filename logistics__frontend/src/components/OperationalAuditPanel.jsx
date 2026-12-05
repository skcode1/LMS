import React, { useState, useEffect, useCallback } from 'react';
import { History, X, RefreshCw, ArrowRight, ShieldCheck } from 'lucide-react';
import { api } from '../api/client';

function formatStateJson(raw) {
  if (!raw) return '—';
  try {
    return JSON.stringify(JSON.parse(raw), null, 2);
  } catch {
    return raw;
  }
}

export default function OperationalAuditPanel({ isOpen, onClose }) {
  const [entries, setEntries] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [entityType, setEntityType] = useState('');
  const [actionFilter, setActionFilter] = useState('');
  const [actorFilter, setActorFilter] = useState('');
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [expandedId, setExpandedId] = useState(null);

  const loadAudit = useCallback(async () => {
    if (!isOpen) return;
    setLoading(true);
    setError(null);
    try {
      const res = await api.get('/api/audit/operations', {
        params: {
          page,
          size: 15,
          sort: 'createdAt',
          dir: 'desc',
          ...(entityType ? { entityType } : {}),
          ...(actionFilter ? { action: actionFilter } : {}),
          ...(actorFilter.trim() ? { actorEmail: actorFilter.trim() } : {}),
        },
      });
      setEntries(res?.content || []);
      setTotalPages(res?.totalPages || 0);
    } catch (err) {
      setError(err?.message || 'Failed to load operational audit trail');
    } finally {
      setLoading(false);
    }
  }, [isOpen, page, entityType, actionFilter, actorFilter]);

  useEffect(() => {
    loadAudit();
  }, [loadAudit]);

  if (!isOpen) return null;

  return (
    <div
      role="dialog"
      aria-label="Operational Audit History"
      className="fixed inset-0 z-[120] flex items-center justify-end bg-slate-900/50 backdrop-blur-sm"
    >
      <div className="bg-white w-full max-w-3xl h-full shadow-2xl flex flex-col border-l border-slate-200">
        <div className="px-6 py-5 border-b border-slate-200 flex items-center justify-between bg-slate-50">
          <div className="flex items-center gap-3">
            <div className="p-2.5 bg-slate-900 text-white rounded-xl">
              <History size={20} />
            </div>
            <div>
              <h2 className="text-lg font-black text-slate-900">Operational Audit History</h2>
              <p className="text-xs text-slate-500">
                Immutable state transitions, version bumps, and inventory deltas
              </p>
            </div>
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={loadAudit}
              disabled={loading}
              className="p-2 rounded-xl bg-white border border-slate-200 text-slate-600 hover:text-slate-900"
              title="Refresh audit entries"
            >
              <RefreshCw size={16} className={loading ? 'animate-spin' : ''} />
            </button>
            <button
              type="button"
              onClick={onClose}
              aria-label="Close audit history"
              className="p-2 rounded-xl bg-white border border-slate-200 text-slate-600 hover:text-slate-900"
            >
              <X size={16} />
            </button>
          </div>
        </div>

        <div className="px-6 py-3 border-b border-slate-100 bg-white flex flex-wrap gap-3">
          <select
            aria-label="Filter by entity type"
            value={entityType}
            onChange={(e) => {
              setPage(0);
              setEntityType(e.target.value);
            }}
            className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold text-slate-800"
          >
            <option value="">All Entities</option>
            <option value="INVENTORY">INVENTORY</option>
            <option value="ORDER">ORDER</option>
            <option value="SHIPMENT">SHIPMENT</option>
          </select>
          <select
            aria-label="Filter by action"
            value={actionFilter}
            onChange={(e) => {
              setPage(0);
              setActionFilter(e.target.value);
            }}
            className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold text-slate-800"
          >
            <option value="">All Actions</option>
            <option value="STOCK_ADJUSTED">STOCK_ADJUSTED</option>
            <option value="STOCK_RESERVED">STOCK_RESERVED</option>
            <option value="STOCK_COMMITTED">STOCK_COMMITTED</option>
            <option value="STOCK_RELEASED">STOCK_RELEASED</option>
            <option value="ORDER_CREATED">ORDER_CREATED</option>
            <option value="ORDER_STATUS_UPDATED">ORDER_STATUS_UPDATED</option>
            <option value="ORDER_DELETED">ORDER_DELETED</option>
            <option value="SHIPMENT_CREATED">SHIPMENT_CREATED</option>
            <option value="SHIPMENT_PROGRESS_UPDATED">SHIPMENT_PROGRESS_UPDATED</option>
            <option value="SHIPMENT_DELETED">SHIPMENT_DELETED</option>
          </select>
          <input
            type="text"
            value={actorFilter}
            onChange={(e) => {
              setPage(0);
              setActorFilter(e.target.value);
            }}
            placeholder="Filter actor email..."
            className="flex-1 min-w-[160px] px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-semibold text-slate-800"
          />
        </div>

        <div className="flex-1 overflow-y-auto p-6 space-y-3 bg-slate-50/50">
          {error && (
            <div className="p-4 rounded-2xl bg-red-50 border border-red-200 text-xs font-bold text-red-700">
              {error}
            </div>
          )}

          {loading && entries.length === 0 ? (
            <p className="text-center text-xs font-bold text-slate-400 py-12">LOADING AUDIT TRAIL...</p>
          ) : entries.length === 0 ? (
            <p className="text-center text-xs font-bold text-slate-400 py-12">No audit records match these filters.</p>
          ) : (
            entries.map((entry) => {
              const expanded = expandedId === entry.id;
              return (
                <div
                  key={entry.id}
                  className="bg-white rounded-2xl border border-slate-200 p-4 shadow-sm space-y-2"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-2">
                      <span className="px-2.5 py-0.5 rounded-full text-[10px] font-black uppercase bg-blue-50 text-blue-700 border border-blue-100">
                        {entry.action}
                      </span>
                      <span className="text-xs font-black text-slate-900">
                        {entry.entityType} #{entry.entityId}
                      </span>
                      {entry.referenceCode && (
                        <span className="text-[11px] font-mono bg-slate-100 px-2 py-0.5 rounded text-slate-600">
                          {entry.referenceCode}
                        </span>
                      )}
                    </div>
                    <span className="text-[11px] text-slate-400 font-medium">
                      {entry.createdAt ? new Date(entry.createdAt).toLocaleString() : ''}
                    </span>
                  </div>

                  <p className="text-xs font-semibold text-slate-700">{entry.summary}</p>

                  <div className="flex flex-wrap items-center justify-between gap-2 text-[11px] text-slate-500 pt-1">
                    <div className="flex items-center gap-2">
                      <ShieldCheck size={13} className="text-emerald-600" />
                      <span className="font-bold text-slate-700">{entry.actorEmail}</span>
                      {entry.actorRole && (
                        <span className="px-1.5 py-0.5 rounded bg-slate-100 text-[10px] font-black uppercase text-slate-600">
                          {entry.actorRole}
                        </span>
                      )}
                      {(entry.previousVersion !== null && entry.previousVersion !== undefined) ||
                      (entry.newVersion !== null && entry.newVersion !== undefined) ? (
                        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-indigo-50 text-indigo-700 font-mono text-[10px] font-bold">
                          v{entry.previousVersion ?? '-'} <ArrowRight size={10} /> v{entry.newVersion ?? '-'}
                        </span>
                      ) : null}
                    </div>
                    <button
                      type="button"
                      onClick={() => setExpandedId(expanded ? null : entry.id)}
                      className="text-blue-600 hover:underline font-bold"
                    >
                      {expanded ? 'Hide State Diff' : 'View State Diff'}
                    </button>
                  </div>

                  {entry.deltaSummary && (
                    <p className="text-[11px] font-mono bg-amber-50 text-amber-900 border border-amber-100 px-2.5 py-1 rounded-lg">
                      {entry.deltaSummary}
                    </p>
                  )}

                  {expanded && (
                    <div className="grid grid-cols-1 md:grid-cols-2 gap-3 pt-2 border-t border-slate-100">
                      <div>
                        <p className="text-[10px] font-black uppercase text-slate-400 mb-1">Before State</p>
                        <pre className="text-[11px] bg-slate-50 border border-slate-200 rounded-xl p-2.5 overflow-x-auto text-slate-700">
                          {formatStateJson(entry.previousState)}
                        </pre>
                      </div>
                      <div>
                        <p className="text-[10px] font-black uppercase text-slate-400 mb-1">After State</p>
                        <pre className="text-[11px] bg-slate-50 border border-slate-200 rounded-xl p-2.5 overflow-x-auto text-slate-700">
                          {formatStateJson(entry.newState)}
                        </pre>
                      </div>
                    </div>
                  )}
                </div>
              );
            })
          )}
        </div>

        <div className="px-6 py-3 border-t border-slate-200 bg-white flex items-center justify-between text-xs">
          <span className="text-slate-500 font-medium">
            Page {page + 1} of {Math.max(1, totalPages)}
          </span>
          <div className="flex gap-2">
            <button
              type="button"
              disabled={page <= 0}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
              className="px-3 py-1.5 rounded-lg border border-slate-200 font-bold disabled:opacity-40"
            >
              Previous
            </button>
            <button
              type="button"
              disabled={page + 1 >= totalPages}
              onClick={() => setPage((p) => p + 1)}
              className="px-3 py-1.5 rounded-lg border border-slate-200 font-bold disabled:opacity-40"
            >
              Next
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
