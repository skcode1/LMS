import React from 'react';

export default function DeliverySpeedCard({ deliverySpeedTiers }) {
  const sameDay = Number(deliverySpeedTiers?.sameDayCount ?? 0);
  const nextDay = Number(deliverySpeedTiers?.nextDayCount ?? 0);
  const twoPlusDays = Number(deliverySpeedTiers?.twoPlusDaysCount ?? 0);
  const total = sameDay + nextDay + twoPlusDays;

  const tiers = [
    { label: 'Same-Day (≤24h)', count: sameDay, color: '#0C2A3A' },
    { label: 'Next-Day (24–48h)', count: nextDay, color: '#7C988A' },
    { label: '2+ Days (>48h)', count: twoPlusDays, color: '#43606E' },
  ];

  return (
    <div className="bg-[#F7FAF7] border border-[#C8D4C8] rounded-2xl p-5 flex flex-col justify-between h-full shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
      <div>
        <h2 className="text-sm font-semibold text-[#0C2A3A]">Delivery Speed Breakdown</h2>
        <p className="text-xs text-[#43606E] mt-0.5">Elapsed fulfillment tiers</p>
      </div>

      <div className="space-y-3 my-4">
        {tiers.map((tier) => {
          const pct = total > 0 ? Math.round((tier.count * 100) / total) : 0;
          return (
            <div key={tier.label} className="space-y-1.5">
              <div className="flex items-center justify-between text-xs">
                <span className="font-medium text-[#0C2A3A]">{tier.label}</span>
                <span className="font-mono font-semibold text-[#0C2A3A] tabular-nums">
                  {tier.count}
                  <span className="text-[#43606E] font-normal ml-1">({pct}%)</span>
                </span>
              </div>
              <div className="w-full h-2 rounded-full bg-[#EDF2ED] overflow-hidden border border-[#C8D4C8]/60">
                <div
                  className="h-full rounded-full transition-all duration-300"
                  style={{ width: `${pct}%`, backgroundColor: tier.color }}
                />
              </div>
            </div>
          );
        })}
      </div>

      <div className="pt-2 border-t border-[#EDF2ED] flex items-center justify-between text-[11px] text-[#43606E] tabular-nums">
        <span>Delivered Sample</span>
        <span className="font-mono font-semibold text-[#0C2A3A]">{total} Orders</span>
      </div>
    </div>
  );
}
