import React from 'react';
import { AlertTriangle, RefreshCw, X } from 'lucide-react';

export default function ConflictBanner({ alert, onReload, onDismiss }) {
  if (!alert) return null;

  return (
    <div
      role="alert"
      className={`rounded-2xl border px-5 py-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3 shadow-sm ${
        alert.isConflict
          ? 'bg-amber-50 border-amber-300 text-amber-950'
          : 'bg-red-50 border-red-200 text-red-900'
      }`}
    >
      <div className="flex items-start gap-3">
        <AlertTriangle
          size={18}
          className={`shrink-0 mt-0.5 ${alert.isConflict ? 'text-amber-600' : 'text-red-600'}`}
        />
        <div className="text-xs space-y-0.5">
          <p className="font-black uppercase tracking-wider">
            {alert.title || (alert.isConflict ? 'Concurrent Modification Conflict (409)' : 'Operation Failed')}
          </p>
          <p className="font-semibold">{alert.message}</p>
        </div>
      </div>
      <div className="flex items-center gap-2 shrink-0">
        {onReload && (
          <button
            type="button"
            onClick={onReload}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-lg bg-[#0C2A3A] text-[#F7FAF7] text-xs font-bold hover:bg-[#16445C] transition-colors"
          >
            <RefreshCw size={13} />
            Refresh Latest State
          </button>
        )}
        {onDismiss && (
          <button
            type="button"
            onClick={onDismiss}
            aria-label="Dismiss alert"
            className="p-2 rounded-lg hover:bg-[#0C2A3A]/5 text-[#43606E]"
          >
            <X size={15} />
          </button>
        )}
      </div>
    </div>
  );
}
