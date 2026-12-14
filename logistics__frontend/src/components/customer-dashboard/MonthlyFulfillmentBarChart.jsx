import React, { useState } from 'react';

export default function MonthlyFulfillmentBarChart({ monthlyActivity }) {
  const points = Array.isArray(monthlyActivity) ? monthlyActivity : [];
  const [hoveredIdx, setHoveredIdx] = useState(null);

  const maxOrders = Math.max(1, ...points.map((p) => Number(p.orderCount ?? 0)));
  const hasAnyOrders = points.some((p) => Number(p.orderCount ?? 0) > 0);
  const yTicks = [maxOrders, Math.ceil(maxOrders / 2), 0];

  const chartWidth = 480;
  const chartHeight = 190;
  const padLeft = 34;
  const padRight = 14;
  const padTop = 16;
  const padBottom = 28;
  const plotW = chartWidth - padLeft - padRight;
  const plotH = chartHeight - padTop - padBottom;
  const slotW = points.length > 0 ? plotW / points.length : plotW;
  const barW = Math.min(34, slotW * 0.52);

  const activePoint = hoveredIdx !== null && points[hoveredIdx] ? points[hoveredIdx] : null;

  return (
    <div className="bg-[#F7FAF7] border border-[#C8D4C8] rounded-2xl p-5 flex flex-col justify-between h-full shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
      <div className="flex flex-wrap items-start justify-between gap-2 mb-3">
        <div>
          <h2 className="text-sm font-semibold text-[#0C2A3A]">
            Monthly Order &amp; Fulfillment Accuracy
          </h2>
          <p className="text-xs text-[#43606E] mt-0.5">
            Six-month order volume and delivered completion ratio
          </p>
        </div>
        {activePoint ? (
          <div className="px-2.5 py-1 rounded-lg bg-[#0C2A3A] text-[#F7FAF7] text-[11px] font-mono tabular-nums">
            {activePoint.monthLabel}: {activePoint.orderCount} orders · {activePoint.deliveredCount}{' '}
            delivered ({Number(activePoint.fulfillmentRatePct ?? 0).toFixed(1)}%)
          </div>
        ) : (
          <span className="px-2 py-0.5 rounded-md text-[11px] font-mono bg-[#EDF2ED] border border-[#C8D4C8] text-[#43606E]">
            Hover bars for accuracy
          </span>
        )}
      </div>

      <div className="relative w-full">
        <svg
          viewBox={`0 0 ${chartWidth} ${chartHeight}`}
          className="w-full h-48 overflow-visible"
          role="img"
          aria-label="Monthly orders vertical bar chart"
        >
          {yTicks.map((tick, idx) => {
            const ratio = maxOrders > 0 ? tick / maxOrders : 0;
            const y = padTop + plotH - ratio * plotH;
            return (
              <g key={`${tick}-${idx}`}>
                <line
                  x1={padLeft}
                  y1={y}
                  x2={chartWidth - padRight}
                  y2={y}
                  stroke="#EDF2ED"
                  strokeWidth="1.2"
                />
                <text
                  x={padLeft - 6}
                  y={y + 3}
                  textAnchor="end"
                  className="fill-[#43606E] text-[10px] font-mono tabular-nums"
                >
                  {tick}
                </text>
              </g>
            );
          })}

          {points.map((point, idx) => {
            const count = Number(point.orderCount ?? 0);
            const deliv = Number(point.deliveredCount ?? 0);
            const barH = hasAnyOrders ? (count / maxOrders) * plotH : 0;
            const delivH = hasAnyOrders ? (deliv / maxOrders) * plotH : 0;
            const xCenter = padLeft + slotW * idx + slotW / 2;
            const x = xCenter - barW / 2;
            const y = padTop + plotH - barH;
            const yDeliv = padTop + plotH - delivH;
            const isHovered = hoveredIdx === idx;

            return (
              <g
                key={point.monthLabel}
                onMouseEnter={() => setHoveredIdx(idx)}
                onMouseLeave={() => setHoveredIdx(null)}
                onFocus={() => setHoveredIdx(idx)}
                onBlur={() => setHoveredIdx(null)}
                tabIndex={0}
                className="cursor-pointer outline-none"
              >
                <rect
                  x={x - 6}
                  y={padTop}
                  width={barW + 12}
                  height={plotH}
                  fill={isHovered ? 'rgba(12, 42, 58, 0.04)' : 'transparent'}
                  rx="6"
                />
                {barH > 0 && (
                  <rect
                    x={x}
                    y={y}
                    width={barW}
                    height={Math.max(3, barH)}
                    rx="5"
                    fill={isHovered ? '#16445C' : '#C8D4C8'}
                  />
                )}
                {delivH > 0 && (
                  <rect
                    x={x}
                    y={yDeliv}
                    width={barW}
                    height={Math.max(3, delivH)}
                    rx="5"
                    fill="#0C2A3A"
                  />
                )}
                <text
                  x={xCenter}
                  y={chartHeight - 8}
                  textAnchor="middle"
                  className="fill-[#43606E] text-[10px] font-mono"
                >
                  {point.monthLabel}
                </text>
              </g>
            );
          })}
        </svg>

        {!hasAnyOrders && (
          <div className="absolute inset-0 flex items-center justify-center pointer-events-none">
            <span className="px-3 py-1.5 rounded-lg bg-[#EDF2ED] border border-[#C8D4C8] text-xs text-[#43606E]">
              No monthly order activity recorded yet
            </span>
          </div>
        )}
      </div>

      <div className="flex items-center justify-end gap-4 pt-2 border-t border-[#EDF2ED] text-[11px] text-[#43606E]">
        <span className="inline-flex items-center gap-1.5">
          <span className="w-2.5 h-2.5 rounded-xs bg-[#C8D4C8]" /> Placed
        </span>
        <span className="inline-flex items-center gap-1.5">
          <span className="w-2.5 h-2.5 rounded-xs bg-[#0C2A3A]" /> Delivered
        </span>
      </div>
    </div>
  );
}
