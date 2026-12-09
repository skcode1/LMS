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
    <div className="max-w-[1400px] mx-auto px-4 sm:px-6 py-6 space-y-6">
      <div className="bento-panel px-5 sm:px-6 py-4 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="flex items-start sm:items-center gap-4">
          <div className="w-11 h-11 rounded-2xl bg-[#0C2A3A] text-[#E2E9E2] flex items-center justify-center shrink-0 shadow-sm">
            <Icon size={19} />
          </div>
          <div>
            <div className="flex flex-wrap items-center gap-2">
              <span className="px-3 py-0.5 rounded-full text-[11px] font-semibold uppercase tracking-wide border bg-[#0C2A3A]/10 text-[#0C2A3A] border-[#0C2A3A]/20">
                {meta.badge}
              </span>
              <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[11px] font-medium bg-emerald-50 text-emerald-700 border border-emerald-200">
                <span className="w-1.5 h-1.5 rounded-full bg-emerald-500 animate-pulse" />
                Sync: Live
              </span>
            </div>
            <h1 className="text-xl font-semibold tracking-tight text-[#0C2A3A] mt-1.5">
              {meta.title}
            </h1>
            <p className="text-xs text-[#43606E] mt-0.5">
              {meta.description}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-3 self-start sm:self-center">
          {user?.email && (
            <span className="hidden md:inline-block font-mono text-xs text-[#43606E] bg-[#EDF2ED] border border-[#C8D4C8] px-3 py-1.5 rounded-full">
              {user.email}
            </span>
          )}
          {canViewAuditHistory && (
            <button
              type="button"
              onClick={() => setAuditOpen(true)}
              className="inline-flex items-center gap-1.5 px-4 h-9 rounded-full bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold transition-colors shrink-0 shadow-xs"
            >
              <History size={14} />
              Audit History
            </button>
          )}
        </div>
      </div>

      <Dashboard />

      {canViewAuditHistory && (
        <OperationalAuditPanel isOpen={auditOpen} onClose={() => setAuditOpen(false)} />
      )}
    </div>
  );
}
