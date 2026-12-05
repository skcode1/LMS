import React, { useState } from 'react';
import { ShieldCheck, Truck, Package, History } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { getPortalMeta } from '../utils/portalRoutes';
import Dashboard from './dashboard';
import OperationalAuditPanel from './OperationalAuditPanel';

const PORTAL_ICON = {
  ADMIN: ShieldCheck,
  OPERATOR: Truck,
  CUSTOMER: Package,
};

export default function PortalDashboard({ portalRole }) {
  const { user } = useAuth();
  const effectiveRole = portalRole || user?.role || 'CUSTOMER';
  const meta = getPortalMeta(effectiveRole);
  const Icon = PORTAL_ICON[effectiveRole] || Package;
  const canViewAuditHistory = effectiveRole === 'OPERATOR' || effectiveRole === 'ADMIN';
  const [auditOpen, setAuditOpen] = useState(false);

  return (
    <div className="max-w-7xl mx-auto px-6 md:px-12 py-8 space-y-6">
      <div className="bg-white rounded-3xl border border-slate-200 px-6 py-5 shadow-sm flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="flex items-center gap-4">
          <div className="w-11 h-11 rounded-2xl bg-slate-900 text-white flex items-center justify-center shrink-0">
            <Icon size={20} />
          </div>
          <div>
            <div className="flex items-center gap-2">
              <span className="text-[10px] font-black uppercase tracking-[0.15em] px-2.5 py-0.5 rounded-full bg-blue-50 text-blue-700 border border-blue-100">
                {meta.badge}
              </span>
              {user?.email && (
                <span className="text-xs font-medium text-slate-400">
                  {user.email}
                </span>
              )}
            </div>
            <h1 className="text-lg md:text-xl font-black text-slate-900 mt-1">
              {meta.title}
            </h1>
            <p className="text-xs text-slate-500 mt-0.5">
              {meta.description}
            </p>
          </div>
        </div>
        {canViewAuditHistory && (
          <button
            type="button"
            onClick={() => setAuditOpen(true)}
            className="inline-flex items-center gap-2 px-4 py-2.5 rounded-2xl bg-slate-900 hover:bg-slate-800 text-white text-xs font-black uppercase tracking-wider shadow-sm transition-all shrink-0"
          >
            <History size={15} />
            Audit History
          </button>
        )}
      </div>

      <Dashboard />

      {canViewAuditHistory && (
        <OperationalAuditPanel isOpen={auditOpen} onClose={() => setAuditOpen(false)} />
      )}
    </div>
  );
}
