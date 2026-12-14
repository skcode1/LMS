import React from 'react';
import { MapPin } from 'lucide-react';

export default function CorridorDistributionCard({ corridorBreakdown }) {
  const hubs = Array.isArray(corridorBreakdown) ? corridorBreakdown : [];
  const maxOrders = Math.max(1, ...hubs.map((h) => Number(h.orderCount ?? 0)));

  return (
    <div className="bg-[#F7FAF7] border border-[#C8D4C8] rounded-2xl p-5 flex flex-col justify-between h-full shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
      <div className="flex items-start justify-between gap-2 mb-3">
        <div>
          <h2 className="text-sm font-semibold text-[#0C2A3A]">Corridor &amp; Hub Distribution</h2>
          <p className="text-xs text-[#43606E] mt-0.5">Order volume &amp; available hub stock</p>
        </div>
        <span className="px-2 py-0.5 rounded-md text-[11px] font-mono bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A] tabular-nums">
          {hubs.length} Hubs
        </span>
      </div>

      {hubs.length > 0 ? (
        <div className="space-y-3 my-auto">
          {hubs.slice(0, 4).map((hub) => {
            const count = Number(hub.orderCount ?? 0);
            const active = Number(hub.activeCount ?? 0);
            const stock = Number(hub.availableStockUnits ?? 0);
            const widthPct = Math.max(6, Math.round((count * 100) / maxOrders));
            return (
              <div key={hub.hubName} className="space-y-1">
                <div className="flex items-center justify-between gap-2 text-xs">
                  <span className="font-semibold text-[#0C2A3A] inline-flex items-center gap-1 truncate">
                    <MapPin size={12} className="text-[#43606E] shrink-0" />
                    <span className="truncate">{hub.hubName}</span>
                  </span>
                  <span className="font-mono text-[11px] text-[#0C2A3A] tabular-nums shrink-0">
                    {count} ord · {active} active
                  </span>
                </div>
                <div className="w-full h-2 rounded-full bg-[#EDF2ED] overflow-hidden border border-[#C8D4C8]/60">
                  <div
                    className="h-full rounded-full bg-[#0C2A3A] transition-all duration-300"
                    style={{ width: `${widthPct}%` }}
                  />
                </div>
                <div className="text-[10px] font-mono text-[#43606E] tabular-nums text-right">
                  {stock.toLocaleString('en-IN')} live units at hub
                </div>
              </div>
            );
          })}
        </div>
      ) : (
        <div className="my-auto py-8 text-center text-xs text-[#43606E] bg-[#EDF2ED]/50 rounded-xl border border-[#C8D4C8]/70">
          No corridor activity yet. Place an order to view hub distribution.
        </div>
      )}
    </div>
  );
}
