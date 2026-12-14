import React, { useState } from 'react';

export default function PlacedVsDeliveredTrend({ monthlyActivity }) {
  const points = Array.isArray(monthlyActivity) ? monthlyActivity : [];
  const [hoveredIdx, setHoveredIdx] = useState(null);

  const hasData = points.some(
    (p) => Number(p.orderCount ?? 0) > 0 || Number(p.deliveredCount ?? 0) > 0
  );
  const maxVal = Math.max(
    1,
    ...points.map((p) => Math.max(Number(p.orderCount ?? 0), Number(p.deliveredCount ?? 0)))
  );

  const w = 420;
  const h = 165;
  const padL = 28;
  const padR = 16;
  const padT = 16;
  const padB = 26;
  const plotW = w - padL - padR;
  const plotH = h - padT - padB;

  const getX = (idx) => {
    if (points.length <= 1) return padL + plotW / 2;
    return padL + (idx / (points.length - 1)) * plotW;
  };
  const getY = (val) => padT + plotH - (Number(val ?? 0) / maxVal) * plotH;

  const placedCoords = points.map((p, i) => ({ x: getX(i), y: getY(p.orderCount), p }));
  const delivCoords = points.map((p, i) => ({ x: getX(i), y: getY(p.deliveredCount), p }));

  const placedPath = placedCoords
    .map((c, idx) => `${idx === 0 ? 'M' : 'L'} ${c.x.toFixed(1)} ${c.y.toFixed(1)}`)
    .join(' ');
  const delivPath = delivCoords
    .map((c, idx) => `${idx === 0 ? 'M' : 'L'} ${c.x.toFixed(1)} ${c.y.toFixed(1)}`)
    .join(' ');
  const delivAreaPath =
    delivCoords.length > 0
      ? `${delivPath} L ${delivCoords[delivCoords.length - 1].x.toFixed(1)} ${(
          padT + plotH
        ).toFixed(1)} L ${delivCoords[0].x.toFixed(1)} ${(padT + plotH).toFixed(1)} Z`
      : '';

  const active = hoveredIdx !== null && points[hoveredIdx] ? points[hoveredIdx] : null;

  return (
    <div className="bg-[#F7FAF7] border border-[#C8D4C8] rounded-2xl p-5 flex flex-col justify-between h-full shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
      <div className="flex flex-wrap items-start justify-between gap-2 mb-2">
        <div>
          <h2 className="text-sm font-semibold text-[#0C2A3A]">Placed vs. Delivered Trend</h2>
          <p className="text-xs text-[#43606E] mt-0.5">Monthly placement vs completed receipt</p>
        </div>
        {active && (
          <span className="px-2 py-0.5 rounded bg-[#0C2A3A] text-[#F7FAF7] text-[10px] font-mono tabular-nums">
            {active.monthLabel}: {active.orderCount} / {active.deliveredCount}
          </span>
        )}
      </div>

      <div className="relative w-full">
        <svg
          viewBox={`0 0 ${w} ${h}`}
          className="w-full h-40 overflow-visible"
          role="img"
          aria-label="Placed versus delivered orders trend chart"
        >
          {[0, Math.ceil(maxVal / 2), maxVal].map((tick, idx) => {
            const y = getY(tick);
            return (
              <g key={`${tick}-${idx}`}>
                <line x1={padL} y1={y} x2={w - padR} y2={y} stroke="#EDF2ED" strokeWidth="1" />
                <text
                  x={padL - 5}
                  y={y + 3}
                  textAnchor="end"
                  className="fill-[#43606E] text-[9px] font-mono tabular-nums"
                >
                  {tick}
                </text>
              </g>
            );
          })}

          {hasData && delivAreaPath && (
            <path d={delivAreaPath} fill="#8FA89B" fillOpacity="0.22" />
          )}
          {hasData && delivPath && (
            <path
              d={delivPath}
              fill="none"
              stroke="#7C988A"
              strokeWidth="2"
              strokeLinejoin="round"
            />
          )}
          {hasData && placedPath && (
            <path
              d={placedPath}
              fill="none"
              stroke="#0C2A3A"
              strokeWidth="2.2"
              strokeLinejoin="round"
            />
          )}

          {points.map((pt, idx) => {
            const cx = getX(idx);
            const py = getY(pt.orderCount);
            const dy = getY(pt.deliveredCount);
            return (
              <g
                key={pt.monthLabel}
                onMouseEnter={() => setHoveredIdx(idx)}
                onMouseLeave={() => setHoveredIdx(null)}
                className="cursor-pointer"
              >
                {hasData && (
                  <>
                    <circle cx={cx} cy={py} r="3.5" fill="#0C2A3A" />
                    <circle cx={cx} cy={dy} r="3" fill="#7C988A" />
                    <text
                      x={cx}
                      y={py - 7}
                      textAnchor="middle"
                      className="fill-[#0C2A3A] text-[9px] font-mono tabular-nums"
                    >
                      {pt.orderCount}
                    </text>
                  </>
                )}
                <text
                  x={cx}
                  y={h - 6}
                  textAnchor="middle"
                  className="fill-[#43606E] text-[10px] font-mono"
                >
                  {pt.monthLabel}
                </text>
              </g>
            );
          })}
        </svg>

        {!hasData && (
          <div className="absolute inset-0 flex items-center justify-center pointer-events-none">
            <span className="px-3 py-1 rounded-lg bg-[#EDF2ED] border border-[#C8D4C8] text-xs text-[#43606E]">
              Awaiting trend observations
            </span>
          </div>
        )}
      </div>

      <div className="flex items-center justify-end gap-4 pt-2 border-t border-[#EDF2ED] text-[11px] text-[#43606E]">
        <span className="inline-flex items-center gap-1.5">
          <span className="w-2.5 h-0.5 bg-[#0C2A3A]" /> Placed
        </span>
        <span className="inline-flex items-center gap-1.5">
          <span className="w-2.5 h-2 rounded-xs bg-[#8FA89B]/50 border border-[#7C988A]" /> Delivered
        </span>
      </div>
    </div>
  );
}
