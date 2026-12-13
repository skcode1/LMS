import React, { useState, useEffect, useCallback, useMemo } from 'react';
import {
  Package,
  Truck,
  Activity,
  AlertTriangle,
  TrendingUp,
  Clock,
  RefreshCw,
  ArrowUpRight,
  MoreVertical,
  Navigation
} from "lucide-react";
import { api } from '../api/client';
import { useOptionalAuth } from '../context/AuthContext';
import { useStompSubscription } from '../hooks/useStompSubscription';

const EventItem = ({ type, desc, time, color }) => (
  <div className="relative pl-5 pb-4 last:pb-0 border-l border-[#C8D4C8] ml-1.5">
    <span className={`absolute -left-[5px] top-1.5 w-2 h-2 rounded-full ring-2 ring-[#F7FAF7] ${color.replace('text', 'bg')}`} />
    <div className="flex items-center justify-between gap-2">
      <span className="text-[11px] font-semibold text-[#43606E] uppercase tracking-wider">{type}</span>
      <span className="font-mono text-[11px] text-[#43606E] tabular-nums">{time}</span>
    </div>
    <p className="text-xs font-medium text-[#0C2A3A] mt-0.5 leading-relaxed">{desc}</p>
  </div>
);

const OperationsOverviewBento = ({ kpis }) => {
  const activeCount = Number(kpis.activeShipments) || 0;
  const skuCount = Number(kpis.totalInventorySkus) || 0;
  const deliveredCount = Number(kpis.deliveredOrders) || 0;
  const slaRiskCount = Number(kpis.slaRiskShipments) || 0;

  const slaDenominator = Math.max(1, activeCount + deliveredCount);
  const slaCompliancePct = kpis.slaRiskShipments === undefined && kpis.activeShipments === undefined
    ? 100
    : Math.max(0, Math.min(100, Math.round(((slaDenominator - slaRiskCount) / slaDenominator) * 100)));

  const lollipopHeights = [38, 62, 48, 82, 70, 92, 64, 78];
  const gaugeRadius = 36;
  const gaugeCirc = Math.PI * gaugeRadius;
  const gaugeOffset = gaugeCirc * (1 - slaCompliancePct / 100);

  return (
    <div className="bento-panel p-4 sm:p-5 flex flex-col justify-between h-full">
      <div className="flex items-center justify-between gap-3 pb-3">
        <div>
          <h2 className="text-sm font-semibold text-[#0C2A3A] tracking-tight">Operations Overview</h2>
          <p className="text-xs text-[#43606E] mt-0.5">Live telemetry, inventory sync, and SLA health</p>
        </div>
        <a
          href="/shipments"
          aria-label="Open fleet shipments"
          className="w-9 h-9 rounded-full border border-[#C8D4C8] bg-[#EDF2ED] hover:bg-[#0C2A3A] text-[#0C2A3A] hover:text-[#E2E9E2] inline-flex items-center justify-center transition-colors shrink-0"
        >
          <ArrowUpRight size={15} />
        </a>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 flex-1">
        {/* KPI 1: Active Shipments + Area Sparkline */}
        <div className="bento-subcard p-3.5 sm:p-4 flex flex-col justify-between gap-2.5">
          <div className="flex items-center justify-between gap-2">
            <span className="text-[11px] font-semibold text-[#43606E] uppercase tracking-wider">Active Shipments</span>
            <span className={`px-2.5 py-0.5 rounded-full text-[10px] font-semibold uppercase tracking-wide border ${
              activeCount > 50
                ? 'bg-rose-50 text-rose-700 border-rose-200'
                : 'bg-emerald-50 text-emerald-700 border-emerald-200'
            }`}>
              {activeCount > 50 ? 'High' : 'On track'}
            </span>
          </div>
          <div className="flex items-baseline justify-between gap-2">
            <p className="text-2xl font-bold text-[#0C2A3A] tabular-nums tracking-tight">
              {kpis.activeShipments ?? '--'}
            </p>
            <Truck size={15} className="text-[#43606E]" />
          </div>
          <svg viewBox="0 0 140 36" className="w-full h-9 overflow-visible" aria-hidden="true">
            <defs>
              <linearGradient id="harbourAreaGrad" x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stopColor="#0C2A3A" stopOpacity="0.28" />
                <stop offset="100%" stopColor="#0C2A3A" stopOpacity="0.02" />
              </linearGradient>
            </defs>
            <path
              d="M2,30 C20,28 32,18 48,20 C66,22 78,10 96,13 C112,15 124,6 138,8 L138,34 L2,34 Z"
              fill="url(#harbourAreaGrad)"
            />
            <path
              d="M2,30 C20,28 32,18 48,20 C66,22 78,10 96,13 C112,15 124,6 138,8"
              fill="none"
              stroke="#0C2A3A"
              strokeWidth="2"
              strokeLinecap="round"
            />
          </svg>
        </div>

        {/* KPI 2: Inventory Levels + Vertical Stem-and-Dot Lollipops */}
        <div className="bento-subcard p-3.5 sm:p-4 flex flex-col justify-between gap-2.5">
          <div className="flex items-center justify-between gap-2">
            <span className="text-[11px] font-semibold text-[#43606E] uppercase tracking-wider">Inventory Levels</span>
            <span className="px-2.5 py-0.5 rounded-full text-[10px] font-semibold uppercase tracking-wide border bg-[#0C2A3A]/10 text-[#0C2A3A] border-[#0C2A3A]/20">
              Stable
            </span>
          </div>
          <div className="flex items-baseline justify-between gap-2">
            <p className="text-2xl font-bold text-[#0C2A3A] tabular-nums tracking-tight">
              {kpis.totalInventorySkus ?? '--'}
            </p>
            <Package size={15} className="text-[#43606E]" />
          </div>
          <div className="h-9 flex items-end justify-between gap-1.5 pt-1" aria-hidden="true">
            {lollipopHeights.map((h, idx) => {
              const active = idx === 5 || (skuCount > 0 && idx === 3);
              return (
                <div key={idx} className="flex-1 flex flex-col items-center justify-end h-full">
                  <span className={`w-2 h-2 rounded-full ${active ? 'bg-[#0C2A3A]' : 'bg-[#C8D4C8]'}`} />
                  <span
                    className={`w-0.5 rounded-full ${active ? 'bg-[#0C2A3A]' : 'bg-[#C8D4C8]'}`}
                    style={{ height: `${Math.max(22, h * 0.65)}%` }}
                  />
                </div>
              );
            })}
          </div>
        </div>

        {/* KPI 3: Delivered Orders + Dotted Curve Sparkline */}
        <div className="bento-subcard p-3.5 sm:p-4 flex flex-col justify-between gap-2.5">
          <div className="flex items-center justify-between gap-2">
            <span className="text-[11px] font-semibold text-[#43606E] uppercase tracking-wider">Delivered Orders</span>
            <span className={`px-2.5 py-0.5 rounded-full text-[10px] font-semibold uppercase tracking-wide border ${
              deliveredCount > 0
                ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                : 'bg-amber-50 text-amber-700 border-amber-200'
            }`}>
              {deliveredCount > 0 ? 'Rising' : 'Awaiting'}
            </span>
          </div>
          <div className="flex items-baseline justify-between gap-2">
            <p className="text-2xl font-bold text-[#0C2A3A] tabular-nums tracking-tight">
              {kpis.deliveredOrders ?? '--'}
            </p>
            <Activity size={15} className="text-emerald-600" />
          </div>
          <svg viewBox="0 0 140 36" className="w-full h-9 overflow-visible" aria-hidden="true">
            <path
              d="M2,28 Q26,26 44,18 T86,16 T138,7"
              fill="none"
              stroke="#0C2A3A"
              strokeWidth="2.2"
              strokeDasharray="3 4"
              strokeLinecap="round"
            />
            <circle cx="138" cy="7" r="3" fill="#0C2A3A" />
          </svg>
        </div>

        {/* KPI 4: SLA Risk + Semi-Circular Radial Gauge */}
        <div className="bento-subcard p-3.5 sm:p-4 flex flex-col justify-between gap-2">
          <div className="flex items-center justify-between gap-2">
            <span className="text-[11px] font-semibold text-[#43606E] uppercase tracking-wider">SLA Risk</span>
            <span className={`px-2.5 py-0.5 rounded-full text-[10px] font-semibold uppercase tracking-wide border ${
              slaRiskCount > 0
                ? 'bg-rose-50 text-rose-700 border-rose-200'
                : 'bg-emerald-50 text-emerald-700 border-emerald-200'
            }`}>
              {slaRiskCount > 0 ? 'High' : 'Optimal'}
            </span>
          </div>

          <div className="flex items-center justify-between gap-3 pt-1">
            <div>
              <p className="text-2xl font-bold text-[#0C2A3A] tabular-nums tracking-tight">
                {kpis.slaRiskShipments ?? '--'}
              </p>
              <p className="text-[10px] font-semibold uppercase tracking-wider text-[#43606E] mt-0.5">
                All Routes
              </p>
            </div>
            <div className="relative w-24 h-14 flex items-end justify-center shrink-0">
              <svg viewBox="0 0 90 50" className="w-24 h-14 overflow-visible" aria-hidden="true">
                <path
                  d="M 9 44 A 36 36 0 0 1 81 44"
                  fill="none"
                  stroke="#C8D4C8"
                  strokeWidth="7"
                  strokeLinecap="round"
                />
                <path
                  d="M 9 44 A 36 36 0 0 1 81 44"
                  fill="none"
                  stroke="#0C2A3A"
                  strokeWidth="7"
                  strokeLinecap="round"
                  strokeDasharray={gaugeCirc}
                  strokeDashoffset={gaugeOffset}
                />
              </svg>
              <span className="absolute bottom-0 text-xs font-bold text-[#0C2A3A] tabular-nums">
                {slaCompliancePct}%
              </span>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};

const RouteSpotlightBento = ({ shipments, selectedShipmentId, onSelectShipment, etaResult }) => {
  const [statusFilter, setStatusFilter] = useState('ALL');

  const filteredList = useMemo(() => {
    if (statusFilter === 'ALL') return shipments;
    return shipments.filter((s) => s.status === statusFilter);
  }, [shipments, statusFilter]);

  const activeShipment = useMemo(() => {
    const selected = filteredList.find((s) => String(s.id) === String(selectedShipmentId));
    return selected || filteredList[0] || null;
  }, [filteredList, selectedShipmentId]);

  const progress = Math.max(0, Math.min(100, Number(activeShipment?.progress) || 0));

  return (
    <div className="bento-panel p-4 sm:p-5 flex flex-col justify-between gap-3.5 h-full">
      <div className="flex items-center justify-between gap-3">
        <div>
          <h2 className="text-sm font-semibold text-[#0C2A3A] tracking-tight">Route Spotlight</h2>
          <p className="text-xs text-[#43606E] mt-0.5">Active corridor status and dispatch telemetry</p>
        </div>
        <span className="px-3 py-1 rounded-full text-[11px] font-mono font-semibold bg-[#EDF2ED] text-[#0C2A3A] border border-[#C8D4C8] tabular-nums">
          {filteredList.length} Active
        </span>
      </div>

      <div className="relative rounded-2xl bg-[#EDF2ED]/75 border border-[#C8D4C8] enterprise-grid-bg p-3.5 sm:p-4 min-h-[195px] flex items-center justify-between gap-3 overflow-hidden">
        {activeShipment ? (
          <div className="w-full max-w-sm rounded-2xl bg-[#F7FAF7]/90 backdrop-blur-2xl border border-[#C8D4C8] p-4 shadow-[0_12px_28px_rgba(12,42,58,0.1)] space-y-3 z-10">
            <div className="flex items-center justify-between gap-2">
              <span className="font-mono text-xs font-bold text-[#0C2A3A]">{activeShipment.shipmentCode}</span>
              <span className={`px-2.5 py-0.5 rounded-full text-[10px] font-semibold uppercase tracking-wide border ${
                activeShipment.status === 'IN_TRANSIT'
                  ? 'bg-amber-50 text-amber-700 border-amber-200'
                  : 'bg-[#0C2A3A]/10 text-[#0C2A3A] border-[#0C2A3A]/20'
              }`}>
                {activeShipment.status}
              </span>
            </div>

            <div>
              <p className="text-xs font-medium text-[#43606E] flex items-center gap-1.5">
                <Navigation size={12} className="text-[#0C2A3A]" />
                {activeShipment.origin} → {activeShipment.destination}
              </p>
              <p className="text-xl font-bold text-[#0C2A3A] tabular-nums mt-1">
                {etaResult && String(etaResult.shipmentId) === String(activeShipment.id)
                  ? `${etaResult.baseTimeHours.toFixed(1)}h ETA`
                  : `${progress}% Complete`}
              </p>
            </div>

            <a
              href="/shipments"
              className="w-full h-9 rounded-full bg-[#0C2A3A] hover:bg-[#16445C] text-[#E2E9E2] text-xs font-semibold inline-flex items-center justify-center gap-1.5 transition-colors"
            >
              Inspect Route Telemetry
              <ArrowUpRight size={13} />
            </a>
          </div>
        ) : (
          <div className="w-full max-w-sm rounded-2xl bg-[#F7FAF7]/90 backdrop-blur-2xl border border-dashed border-[#C8D4C8] p-5 text-center z-10">
            <p className="text-xs font-semibold text-[#0C2A3A]">No corridors match this filter</p>
            <p className="text-[11px] text-[#43606E] mt-1">Switch filter pills or create a dispatch.</p>
          </div>
        )}

        <div className="flex flex-col gap-1.5 z-10 shrink-0" role="group" aria-label="Spotlight status filters">
          {[
            { id: 'ALL', label: 'All' },
            { id: 'IN_TRANSIT', label: 'In Transit' },
            { id: 'PENDING', label: 'Pending' },
          ].map((pill) => (
            <button
              key={pill.id}
              type="button"
              onClick={() => {
                setStatusFilter(pill.id);
                const list = pill.id === 'ALL' ? shipments : shipments.filter((s) => s.status === pill.id);
                if (list.length > 0) onSelectShipment(String(list[0].id));
              }}
              className={`px-3 py-1.5 rounded-full text-[11px] font-semibold transition-all border ${
                statusFilter === pill.id
                  ? 'bg-[#0C2A3A] text-[#E2E9E2] border-[#0C2A3A] shadow-xs'
                  : 'bg-[#F7FAF7]/85 text-[#43606E] border-[#C8D4C8] hover:text-[#0C2A3A]'
              }`}
            >
              {pill.label}
            </button>
          ))}
        </div>
      </div>

      {/* Active Shipment Progress Strip */}
      <div className="bento-subcard p-3.5 sm:p-4 flex items-center justify-between gap-3">
        <div className="flex items-center gap-3 min-w-0">
          <div className="w-8 h-8 rounded-full bg-[#0C2A3A] text-[#E2E9E2] flex items-center justify-center text-[11px] font-bold shrink-0">
            {activeShipment?.shipmentCode ? activeShipment.shipmentCode.slice(0, 2) : 'VL'}
          </div>
          <div className="min-w-0">
            <p className="text-xs font-semibold text-[#0C2A3A] truncate">
              {activeShipment ? `${activeShipment.shipmentCode} — ${activeShipment.origin} → ${activeShipment.destination}` : 'Awaiting Active Dispatch'}
            </p>
            <div className="flex items-center gap-2 mt-1">
              <div className="w-28 sm:w-36 h-1.5 rounded-full bg-[#C8D4C8] overflow-hidden">
                <div className="h-full bg-[#0C2A3A] rounded-full transition-all" style={{ width: `${progress}%` }} />
              </div>
              <span className="font-mono text-[11px] font-semibold text-[#43606E] tabular-nums">{progress}%</span>
            </div>
          </div>
        </div>
        <a
          href="/shipments"
          aria-label="Manage active shipment"
          className="p-1.5 rounded-full text-[#43606E] hover:text-[#0C2A3A] hover:bg-[#E2E9E2] transition-colors shrink-0"
        >
          <MoreVertical size={15} />
        </a>
      </div>
    </div>
  );
};

const MixDonutBento = ({ kpis }) => {
  const skus = Number(kpis.totalInventorySkus) || 0;
  const active = Number(kpis.activeShipments) || 0;
  const delivered = Number(kpis.deliveredOrders) || 0;
  const total = skus + active + delivered;

  const segments = [
    { label: 'Inventory SKUs', count: skus, pct: total > 0 ? Math.round((skus / total) * 100) : 0, color: '#0C2A3A', radius: 54 },
    { label: 'Delivered Orders', count: delivered, pct: total > 0 ? Math.round((delivered / total) * 100) : 0, color: '#16445C', radius: 41 },
    { label: 'Active Shipments', count: active, pct: total > 0 ? Math.round((active / total) * 100) : 0, color: '#43606E', radius: 28 },
  ];

  return (
    <div className="bento-panel p-4 sm:p-5 flex flex-col justify-between h-full">
      <div className="pb-3 border-b border-[#DCE5DC]">
        <h3 className="text-sm font-semibold text-[#0C2A3A]">Inventory & Fleet Mix</h3>
        <p className="text-xs text-[#43606E] mt-0.5">Proportional allocation across catalog and fulfillment</p>
      </div>

      <div className="pt-4 flex flex-col sm:flex-row items-center justify-between gap-4 flex-1">
        <div className="relative w-36 h-36 flex items-center justify-center shrink-0">
          <svg viewBox="0 0 130 130" className="w-36 h-36 -rotate-90" aria-hidden="true">
            {segments.map((seg) => {
              const circ = 2 * Math.PI * seg.radius;
              const dashOffset = circ * (1 - Math.max(seg.pct, total > 0 ? 6 : 0) / 100);
              return (
                <React.Fragment key={seg.label}>
                  <circle
                    cx="65"
                    cy="65"
                    r={seg.radius}
                    fill="none"
                    stroke="#C8D4C8"
                    strokeOpacity="0.45"
                    strokeWidth="8"
                  />
                  <circle
                    cx="65"
                    cy="65"
                    r={seg.radius}
                    fill="none"
                    stroke={seg.color}
                    strokeWidth="8"
                    strokeLinecap="round"
                    strokeDasharray={circ}
                    strokeDashoffset={dashOffset}
                  />
                </React.Fragment>
              );
            })}
          </svg>
          <div className="absolute inset-0 flex flex-col items-center justify-center text-center">
            <span className="text-lg font-bold text-[#0C2A3A] tabular-nums">{total}</span>
            <span className="text-[9px] font-semibold uppercase tracking-wider text-[#43606E]">Units</span>
          </div>
        </div>

        <div className="flex-1 w-full space-y-2.5">
          {segments.map((seg) => (
            <div key={seg.label} className="bento-subcard p-3.5 sm:p-4 flex items-center justify-between gap-3">
              <div className="flex items-center gap-2.5">
                <span className="w-2.5 h-2.5 rounded-full shrink-0" style={{ backgroundColor: seg.color }} />
                <span className="text-xs font-medium text-[#43606E]">{seg.label}</span>
              </div>
              <div className="flex items-center gap-2">
                <span className="font-mono text-xs text-[#43606E] tabular-nums">{seg.count}</span>
                <span className="text-xs font-bold text-[#0C2A3A] tabular-nums">{seg.pct}%</span>
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};

const CorridorThroughputBento = ({ shipments, selectedShipmentId }) => {
  const [metricView, setMetricView] = useState('progress');

  const bars = useMemo(() => {
    const source = shipments.slice(0, 7);
    if (source.length === 0) return [];
    return source.map((s) => {
      const val = metricView === 'progress'
        ? Math.max(8, Number(s.progress) || 0)
        : Math.max(15, ((s.origin?.length || 5) + (s.destination?.length || 5)) * 6);
      return {
        id: String(s.id),
        code: s.shipmentCode,
        value: val,
        label: metricView === 'progress' ? `${Number(s.progress) || 0}%` : `${val}u`,
      };
    });
  }, [shipments, metricView]);

  const maxVal = useMemo(() => Math.max(100, ...bars.map((b) => b.value)), [bars]);

  return (
    <div className="bento-panel p-4 sm:p-5 flex flex-col justify-between h-full">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 border-b border-[#DCE5DC]">
        <div>
          <h3 className="text-sm font-semibold text-[#0C2A3A]">Corridor Throughput</h3>
          <p className="text-xs text-[#43606E] mt-0.5">Live completion balance across active dispatches</p>
        </div>
        <select
          aria-label="Throughput view selector"
          value={metricView}
          onChange={(e) => setMetricView(e.target.value)}
          className="h-8 px-3.5 rounded-full bg-[#EDF2ED] border border-[#C8D4C8] text-xs font-semibold text-[#0C2A3A] outline-none focus:border-[#0C2A3A]"
        >
          <option value="progress">Route Progress</option>
          <option value="load">Corridor Load</option>
        </select>
      </div>

      <div className="pt-4 flex-1 flex items-end">
        {bars.length > 0 ? (
          <div className="w-full h-44 bento-subcard p-3.5 sm:p-4 pt-7 flex items-end justify-around gap-3">
            {bars.map((bar) => {
              const isActive = bar.id === String(selectedShipmentId) || (!selectedShipmentId && bars[0]?.id === bar.id);
              const pctHeight = Math.max(16, Math.round((bar.value / maxVal) * 100));
              return (
                <div key={bar.id} className="flex-1 max-w-[54px] h-full flex flex-col items-center justify-end gap-2 relative">
                  {isActive && (
                    <span className="px-2 py-0.5 rounded-full bg-[#0C2A3A] text-[#E2E9E2] font-mono text-[10px] font-semibold tabular-nums shadow-xs whitespace-nowrap">
                      {bar.label}
                    </span>
                  )}
                  <div
                    className={`w-6 sm:w-8 rounded-full transition-all duration-300 ${
                      isActive ? 'bg-[#0C2A3A] shadow-sm' : 'bg-[#C8D4C8]'
                    }`}
                    style={{ height: `${pctHeight}%` }}
                  />
                  <span className="font-mono text-[10px] font-semibold text-[#43606E] truncate max-w-full">
                    {bar.code}
                  </span>
                </div>
              );
            })}
          </div>
        ) : (
          <div className="w-full h-44 bento-subcard enterprise-grid-bg flex items-center justify-center text-xs font-medium text-[#43606E]">
            Dispatch shipments to visualize corridor throughput bars
          </div>
        )}
      </div>
    </div>
  );
};

const EtaChart = ({
  result,
  shipments,
  selectedShipmentId,
  onSelectShipment,
  onRerun,
  etaLoading,
  etaError,
}) => {
  const bars = result
    ? [
        { label: 'p50 (Median)', tag: 'P50', value: result.p50Hours, color: 'bg-emerald-500 border-emerald-600' },
        { label: 'p85', tag: 'P85', value: result.p85Hours, color: 'bg-amber-500 border-amber-600' },
        { label: 'p95 (SLA Window)', tag: 'P95', value: result.p95Hours, color: 'bg-rose-500 border-rose-600' },
      ]
    : [];
  const max = result ? Math.max(result.p50Hours, result.p85Hours, result.p95Hours) : 0;

  return (
    <div className="bento-panel p-4 sm:p-5 flex flex-col h-full">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 border-b border-[#DCE5DC]">
        <div>
          <div className="flex items-center gap-2">
            <TrendingUp size={17} className="text-[#0C2A3A]" />
            <h3 className="text-sm font-semibold text-[#0C2A3A]">
              Monte Carlo ETA Simulation
            </h3>
          </div>
          <p className="text-xs text-[#43606E] mt-0.5">
            Percentile transit window projections across live shipment corridors
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="hidden md:flex items-center gap-1.5 mr-1">
            <span className="px-2.5 py-0.5 rounded-full text-[10px] font-mono font-semibold bg-emerald-50 text-emerald-700 border border-emerald-200">P50</span>
            <span className="px-2.5 py-0.5 rounded-full text-[10px] font-mono font-semibold bg-amber-50 text-amber-700 border border-amber-200">P85</span>
            <span className="px-2.5 py-0.5 rounded-full text-[10px] font-mono font-semibold bg-rose-50 text-rose-700 border border-rose-200">P95</span>
          </div>
          {shipments.length > 0 && (
            <div className="flex items-center gap-2">
              <select
                aria-label="Active shipment for ETA simulation"
                value={selectedShipmentId}
                onChange={(e) => onSelectShipment(e.target.value)}
                className="h-9 bg-[#EDF2ED] border border-[#C8D4C8] rounded-full px-3.5 text-xs font-medium text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20"
              >
                {shipments.map((s) => (
                  <option key={s.id} value={String(s.id)}>
                    {s.shipmentCode} — {s.origin} → {s.destination} ({s.progress ?? 0}%)
                  </option>
                ))}
              </select>
              <button
                type="button"
                onClick={onRerun}
                disabled={etaLoading}
                title="Re-run simulation"
                className="h-9 w-9 inline-flex items-center justify-center rounded-full border border-[#C8D4C8] bg-[#EDF2ED] hover:bg-[#E2E9E2] text-[#0C2A3A] transition-colors disabled:opacity-50"
              >
                <RefreshCw size={14} className={etaLoading ? 'animate-spin' : ''} />
              </button>
            </div>
          )}
        </div>
      </div>

      <div className="pt-4 flex-1 flex flex-col justify-between">
        {shipments.length === 0 ? (
          <div className="h-64 w-full enterprise-grid-bg bento-subcard flex flex-col items-center justify-center text-center px-6">
            <div className="w-11 h-11 rounded-2xl bg-[#0C2A3A] flex items-center justify-center text-[#E2E9E2] mb-3 shadow-xs">
              <Truck size={20} />
            </div>
            <p className="text-sm font-semibold text-[#0C2A3A]">No active shipments available for ETA simulation</p>
            <p className="text-xs text-[#43606E] mt-1 max-w-sm">
              Dispatch a PENDING or IN_TRANSIT shipment to view live percentile ETAs.
            </p>
            <a
              href="/shipments"
              className="mt-4 inline-flex items-center gap-1.5 px-4 h-9 rounded-full bg-[#0C2A3A] hover:bg-[#16445C] text-xs font-semibold text-[#F7FAF7] transition-colors"
            >
              Inspect Shipments
              <ArrowUpRight size={13} />
            </a>
          </div>
        ) : etaError ? (
          <div className="h-64 w-full bg-rose-50/80 rounded-2xl flex flex-col items-center justify-center text-center px-6 border border-rose-200">
            <AlertTriangle size={22} className="text-rose-500 mb-2" />
            <p className="text-xs font-semibold text-rose-700">{etaError}</p>
          </div>
        ) : !result ? (
          <div className="h-64 w-full bento-subcard flex items-center justify-center text-xs font-medium text-[#43606E]">
            Calculating live route ETA...
          </div>
        ) : (
          <>
            {result.fallback && (
              <div className="mb-3 px-3.5 py-2 bg-amber-50 border border-amber-200 rounded-2xl text-xs font-medium text-amber-800 flex items-center gap-2">
                <AlertTriangle size={14} className="text-amber-600 shrink-0" />
                <span>{result.warning || 'Estimated route metrics used (OSRM unavailable).'}</span>
              </div>
            )}
            <div className="h-52 w-full bento-subcard flex items-end justify-around p-3.5 sm:p-4 pt-6 relative overflow-hidden">
              {bars.map((b, i) => (
                <div key={i} className="w-20 sm:w-24 flex flex-col items-center h-full justify-end gap-2">
                  <span className="px-2.5 py-0.5 rounded-full bg-[#0C2A3A] text-[#E2E9E2] font-mono text-[11px] font-semibold tabular-nums shadow-xs">
                    {b.value.toFixed(1)}h
                  </span>
                  <div
                    className={`w-12 sm:w-14 rounded-full border-2 transition-all ${b.color}`}
                    style={{ height: `${max > 0 ? Math.max(12, (b.value / max) * 74) : 0}%` }}
                  />
                </div>
              ))}
            </div>
            <div className="mt-3 flex justify-around text-[11px] font-semibold text-[#43606E] uppercase tracking-wider">
              {bars.map((b) => <span key={b.label}>{b.label}</span>)}
            </div>
            <div className="mt-3 p-3.5 sm:p-4 bento-subcard flex flex-col sm:flex-row sm:items-center justify-between gap-2">
              <div>
                <p className="text-xs text-[#43606E] font-semibold uppercase tracking-wider">
                  Base ETA {result.shipmentCode ? `(${result.shipmentCode})` : ''}
                </p>
                <p className="text-base font-bold text-[#0C2A3A] tabular-nums mt-0.5">
                  {result.baseTimeHours.toFixed(2)} hours
                </p>
              </div>
              <div className="sm:text-right">
                {result.routingSource && (
                  <span className="inline-block px-2.5 py-0.5 rounded-full text-[10px] font-mono font-semibold uppercase bg-[#0C2A3A]/10 text-[#0C2A3A] border border-[#0C2A3A]/20">
                    {result.routingSource}{result.fallback ? ' (Est.)' : ''}
                  </span>
                )}
                <p className="font-mono text-[11px] text-[#43606E] tabular-nums mt-1">
                  Remaining: {result.distanceKm?.toFixed(1)} km @ {result.averageSpeedKmh?.toFixed(1)} km/h | Simulations: {result.simulations} | Seed: {result.seed}
                </p>
              </div>
            </div>
          </>
        )}
      </div>
    </div>
  );
};

const Dashboard = () => {
  const { user } = useOptionalAuth();
  const isCustomer = user?.role === 'CUSTOMER';
  const orgId = user?.organizationId || 'DEFAULT';
  const telemetryTopic = `/topic/org/${orgId}/telemetry`;
  const [kpis, setKpis] = useState({});
  const [events, setEvents] = useState([]);
  const [activeShipments, setActiveShipments] = useState([]);
  const [selectedShipmentId, setSelectedShipmentId] = useState('');
  const [etaResult, setEtaResult] = useState(null);
  const [etaLoading, setEtaLoading] = useState(false);
  const [etaError, setEtaError] = useState(null);
  const [loading, setLoading] = useState(true);

  const handleTelemetryEvent = useCallback((event) => {
    if (!event || typeof event !== 'object') return;
    setEvents((prev) => [event, ...prev].slice(0, 50));
  }, []);

  const { status: wsStatus } = useStompSubscription(
    isCustomer ? null : telemetryTopic,
    handleTelemetryEvent,
    { enabled: !isCustomer }
  );

  const runShipmentSimulation = useCallback(async (shipmentId) => {
    if (!shipmentId) {
      setEtaResult(null);
      setEtaError(null);
      return;
    }
    setEtaLoading(true);
    setEtaError(null);
    try {
      const res = await api.get(`/api/shipments/${shipmentId}/eta`);
      setEtaResult(res);
    } catch (err) {
      setEtaError(err?.message || 'Failed to compute shipment ETA');
      setEtaResult(null);
    } finally {
      setEtaLoading(false);
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
    const load = async () => {
      try {
        const [k, e, s] = await Promise.all([
          isCustomer ? Promise.resolve(null) : api.get('/api/dashboard/kpis'),
          isCustomer ? Promise.resolve([]) : api.get('/api/dashboard/events'),
          api.get('/api/shipments', { params: { page: 0, size: 20, sort: 'createdAt', dir: 'desc' } }),
        ]);
        if (cancelled) return;
        const allShipments = s?.content || [];
        if (isCustomer) {
          let customerOrders = [];
          try {
            const ordResp = await api.get('/api/orders', { params: { page: 0, size: 100 } });
            customerOrders = ordResp?.content || [];
          } catch {
            customerOrders = [];
          }
          if (cancelled) return;
          setKpis({
            activeShipments: allShipments.filter((i) => i.status === 'PENDING' || i.status === 'IN_TRANSIT').length,
            deliveredShipments: allShipments.filter((i) => i.status === 'DELIVERED').length,
            totalOrders: customerOrders.length,
            deliveredOrders: customerOrders.filter((o) => o.status === 'DELIVERED').length,
            totalInventorySkus: 0,
            slaRiskShipments: 0,
          });
        } else {
          setKpis(k || {});
        }
        setEvents(e || []);
        const list = allShipments.filter(
          (item) => item.status === 'PENDING' || item.status === 'IN_TRANSIT'
        );
        setActiveShipments(list);
        if (list.length > 0) {
          const initialId = String(list[0].id);
          setSelectedShipmentId(initialId);
          runShipmentSimulation(initialId);
        } else {
          setSelectedShipmentId('');
          setEtaResult(null);
        }
      } catch (err) {
        console.error('Failed to load dashboard', err);
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    };
    load();
    return () => {
      cancelled = true;
    };
  }, [isCustomer, runShipmentSimulation]);

  const handleSelectShipment = useCallback((nextId) => {
    setSelectedShipmentId(nextId);
    runShipmentSimulation(nextId);
  }, [runShipmentSimulation]);

  if (loading) {
    return (
      <div className="bento-panel p-4 sm:p-5 py-10 text-center text-xs font-semibold uppercase tracking-wider text-[#43606E]">
        Loading workspace metrics...
      </div>
    );
  }

  return (
    <div className="w-full space-y-3">
      <div className="grid grid-cols-1 xl:grid-cols-12 gap-3">
        <div className="xl:col-span-6">
          <OperationsOverviewBento kpis={kpis} />
        </div>
        <div className="xl:col-span-6">
          <RouteSpotlightBento
            shipments={activeShipments}
            selectedShipmentId={selectedShipmentId}
            onSelectShipment={handleSelectShipment}
            etaResult={etaResult}
          />
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-3">
        <div className="lg:col-span-8">
          <EtaChart
            result={etaResult}
            shipments={activeShipments}
            selectedShipmentId={selectedShipmentId}
            onSelectShipment={handleSelectShipment}
            onRerun={() => runShipmentSimulation(selectedShipmentId)}
            etaLoading={etaLoading}
            etaError={etaError}
          />
        </div>
        <div className="lg:col-span-4 bento-panel p-4 sm:p-5 flex flex-col">
          <div className="flex items-center justify-between pb-3 border-b border-[#DCE5DC]">
            <div className="flex items-center gap-2">
              <Clock size={16} className="text-[#43606E]" />
              <h3 className="text-sm font-semibold text-[#0C2A3A]">
                Live Event Stream
              </h3>
            </div>
            <span className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[11px] font-semibold uppercase tracking-wide border ${
              wsStatus === 'connected'
                ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                : wsStatus === 'reconnecting' || wsStatus === 'connecting'
                  ? 'bg-amber-50 text-amber-700 border-amber-200'
                  : 'bg-[#EDF2ED] text-[#43606E] border-[#C8D4C8]'
            }`}>
              {wsStatus === 'connected' && (
                <span className="w-1.5 h-1.5 rounded-full bg-emerald-500 animate-pulse" />
              )}
              {wsStatus === 'connected' ? 'LIVE' : wsStatus === 'reconnecting' || wsStatus === 'connecting' ? 'SYNCING' : 'OFFLINE'}
            </span>
          </div>
          <div className="pt-3 flex-1 overflow-y-auto max-h-80">
            {events.length > 0 ? (
              events.map((e, i) => {
                const colorMap = {
                  TELEMETRY_RECV: 'text-emerald-500',
                  ETA_RECALC: 'text-amber-500',
                  AUTH_SESSION: 'text-[#43606E]',
                  INVENTORY_UPDATE: 'text-[#0C2A3A]',
                  ROUTE_VARIANCE: 'text-[#16445C]',
                  SLA_BREACH: 'text-rose-500'
                };
                return (
                  <EventItem
                    key={i}
                    type={e.type || 'EVENT'}
                    desc={e.description || '-'}
                    time={e.timestamp ? new Date(e.timestamp).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : 'now'}
                    color={colorMap[e.type] || 'text-[#43606E]'}
                  />
                );
              })
            ) : (
              <div className="p-3.5 sm:p-4 py-8 text-center bento-subcard border-dashed">
                <p className="text-xs font-medium text-[#43606E]">No recent telemetry events</p>
                <p className="font-mono text-[11px] text-[#43606E] mt-1">Awaiting {telemetryTopic} frames</p>
              </div>
            )}
          </div>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-3">
        <div className="lg:col-span-5">
          <MixDonutBento kpis={kpis} />
        </div>
        <div className="lg:col-span-7">
          <CorridorThroughputBento
            shipments={activeShipments}
            selectedShipmentId={selectedShipmentId}
          />
        </div>
      </div>
    </div>
  );
};

export default Dashboard;
