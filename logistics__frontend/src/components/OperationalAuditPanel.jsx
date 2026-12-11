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
      className="fixed inset-0 z-[120] flex items-center justify-end bg-[#0C2A3A]/10 backdrop-blur-md"
    >
      <div className="bg-[#F7FAF7] w-full h-full shadow-2xl flex flex-col border-l border-[#C8D4C8]">
        <div className="px-5 py-4 border-b border-[#164258] flex items-center justify-between bg-[#0C2A3A] text-[#F7FAF7]">
          <div className="flex items-center gap-3">
            <div className="p-2.5 bg-[#E2E9E2] text-[#0C2A3A] rounded-xl">
              <History size={20} />
            </div>
            <div>
              <h2 className="text-lg font-bold text-[#F7FAF7]">Operational Audit History</h2>
              <p className="text-xs text-[#B8C7C0]">
                Immutable state transitions, version bumps, and inventory deltas
              </p>
            </div>
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={loadAudit}
              disabled={loading}
              className="p-2 rounded-full bg-[#143D52] border border-[#1E526C] text-[#E2E9E2] hover:text-white"
              title="Refresh audit entries"
            >
              <RefreshCw size={16} className={loading ? 'animate-spin' : ''} />
            </button>
            <button
              type="button"
              onClick={onClose}
              aria-label="Close audit history"
              className="p-2 rounded-full bg-[#143D52] border border-[#1E526C] text-[#E2E9E2] hover:text-white"
            >
              <X size={16} />
            </button>
          </div>
        </div>

        <div className="px-5 py-3 border-b border-[#C8D4C8] bg-[#EDF2ED] flex flex-wrap gap-3">
          <select
            aria-label="Filter by entity type"
            value={entityType}
            onChange={(e) => {
              setPage(0);
              setEntityType(e.target.value);
            }}
            className="px-3.5 py-2 bg-[#F7FAF7] border border-[#C8D4C8] rounded-full text-xs font-bold text-[#0C2A3A]"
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
            className="px-3.5 py-2 bg-[#F7FAF7] border border-[#C8D4C8] rounded-full text-xs font-bold text-[#0C2A3A]"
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
            className="flex-1 min-w-[160px] px-4 py-2 bg-[#F7FAF7] border border-[#C8D4C8] rounded-full text-xs font-semibold text-[#0C2A3A]"
          />
        </div>

        <div className="flex-1 overflow-y-auto p-4 sm:p-5 space-y-3 bg-[#E2E9E2]/60">
          {error && (
            <div className="p-4 rounded-2xl bg-red-50 border border-red-200 text-xs font-bold text-red-700">
              {error}
            </div>
          )}

          {loading && entries.length === 0 ? (
            <p className="text-center text-xs font-bold text-[#43606E] py-12">LOADING AUDIT TRAIL...</p>
          ) : entries.length === 0 ? (
            <p className="text-center text-xs font-bold text-[#43606E] py-12">No audit records match these filters.</p>
          ) : (
            entries.map((entry) => {
              const expanded = expandedId === entry.id;
              return (
                <div
                  key={entry.id}
                  className="bg-[#F7FAF7] rounded-2xl border border-[#C8D4C8] p-3.5 sm:p-4 shadow-sm space-y-2"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-2">
                      <span className="px-2.5 py-0.5 rounded-full text-[10px] font-bold uppercase bg-[#0C2A3A]/10 text-[#0C2A3A] border border-[#0C2A3A]/20">
                        {entry.action}
                      </span>
                      <span className="text-xs font-bold text-[#0C2A3A]">
                        {entry.entityType} #{entry.entityId}
                      </span>
                      {entry.referenceCode && (
                        <span className="text-[11px] font-mono bg-[#EDF2ED] px-2 py-0.5 rounded text-[#43606E] border border-[#C8D4C8]">
                          {entry.referenceCode}
                        </span>
                      )}
                    </div>
                    <span className="text-[11px] text-[#66808C] font-medium">
                      {entry.createdAt ? new Date(entry.createdAt).toLocaleString() : ''}
                    </span>
                  </div>

                  <p className="text-xs font-semibold text-[#0C2A3A]">{entry.summary}</p>

                  <div className="flex flex-wrap items-center justify-between gap-2 text-[11px] text-[#43606E] pt-1">
                    <div className="flex items-center gap-2">
                      <ShieldCheck size={13} className="text-emerald-600" />
                      <span className="font-bold text-[#0C2A3A]">{entry.actorEmail}</span>
                      {entry.actorRole && (
                        <span className="px-1.5 py-0.5 rounded bg-[#EDF2ED] border border-[#C8D4C8] text-[10px] font-bold uppercase text-[#0C2A3A]">
                          {entry.actorRole}
                        </span>
                      )}
                      {(entry.previousVersion !== null && entry.previousVersion !== undefined) ||
                      (entry.newVersion !== null && entry.newVersion !== undefined) ? (
                        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-[#0C2A3A] text-[#E2E9E2] font-mono text-[10px] font-bold">
                          v{entry.previousVersion ?? '-'} <ArrowRight size={10} /> v{entry.newVersion ?? '-'}
                        </span>
                      ) : null}
                    </div>
                    <button
                      type="button"
                      onClick={() => setExpandedId(expanded ? null : entry.id)}
                      className="text-[#0C2A3A] hover:underline font-bold"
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
                    <div className="grid grid-cols-1 md:grid-cols-2 gap-3 pt-2 border-t border-[#DCE5DC]">
                      <div>
                        <p className="text-[10px] font-bold uppercase text-[#43606E] mb-1">Before State</p>
                        <pre className="text-[11px] bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl p-2.5 overflow-x-auto text-[#0C2A3A]">
                          {formatStateJson(entry.previousState)}
                        </pre>
                      </div>
                      <div>
                        <p className="text-[10px] font-bold uppercase text-[#43606E] mb-1">After State</p>
                        <pre className="text-[11px] bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl p-2.5 overflow-x-auto text-[#0C2A3A]">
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

        <div className="px-5 py-3 border-t border-[#C8D4C8] bg-[#EDF2ED] flex items-center justify-between text-xs">
          <span className="text-[#43606E] font-medium">
            Page {page + 1} of {Math.max(1, totalPages)}
          </span>
          <div className="flex gap-2">
            <button
              type="button"
              disabled={page <= 0}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
              className="px-4 py-1.5 rounded-full border border-[#C8D4C8] bg-[#F7FAF7] text-[#0C2A3A] font-bold disabled:opacity-40"
            >
              Previous
            </button>
            <button
              type="button"
              disabled={page + 1 >= totalPages}
              onClick={() => setPage((p) => p + 1)}
              className="px-4 py-1.5 rounded-full border border-[#C8D4C8] bg-[#F7FAF7] text-[#0C2A3A] font-bold disabled:opacity-40"
            >
              Next
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
