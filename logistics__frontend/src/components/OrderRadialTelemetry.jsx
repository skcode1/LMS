import React, { useMemo, useState } from 'react';

function deriveFromOrders(orders = []) {
  const list = Array.isArray(orders) ? orders : [];
  let deliveredCount = 0;
  let inTransitCount = 0;
  let pendingCount = 0;
  let rtoOrCancelledCount = 0;
  let activeReserveUnits = 0;

  list.forEach((order) => {
    const rawStatus = String(order?.shipmentStatus || order?.status || 'PENDING').toUpperCase();
    const qty = Math.max(0, Number(order?.quantity ?? 0));
    if (rawStatus === 'DELIVERED') {
      deliveredCount += 1;
    } else if (rawStatus === 'IN_TRANSIT' || rawStatus === 'OUT_FOR_DELIVERY' || rawStatus === 'DELAYED' || rawStatus === 'DISPATCHED') {
      inTransitCount += 1;
      activeReserveUnits += qty;
    } else if (rawStatus === 'RTO_REQUESTED' || rawStatus === 'RTO_COMPLETED' || rawStatus === 'CANCELLED') {
      rtoOrCancelledCount += 1;
    } else {
      pendingCount += 1;
      activeReserveUnits += qty;
    }
  });

  const totalOrders = deliveredCount + inTransitCount + pendingCount + rtoOrCancelledCount;
  const pct = (count) => (totalOrders === 0 ? 0 : Math.round((count * 1000) / totalOrders) / 10);
  const resolved = deliveredCount + rtoOrCancelledCount;

  return {
    totalOrders,
    deliveredCount,
    deliveredPct: pct(deliveredCount),
    inTransitCount,
    inTransitPct: pct(inTransitCount),
    pendingCount,
    pendingPct: pct(pendingCount),
    rtoOrCancelledCount,
    rtoOrCancelledPct: pct(rtoOrCancelledCount),
    fulfillmentCompletionRate: resolved === 0 ? 0 : Math.round((deliveredCount * 1000) / resolved) / 10,
    activeReserveUnits,
  };
}

function MiniRadialGauge({ valuePct, label, sublabel, strokeColor }) {
  const clamped = Math.max(0, Math.min(100, Number(valuePct ?? 0)));
  const radius = 32;
  const circumference = 2 * Math.PI * radius;
  const filled = (clamped / 100) * circumference;

  return (
    <div className="bg-[#EDF2ED]/70 border border-[#C8D4C8] rounded-xl p-3 flex flex-col items-center text-center gap-2">
      <div className="relative w-20 h-20 flex items-center justify-center">
        <svg viewBox="0 0 84 84" className="w-full h-full -rotate-90" aria-hidden="true">
          <circle
            cx="42"
            cy="42"
            r={radius}
            fill="none"
            stroke="#C8D4C8"
            strokeWidth="7"
          />
          {clamped > 0 && (
            <circle
              cx="42"
              cy="42"
              r={radius}
              fill="none"
              stroke={strokeColor}
              strokeWidth="7"
              strokeLinecap="round"
              strokeDasharray={`${filled} ${circumference}`}
              className="transition-all duration-500"
            />
          )}
        </svg>
        <div className="absolute inset-0 flex items-center justify-center">
          <span className="text-xs font-bold text-[#0C2A3A] tabular-nums">
            {clamped.toFixed(1)}%
          </span>
        </div>
      </div>
      <div>
        <p className="text-[11px] font-semibold text-[#0C2A3A] leading-tight">{label}</p>
        <p className="text-[10px] font-mono text-[#43606E] tabular-nums mt-0.5">{sublabel}</p>
      </div>
    </div>
  );
}

export default function OrderRadialTelemetry({ telemetry, orders = [], scope = 'OPERATOR' }) {
  const [hoveredKey, setHoveredKey] = useState(null);
  const isCustomer = String(scope).toUpperCase() === 'CUSTOMER';

  const metrics = useMemo(() => {
    if (telemetry && typeof telemetry === 'object' && typeof telemetry.totalOrders === 'number') {
      return {
        totalOrders: Number(telemetry.totalOrders ?? 0),
        deliveredCount: Number(telemetry.deliveredCount ?? 0),
        deliveredPct: Number(telemetry.deliveredPct ?? 0),
        inTransitCount: Number(telemetry.inTransitCount ?? 0),
        inTransitPct: Number(telemetry.inTransitPct ?? 0),
        pendingCount: Number(telemetry.pendingCount ?? 0),
        pendingPct: Number(telemetry.pendingPct ?? 0),
        rtoOrCancelledCount: Number(telemetry.rtoOrCancelledCount ?? 0),
        rtoOrCancelledPct: Number(telemetry.rtoOrCancelledPct ?? 0),
        fulfillmentCompletionRate: Number(telemetry.fulfillmentCompletionRate ?? 0),
        activeReserveUnits: Number(telemetry.activeReserveUnits ?? 0),
      };
    }
    return deriveFromOrders(orders);
  }, [telemetry, orders]);

  const segments = useMemo(
    () => [
      {
        key: 'delivered',
        label: isCustomer ? 'Delivered' : 'Successful',
        count: metrics.deliveredCount,
        pct: metrics.deliveredPct,
        color: '#0F766E',
      },
      {
        key: 'inTransit',
        label: isCustomer ? 'In Transit' : 'On Route',
        count: metrics.inTransitCount,
        pct: metrics.inTransitPct,
        color: '#0C2A3A',
      },
      {
        key: 'pending',
        label: isCustomer ? 'Pending Dispatch' : 'Awaiting',
        count: metrics.pendingCount,
        pct: metrics.pendingPct,
        color: '#B45309',
      },
      {
        key: 'rtoOrCancelled',
        label: 'RTO / Cancelled',
        count: metrics.rtoOrCancelledCount,
        pct: metrics.rtoOrCancelledPct,
        color: '#B91C1C',
      },
    ],
    [isCustomer, metrics]
  );

  const total = metrics.totalOrders;
  const radius = 64;
  const circumference = 2 * Math.PI * radius;
  let offset = 0;

  const activeCount = metrics.inTransitCount + metrics.pendingCount;
  const activeSharePct = total === 0 ? 0 : Math.round((activeCount * 1000) / total) / 10;
  const activeSegment = hoveredKey ? segments.find((s) => s.key === hoveredKey) : null;

  return (
    <section
      aria-label="Order Radial Telemetry"
      className="grid grid-cols-1 lg:grid-cols-12 gap-4 w-full"
    >
      {/* Left Panel — Multi-Segment Radial Distribution Ring */}
      <div className="lg:col-span-5 bg-[#F7FAF7] border border-[#C8D4C8] rounded-xl p-5 flex flex-col sm:flex-row items-center gap-6 shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
        <div className="relative w-44 h-44 shrink-0 flex items-center justify-center">
          <svg
            viewBox="0 0 180 180"
            className="w-full h-full -rotate-90"
            role="img"
            aria-label="Order lifecycle distribution ring"
          >
            <circle
              cx="90"
              cy="90"
              r={radius}
              fill="none"
              stroke="#C8D4C8"
              strokeWidth="18"
              strokeOpacity={total === 0 ? 0.65 : 0.3}
            />
            {total > 0 &&
              segments.map((seg) => {
                if (seg.count <= 0) return null;
                const arcLen = (seg.count / total) * circumference;
                const dashArray = `${arcLen} ${circumference}`;
                const dashOffset = -offset;
                offset += arcLen;
                const isFocused = hoveredKey === seg.key;
                const dimmed = hoveredKey !== null && !isFocused;

                return (
                  <circle
                    key={seg.key}
                    cx="90"
                    cy="90"
                    r={radius}
                    fill="none"
                    stroke={seg.color}
                    strokeWidth={isFocused ? 22 : 18}
                    strokeOpacity={dimmed ? 0.35 : 1}
                    strokeDasharray={dashArray}
                    strokeDashoffset={dashOffset}
                    className="transition-all duration-500 cursor-pointer outline-none"
                    tabIndex={0}
                    onMouseEnter={() => setHoveredKey(seg.key)}
                    onMouseLeave={() => setHoveredKey(null)}
                    onFocus={() => setHoveredKey(seg.key)}
                    onBlur={() => setHoveredKey(null)}
                  />
                );
              })}
          </svg>
          <div className="absolute inset-0 flex flex-col items-center justify-center pointer-events-none text-center px-4">
            <span className="text-3xl font-bold text-[#0C2A3A] tabular-nums leading-none">
              {activeSegment ? activeSegment.count : total}
            </span>
            <span className="text-[10px] font-mono font-semibold uppercase tracking-wider text-[#43606E] mt-1.5">
              {activeSegment
                ? activeSegment.label
                : isCustomer
                  ? 'Total Orders'
                  : 'Total Volume'}
            </span>
            {activeSegment && (
              <span className="text-[11px] font-mono font-semibold text-[#0C2A3A] tabular-nums mt-0.5">
                {activeSegment.pct.toFixed(1)}%
              </span>
            )}
          </div>
        </div>

        <div className="flex-1 w-full space-y-2">
          <div>
            <h2 className="text-sm font-semibold text-[#0C2A3A]">Order Lifecycle Mix</h2>
            <p className="text-xs text-[#43606E] mt-0.5">
              {isCustomer ? 'Your live order states' : 'Organization-wide live distribution'}
            </p>
          </div>
          <div className="grid grid-cols-2 gap-2 pt-1">
            {segments.map((seg) => (
              <button
                key={seg.key}
                type="button"
                onMouseEnter={() => setHoveredKey(seg.key)}
                onMouseLeave={() => setHoveredKey(null)}
                onFocus={() => setHoveredKey(seg.key)}
                onBlur={() => setHoveredKey(null)}
                className={`text-left p-2 rounded-lg border transition-colors ${
                  hoveredKey === seg.key
                    ? 'bg-[#EDF2ED] border-[#0C2A3A]/40'
                    : 'bg-[#EDF2ED]/50 border-[#C8D4C8]/80'
                }`}
              >
                <div className="flex items-center gap-1.5">
                  <span
                    className="w-2 h-2 rounded-full shrink-0"
                    style={{ backgroundColor: seg.color }}
                  />
                  <span className="text-[11px] font-medium text-[#43606E] truncate">
                    {seg.label}
                  </span>
                </div>
                <div className="mt-1 flex items-baseline justify-between gap-1 tabular-nums">
                  <span className="text-sm font-bold text-[#0C2A3A]">{seg.count}</span>
                  <span className="text-[10px] font-mono text-[#43606E]">
                    {seg.pct.toFixed(1)}%
                  </span>
                </div>
              </button>
            ))}
          </div>
        </div>
      </div>

      {/* Center Panel — Radial Fulfillment & Active Load Gauges */}
      <div className="lg:col-span-4 bg-[#F7FAF7] border border-[#C8D4C8] rounded-xl p-5 flex flex-col justify-between gap-4 shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
        <div className="flex items-start justify-between gap-2">
          <div>
            <h2 className="text-sm font-semibold text-[#0C2A3A]">Fulfillment &amp; Active Load</h2>
            <p className="text-xs text-[#43606E] mt-0.5">Completion accuracy &amp; reserved stock</p>
          </div>
          <span className="px-2 py-0.5 rounded-md text-[10px] font-mono uppercase bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A]">
            {scope}
          </span>
        </div>

        <div className="grid grid-cols-2 gap-3 my-auto">
          <MiniRadialGauge
            valuePct={metrics.fulfillmentCompletionRate}
            label="Completion Ratio"
            sublabel={`${metrics.deliveredCount} delivered`}
            strokeColor="#0F766E"
          />
          <MiniRadialGauge
            valuePct={activeSharePct}
            label="Active In-Flight"
            sublabel={`${metrics.activeReserveUnits.toLocaleString('en-IN')} units reserved`}
            strokeColor="#0C2A3A"
          />
        </div>
      </div>

      {/* Right Panel — Live Status Breakdown Ledger */}
      <div className="lg:col-span-3 bg-[#F7FAF7] border border-[#C8D4C8] rounded-xl p-5 flex flex-col justify-between shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
        <div className="mb-3">
          <h2 className="text-sm font-semibold text-[#0C2A3A]">Status Breakdown</h2>
          <p className="text-xs text-[#43606E] mt-0.5">Proportional share</p>
        </div>

        <div className="space-y-2.5 my-auto">
          {segments.map((seg) => (
            <div
              key={seg.key}
              onMouseEnter={() => setHoveredKey(seg.key)}
              onMouseLeave={() => setHoveredKey(null)}
              className="space-y-1 cursor-default"
            >
              <div className="flex items-center justify-between gap-2 text-xs">
                <span className="inline-flex items-center gap-1.5 font-medium text-[#0C2A3A] truncate">
                  <span
                    className="w-2 h-2 rounded-full shrink-0"
                    style={{ backgroundColor: seg.color }}
                  />
                  <span className="truncate">{seg.label}</span>
                </span>
                <span className="font-mono font-semibold text-[#0C2A3A] tabular-nums shrink-0">
                  {seg.count}{' '}
                  <span className="text-[#43606E] font-normal">({seg.pct.toFixed(1)}%)</span>
                </span>
              </div>
              <div className="w-full h-1.5 rounded-full bg-[#EDF2ED] overflow-hidden border border-[#C8D4C8]/60">
                <div
                  className="h-full rounded-full transition-all duration-500"
                  style={{ width: `${seg.pct}%`, backgroundColor: seg.color }}
                />
              </div>
            </div>
          ))}
        </div>
      </div>
    </section>
  );
}
