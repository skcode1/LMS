import React, { useState } from 'react';
import { ShieldCheck, Truck, Package, History, ShoppingBag, ArrowRight } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { getPortalMeta } from '../utils/portalRoutes';
import Dashboard from './dashboard';
import OperationalAuditPanel from './OperationalAuditPanel';
import MasterDataManager from './MasterDataManager';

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
    <div className="w-full space-y-3">
      <div className="bento-panel p-4 sm:p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="flex items-start sm:items-center gap-4">
          <div className="w-11 h-11 rounded-2xl bg-[#0C2A3A] text-[#E2E9E2] flex items-center justify-center shrink-0 shadow-sm">
            <Icon size={19} />
          </div>
          <div>
            <div className="flex flex-wrap items-center gap-2">
              <span className="px-2 py-0.5 rounded-md text-[11px] font-mono uppercase tracking-wide border border-[#C8D4C8] bg-[#EDF2ED] text-[#0C2A3A]">
                {meta.badge}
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
            <span className="hidden md:inline-block font-mono text-xs text-[#43606E] bg-[#EDF2ED] border border-[#C8D4C8] px-3 py-1.5 rounded-lg">
              {user.email}
            </span>
          )}
          {canViewAuditHistory && (
            <button
              type="button"
              onClick={() => setAuditOpen(true)}
              className="inline-flex items-center gap-1.5 px-4 h-9 rounded-lg bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold transition-colors shrink-0 shadow-xs"
            >
              <History size={14} />
              Audit History
            </button>
          )}
        </div>
      </div>

      {effectiveRole === 'CUSTOMER' && (
        <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
          <a
            href="/orders"
            className="bento-panel p-4 flex items-center justify-between gap-3 hover:border-[#0C2A3A] transition-colors"
          >
            <div className="flex items-center gap-3">
              <div className="w-9 h-9 rounded-xl bg-[#0C2A3A] text-[#E2E9E2] flex items-center justify-center shrink-0">
                <ShoppingBag size={16} />
              </div>
              <div>
                <p className="text-sm font-semibold text-[#0C2A3A]">Catalog &amp; Place Order</p>
                <p className="text-xs text-[#43606E]">Browse verified SKUs and reserve stock</p>
              </div>
            </div>
            <ArrowRight size={15} className="text-[#43606E]" />
          </a>
          <a
            href="/shipments"
            className="bento-panel p-4 flex items-center justify-between gap-3 hover:border-[#0C2A3A] transition-colors"
          >
            <div className="flex items-center gap-3">
              <div className="w-9 h-9 rounded-xl bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A] flex items-center justify-center shrink-0">
                <Truck size={16} />
              </div>
              <div>
                <p className="text-sm font-semibold text-[#0C2A3A]">My Shipments</p>
                <p className="text-xs text-[#43606E]">Follow live route &amp; ETA status</p>
              </div>
            </div>
            <ArrowRight size={15} className="text-[#43606E]" />
          </a>
          <a
            href="/track"
            className="bento-panel p-4 flex items-center justify-between gap-3 hover:border-[#0C2A3A] transition-colors"
          >
            <div className="flex items-center gap-3">
              <div className="w-9 h-9 rounded-xl bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A] flex items-center justify-center shrink-0">
                <Package size={16} />
              </div>
              <div>
                <p className="text-sm font-semibold text-[#0C2A3A]">Tracking Token Lookup</p>
                <p className="text-xs text-[#43606E]">Verify receiver corridor progress</p>
              </div>
            </div>
            <ArrowRight size={15} className="text-[#43606E]" />
          </a>
        </div>
      )}

      <Dashboard />

      {effectiveRole === 'ADMIN' && <MasterDataManager compact />}

      {canViewAuditHistory && (
        <OperationalAuditPanel isOpen={auditOpen} onClose={() => setAuditOpen(false)} />
      )}
    </div>
  );
}
