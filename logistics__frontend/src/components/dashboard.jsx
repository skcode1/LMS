import React, { useState, useEffect, useCallback } from 'react';
import { Package, Truck, Activity, AlertTriangle, TrendingUp, Clock, RefreshCw, ArrowUpRight } from "lucide-react";
import { api } from '../api/client';
import { useStompSubscription } from '../hooks/useStompSubscription';

const StatCard = ({ title, value, trend, icon, subtitle }) => {
  const pillClass =
    trend === 'High'
      ? 'bg-rose-50 text-rose-700 border-rose-200'
      : 'bg-emerald-50 text-emerald-700 border-emerald-200';

  return (
    <div className="bg-[#F7FAF7] p-4 rounded-xl border border-[#C8D4C8] shadow-xs hover:border-[#9EB2A0] transition-colors flex flex-col justify-between gap-3">
      <div className="flex items-center justify-between gap-2">
        <span className="text-xs font-semibold text-[#43606E] uppercase tracking-wider">{title}</span>
        <div className="p-1.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg">{icon}</div>
      </div>
      <div>
        <p className="text-2xl font-bold text-[#0C2A3A] tabular-nums tracking-tight">{value}</p>
      </div>
      <div className="flex items-center justify-between gap-2 pt-2 border-t border-[#DCE5DC]">
        <p className="text-xs text-[#43606E] truncate">{subtitle}</p>
        <span className={`px-2 py-0.5 rounded-full text-[11px] font-semibold uppercase tracking-wide border shrink-0 ${pillClass}`}>
          {trend}
        </span>
      </div>
    </div>
  );
};

const EventItem = ({ type, desc, time, color }) => (
  <div className="relative pl-5 pb-4 last:pb-0 border-l border-[#C8D4C8] ml-1.5">
    <span className={`absolute -left-[5px] top-1.5 w-2 h-2 rounded-full ring-2 ring-[#F7FAF7] ${color.replace('text', 'bg')}`} />
    <div className="flex items-center justify-between gap-2">
      <span className="text-[11px] font-semibold text-[#43606E] uppercase tracking-wider">{type}</span>
      <span className="font-mono text-[11px] text-[#66808C] tabular-nums">{time}</span>
    </div>
    <p className="text-xs font-medium text-[#0C2A3A] mt-0.5 leading-relaxed">{desc}</p>
  </div>
);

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
    <div className="bg-[#F7FAF7] rounded-xl border border-[#C8D4C8] p-5 shadow-xs flex flex-col h-full">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-4 border-b border-[#DCE5DC]">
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
            <span className="px-2 py-0.5 rounded-full text-[10px] font-mono font-semibold bg-emerald-50 text-emerald-700 border border-emerald-200">P50</span>
            <span className="px-2 py-0.5 rounded-full text-[10px] font-mono font-semibold bg-amber-50 text-amber-700 border border-amber-200">P85</span>
            <span className="px-2 py-0.5 rounded-full text-[10px] font-mono font-semibold bg-rose-50 text-rose-700 border border-rose-200">P95</span>
          </div>
          {shipments.length > 0 && (
            <div className="flex items-center gap-2">
              <select
                aria-label="Active shipment for ETA simulation"
                value={selectedShipmentId}
                onChange={(e) => onSelectShipment(e.target.value)}
                className="h-9 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg px-3 text-xs font-medium text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20"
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
                className="h-9 w-9 inline-flex items-center justify-center rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] hover:bg-[#E2E9E2] text-[#0C2A3A] transition-colors disabled:opacity-50"
              >
                <RefreshCw size={14} className={etaLoading ? 'animate-spin' : ''} />
              </button>
            </div>
          )}
        </div>
      </div>

      <div className="pt-4 flex-1 flex flex-col justify-between">
        {shipments.length === 0 ? (
          <div className="h-64 w-full enterprise-grid-bg bg-[#EDF2ED]/70 border border-dashed border-[#B7C7B7] rounded-lg flex flex-col items-center justify-center text-center px-6">
            <div className="w-10 h-10 rounded-lg bg-[#0C2A3A] flex items-center justify-center text-[#E2E9E2] mb-3 shadow-xs">
              <Truck size={20} />
            </div>
            <p className="text-sm font-semibold text-[#0C2A3A]">No active shipments available for ETA simulation</p>
            <p className="text-xs text-[#43606E] mt-1 max-w-sm">
              Dispatch a PENDING or IN_TRANSIT shipment to view live percentile ETAs.
            </p>
            <a
              href="/shipments"
              className="mt-4 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-[#0C2A3A] bg-[#0C2A3A] hover:bg-[#16445C] text-xs font-medium text-[#F7FAF7] transition-colors"
            >
              Inspect Shipments
              <ArrowUpRight size={13} />
            </a>
          </div>
        ) : etaError ? (
          <div className="h-64 w-full bg-rose-50/70 rounded-lg flex flex-col items-center justify-center text-center px-6 border border-rose-200">
            <AlertTriangle size={22} className="text-rose-500 mb-2" />
            <p className="text-xs font-semibold text-rose-700">{etaError}</p>
          </div>
        ) : !result ? (
          <div className="h-64 w-full bg-[#EDF2ED] rounded-lg border border-[#C8D4C8] flex items-center justify-center text-xs font-medium text-[#43606E]">
            Calculating live route ETA...
          </div>
        ) : (
          <>
            {result.fallback && (
              <div className="mb-3 px-3 py-2 bg-amber-50 border border-amber-200 rounded-lg text-xs font-medium text-amber-800 flex items-center gap-2">
                <AlertTriangle size={14} className="text-amber-600 shrink-0" />
                <span>{result.warning || 'Estimated route metrics used (OSRM unavailable).'}</span>
              </div>
            )}
            <div className="h-56 w-full bg-[#EDF2ED]/90 border border-[#C8D4C8] rounded-lg flex items-end justify-around px-8 pt-6 pb-4 relative overflow-hidden">
              {bars.map((b, i) => (
                <div key={i} className="w-24 flex flex-col items-center h-full justify-end">
                  <span className="font-mono text-xs font-semibold text-[#0C2A3A] tabular-nums mb-1.5">
                    {b.value.toFixed(1)}h
                  </span>
                  <div
                    className={`w-full rounded-t-md border-t-2 transition-all ${b.color}`}
                    style={{ height: `${max > 0 ? Math.max(8, (b.value / max) * 78) : 0}%` }}
                  />
                </div>
              ))}
            </div>
            <div className="mt-3 flex justify-around text-[11px] font-semibold text-[#43606E] uppercase tracking-wider">
              {bars.map((b) => <span key={b.label}>{b.label}</span>)}
            </div>
            <div className="mt-4 p-3.5 bg-[#EDF2ED] rounded-lg border border-[#C8D4C8] flex flex-col sm:flex-row sm:items-center justify-between gap-2">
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
                  <span className="inline-block px-2 py-0.5 rounded-full text-[10px] font-mono font-semibold uppercase bg-[#0C2A3A]/10 text-[#0C2A3A] border border-[#0C2A3A]/20">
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

  const { status: wsStatus } = useStompSubscription('/topic/telemetry', handleTelemetryEvent);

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
          api.get('/api/dashboard/kpis'),
          api.get('/api/dashboard/events'),
          api.get('/api/shipments', { params: { page: 0, size: 20, sort: 'createdAt', dir: 'desc' } }),
        ]);
        if (cancelled) return;
        setKpis(k || {});
        setEvents(e || []);
        const list = (s?.content || []).filter(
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
  }, [runShipmentSimulation]);

  const handleSelectShipment = useCallback((nextId) => {
    setSelectedShipmentId(nextId);
    runShipmentSimulation(nextId);
  }, [runShipmentSimulation]);

  if (loading) {
    return (
      <div className="bg-[#F7FAF7] rounded-xl border border-[#C8D4C8] p-12 text-center text-xs font-semibold uppercase tracking-wider text-[#43606E]">
        Loading workspace metrics...
      </div>
    );
  }

  return (
    <div className="w-full space-y-6">
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <StatCard
          title="Active Shipments"
          value={kpis.activeShipments ?? '--'}
          trend={kpis.activeShipments > 50 ? 'High' : 'Optimal'}
          icon={<Truck size={16} className="text-[#0C2A3A]" />}
          subtitle="Telemetry live from fleet"
        />
        <StatCard
          title="Inventory Levels"
          value={kpis.totalInventorySkus ?? '--'}
          trend="Stable"
          icon={<Package size={16} className="text-[#0C2A3A]" />}
          subtitle="Transactional sync: OK"
        />
        <StatCard
          title="Delivered Orders"
          value={kpis.deliveredOrders ?? '--'}
          trend={kpis.deliveredOrders > 0 ? 'Optimal' : 'High'}
          icon={<Activity size={16} className="text-emerald-600" />}
          subtitle="Order fulfillment rate"
        />
        <StatCard
          title="SLA Risk"
          value={kpis.slaRiskShipments ?? '--'}
          trend={kpis.slaRiskShipments > 0 ? 'High' : 'Optimal'}
          icon={<AlertTriangle size={16} className="text-rose-600" />}
          subtitle="Potential ETA breaches"
        />
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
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
        <div className="lg:col-span-4 bg-[#F7FAF7] rounded-xl border border-[#C8D4C8] p-5 shadow-xs flex flex-col">
          <div className="flex items-center justify-between pb-4 border-b border-[#DCE5DC]">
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
          <div className="pt-4 flex-1 overflow-y-auto max-h-80">
            {events.length > 0 ? (
              events.map((e, i) => {
                const colorMap = {
                  TELEMETRY_RECV: 'text-emerald-500',
                  ETA_RECALC: 'text-amber-500',
                  AUTH_SESSION: 'text-[#66808C]',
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
                    color={colorMap[e.type] || 'text-[#66808C]'}
                  />
                );
              })
            ) : (
              <div className="py-10 text-center border border-dashed border-[#B7C7B7] rounded-lg bg-[#EDF2ED]/70">
                <p className="text-xs font-medium text-[#43606E]">No recent telemetry events</p>
                <p className="font-mono text-[11px] text-[#66808C] mt-1">Awaiting /topic/telemetry frames</p>
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};

export default Dashboard;
