import React from 'react';

function DeltaBadge({ value }) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) {
    return null;
  }
  const num = Number(value);
  const positive = num >= 0;
  return (
    <span
      className={`px-1.5 py-0.5 rounded text-[10px] font-mono font-semibold tabular-nums border ${
        positive
          ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
          : 'bg-rose-50 text-rose-700 border-rose-200'
      }`}
    >
      {positive ? '+' : ''}
      {num.toFixed(1)}%
    </span>
  );
}

export default function KpiStrip({ kpis }) {
  const safe = kpis || {};
  const totalOrders = Number(safe.totalOrders ?? 0);
  const totalSpend = Number(safe.totalSpendInr ?? 0);
  const fulfillmentRatePct = safe.fulfillmentRatePct;
  const activeCount = Number(safe.activeInTransitCount ?? 0);
  const avgDeliveryDays = safe.avgDeliveryDays;

  return (
    <div
      aria-label="Customer Executive KPIs"
      className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-5 gap-3"
    >
      <div className="bg-[#F7FAF7] border border-[#C8D4C8] rounded-xl p-4 flex flex-col justify-between gap-2 shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
        <div className="flex items-center justify-between gap-2">
          <span className="text-[11px] font-semibold uppercase tracking-wider text-[#43606E]">
            Total Orders
          </span>
          <DeltaBadge value={safe.ordersDeltaPercent} />
        </div>
        <div className="text-2xl font-bold text-[#0C2A3A] tabular-nums leading-none">
          {totalOrders.toLocaleString('en-IN')}
        </div>
        <span className="text-[11px] text-[#43606E]">Scoped to active range</span>
      </div>

      <div className="bg-[#F7FAF7] border border-[#C8D4C8] rounded-xl p-4 flex flex-col justify-between gap-2 shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
        <div className="flex items-center justify-between gap-2">
          <span className="text-[11px] font-semibold uppercase tracking-wider text-[#43606E]">
            Total Order Spend
          </span>
          <DeltaBadge value={safe.spendDeltaPercent} />
        </div>
        <div className="text-2xl font-bold text-[#0C2A3A] tabular-nums leading-none">
          INR {totalSpend.toLocaleString('en-IN', { maximumFractionDigits: 0 })}
        </div>
        <span className="text-[11px] text-[#43606E]">Excludes cancelled orders</span>
      </div>

      <div className="bg-[#F7FAF7] border border-[#C8D4C8] rounded-xl p-4 flex flex-col justify-between gap-2 shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
        <span className="text-[11px] font-semibold uppercase tracking-wider text-[#43606E]">
          Fulfillment Rate
        </span>
        <div className="text-2xl font-bold text-emerald-700 tabular-nums leading-none">
          {fulfillmentRatePct !== null && fulfillmentRatePct !== undefined
            ? `${Number(fulfillmentRatePct).toFixed(1)}%`
            : '—'}
        </div>
        <span className="text-[11px] text-[#43606E]">Delivered vs resolved</span>
      </div>

      <div className="bg-[#F7FAF7] border border-[#C8D4C8] rounded-xl p-4 flex flex-col justify-between gap-2 shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
        <span className="text-[11px] font-semibold uppercase tracking-wider text-[#43606E]">
          Active Shipments
        </span>
        <div className="text-2xl font-bold text-[#0C2A3A] tabular-nums leading-none">
          {activeCount.toLocaleString('en-IN')}
        </div>
        <span className="text-[11px] text-[#43606E]">Pending &amp; in-transit</span>
      </div>

      <div className="bg-[#F7FAF7] border border-[#C8D4C8] rounded-xl p-4 flex flex-col justify-between gap-2 shadow-[0_1px_4px_rgba(12,42,58,0.04)] col-span-2 sm:col-span-1">
        <span className="text-[11px] font-semibold uppercase tracking-wider text-[#43606E]">
          Avg. Delivery Time
        </span>
        <div className="text-2xl font-bold text-[#0C2A3A] tabular-nums leading-none">
          {avgDeliveryDays !== null && avgDeliveryDays !== undefined
            ? `${Number(avgDeliveryDays).toFixed(2)} Days`
            : '—'}
        </div>
        <span className="text-[11px] text-[#43606E]">Completed shipments</span>
      </div>
    </div>
  );
}
