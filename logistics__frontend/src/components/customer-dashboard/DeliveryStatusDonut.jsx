import React from 'react';

export default function DeliveryStatusDonut({ statusBreakdown }) {
  const total = Number(statusBreakdown?.total ?? 0);
  const deliveredCount = Number(statusBreakdown?.deliveredCount ?? 0);
  const deliveredPct = Number(statusBreakdown?.deliveredPct ?? 0);
  const inProgressCount = Number(statusBreakdown?.inProgressCount ?? 0);
  const inProgressPct = Number(statusBreakdown?.inProgressPct ?? 0);
  const cancelledOrRtoCount = Number(statusBreakdown?.cancelledOrRtoCount ?? 0);
  const cancelledOrRtoPct = Number(statusBreakdown?.cancelledOrRtoPct ?? 0);

  const radius = 52;
  const circumference = 2 * Math.PI * radius;

  const segments =
    total > 0
      ? [
          {
            key: 'delivered',
            label: 'Delivered',
            count: deliveredCount,
            pct: deliveredPct,
            color: '#0C2A3A',
            fraction: deliveredCount / total,
          },
          {
            key: 'inProgress',
            label: 'In Progress',
            count: inProgressCount,
            pct: inProgressPct,
            color: '#7C988A',
            fraction: inProgressCount / total,
          },
          {
            key: 'cancelledOrRto',
            label: 'Cancelled / RTO',
            count: cancelledOrRtoCount,
            pct: cancelledOrRtoPct,
            color: '#C8D4C8',
            fraction: cancelledOrRtoCount / total,
          },
        ]
      : [
          {
            key: 'delivered',
            label: 'Delivered',
            count: 0,
            pct: 0,
            color: '#0C2A3A',
            fraction: 0,
          },
          {
            key: 'inProgress',
            label: 'In Progress',
            count: 0,
            pct: 0,
            color: '#7C988A',
            fraction: 0,
          },
          {
            key: 'cancelledOrRto',
            label: 'Cancelled / RTO',
            count: 0,
            pct: 0,
            color: '#C8D4C8',
            fraction: 0,
          },
        ];

  let offset = 0;

  return (
    <div className="bg-[#F7FAF7] border border-[#C8D4C8] rounded-2xl p-5 flex flex-col justify-between h-full shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
      <div className="flex items-start justify-between gap-2 mb-4">
        <div>
          <h2 className="text-sm font-semibold text-[#0C2A3A]">Orders by Delivery Status</h2>
          <p className="text-xs text-[#43606E] mt-0.5">Live lifecycle distribution</p>
        </div>
        <span className="px-2 py-0.5 rounded-md text-[11px] font-mono bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A] tabular-nums">
          {total} Total
        </span>
      </div>

      <div className="flex flex-col sm:flex-row items-center gap-6 my-auto">
        <div className="relative w-36 h-36 shrink-0 flex items-center justify-center">
          <svg
            viewBox="0 0 140 140"
            className="w-full h-full -rotate-90"
            role="img"
            aria-label="Orders by delivery status ring chart"
          >
            <circle
              cx="70"
              cy="70"
              r={radius}
              fill="none"
              stroke="#EDF2ED"
              strokeWidth="16"
            />
            {total > 0 &&
              segments.map((seg) => {
                if (seg.fraction <= 0) return null;
                const segLength = seg.fraction * circumference;
                const dashArray = `${segLength} ${circumference}`;
                const dashOffset = -offset;
                offset += segLength;
                return (
                  <circle
                    key={seg.key}
                    cx="70"
                    cy="70"
                    r={radius}
                    fill="none"
                    stroke={seg.color}
                    strokeWidth="16"
                    strokeDasharray={dashArray}
                    strokeDashoffset={dashOffset}
                    strokeLinecap="butt"
                  />
                );
              })}
          </svg>
          <div className="absolute inset-0 flex flex-col items-center justify-center pointer-events-none">
            <span className="text-2xl font-bold text-[#0C2A3A] tabular-nums leading-none">
              {total}
            </span>
            <span className="text-[10px] font-semibold uppercase tracking-wider text-[#43606E] mt-1">
              Orders
            </span>
          </div>
        </div>

        <div className="w-full space-y-2.5">
          {segments.map((seg) => (
            <div
              key={seg.key}
              className="flex items-center justify-between gap-3 px-3 py-2 rounded-xl bg-[#EDF2ED]/70 border border-[#C8D4C8]/80"
            >
              <div className="flex items-center gap-2 min-w-0">
                <span
                  className="w-2.5 h-2.5 rounded-full shrink-0"
                  style={{ backgroundColor: seg.color }}
                />
                <span className="text-xs font-medium text-[#0C2A3A] truncate">{seg.label}</span>
              </div>
              <div className="flex items-center gap-2 shrink-0 tabular-nums">
                <span className="text-xs font-bold text-[#0C2A3A]">{seg.count}</span>
                <span className="text-[11px] font-mono text-[#43606E] w-12 text-right">
                  {seg.pct.toFixed(1)}%
                </span>
              </div>
            </div>
          ))}
          {total === 0 && (
            <p className="text-[11px] text-[#43606E] pt-1">
              No order history in this window yet.
            </p>
          )}
        </div>
      </div>
    </div>
  );
}
