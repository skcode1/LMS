import React, { useState, useEffect, useCallback } from 'react';
import { Package, Truck, Activity, AlertTriangle, TrendingUp, Clock, RefreshCw } from "lucide-react";
import { api } from '../api/client';
import { useStompSubscription } from '../hooks/useStompSubscription';

const StatCard = ({ title, value, trend, icon, subtitle }) => (
  <div className="bg-white p-6 rounded-3xl border border-slate-200 shadow-sm hover:shadow-md transition-shadow">
    <div className="flex justify-between items-start">
      <div className="p-3 bg-slate-50 rounded-2xl">{icon}</div>
      <span className={`text-xs font-bold px-2 py-1 rounded-lg ${trend === 'High' ? 'bg-red-50 text-red-600' : 'bg-green-50 text-green-600'}`}>
        {trend}
      </span>
    </div>
    <div className="mt-4">
      <h3 className="text-sm font-bold text-slate-400 uppercase tracking-wider">{title}</h3>
      <p className="text-3xl font-black text-slate-900">{value}</p>
      <p className="text-xs text-slate-500 mt-1">{subtitle}</p>
    </div>
  </div>
);

const EventItem = ({ type, desc, time, color }) => (
  <div className="flex gap-4 items-start">
    <div className={`w-2 h-2 rounded-full mt-2 ${color.replace('text', 'bg')}`}></div>
    <div className="flex-1">
      <p className="text-xs font-black text-slate-400 uppercase">{type}</p>
      <p className="text-sm font-semibold text-slate-800">{desc}</p>
      <p className="text-[10px] text-slate-500 mt-1">{time}</p>
    </div>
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
        { label: 'p50 (Median)', value: result.p50Hours, color: 'bg-green-500' },
        { label: 'p85', value: result.p85Hours, color: 'bg-amber-500' },
        { label: 'p95 (SLA Window)', value: result.p95Hours, color: 'bg-red-500' },
      ]
    : [];
  const max = result ? Math.max(result.p50Hours, result.p85Hours, result.p95Hours) : 0;

  return (
    <div className="bg-white rounded-3xl border border-slate-200 p-8 shadow-sm">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 mb-6">
        <h3 className="text-xl font-bold text-slate-900 flex items-center gap-2">
          <TrendingUp size={20} className="text-blue-600" />
          Monte Carlo ETA Simulation
        </h3>
        {shipments.length > 0 && (
          <div className="flex items-center gap-2">
            <select
              aria-label="Active shipment for ETA simulation"
              value={selectedShipmentId}
              onChange={(e) => onSelectShipment(e.target.value)}
              className="bg-slate-50 border border-slate-200 rounded-xl px-3 py-2 text-xs font-bold text-slate-800 outline-none focus:border-blue-500"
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
              className="p-2 rounded-xl bg-slate-100 hover:bg-slate-200 text-slate-700 transition-colors disabled:opacity-50"
            >
              <RefreshCw size={14} className={etaLoading ? 'animate-spin' : ''} />
            </button>
          </div>
        )}
      </div>

      {shipments.length === 0 ? (
        <div className="h-64 w-full bg-slate-50 rounded-2xl flex flex-col items-center justify-center text-center px-6">
          <Truck size={28} className="text-slate-300 mb-3" />
          <p className="text-sm font-bold text-slate-600">No active shipments available for ETA simulation</p>
          <p className="text-xs text-slate-400 mt-1">Dispatch a PENDING or IN_TRANSIT shipment to view live percentile ETAs.</p>
        </div>
      ) : etaError ? (
        <div className="h-64 w-full bg-red-50 rounded-2xl flex flex-col items-center justify-center text-center px-6 border border-red-100">
          <AlertTriangle size={24} className="text-red-500 mb-2" />
          <p className="text-xs font-bold text-red-700">{etaError}</p>
        </div>
      ) : !result ? (
        <div className="h-64 w-full bg-slate-50 rounded-2xl flex items-center justify-center text-xs font-bold text-slate-400">
          CALCULATING LIVE ROUTE ETA...
        </div>
      ) : (
        <>
          {result.fallback && (
            <div className="mb-4 px-3 py-2 bg-amber-50 border border-amber-200 rounded-xl text-[11px] font-semibold text-amber-800 flex items-center gap-2">
              <AlertTriangle size={14} className="text-amber-600 shrink-0" />
              <span>{result.warning || 'Estimated route metrics used (OSRM unavailable).'}</span>
            </div>
          )}
          <div className="h-64 w-full bg-slate-50 rounded-2xl flex items-end justify-between px-8 pb-4 relative overflow-hidden">
            {bars.map((b, i) => (
              <div key={i} className="w-24 flex flex-col items-center">
                <div className={`w-full rounded-t-lg border-t-2 ${b.color}`} style={{ height: `${max > 0 ? (b.value / max) * 100 : 0}%` }}></div>
                <span className="text-[10px] font-bold text-slate-500 mt-2">{b.value.toFixed(1)}h</span>
              </div>
            ))}
          </div>
          <div className="mt-6 flex justify-between text-xs font-bold text-slate-400 uppercase tracking-widest">
            {bars.map(b => <span key={b.label}>{b.label}</span>)}
          </div>
          <div className="mt-4 p-4 bg-blue-50 rounded-2xl border border-blue-100">
            <div className="flex items-center justify-between">
              <p className="text-xs text-blue-800 font-bold uppercase tracking-wider">
                Base ETA {result.shipmentCode ? `(${result.shipmentCode})` : ''}
              </p>
              {result.routingSource && (
                <span className="text-[10px] font-bold text-blue-700 uppercase">
                  {result.routingSource}{result.fallback ? ' (Est.)' : ''}
                </span>
              )}
            </div>
            <p className="text-sm font-black text-blue-900">{result.baseTimeHours.toFixed(2)} hours</p>
            <p className="text-[10px] text-blue-600 mt-1">
              Remaining: {result.distanceKm?.toFixed(1)} km @ {result.averageSpeedKmh?.toFixed(1)} km/h | Simulations: {result.simulations} | Seed: {result.seed}
            </p>
          </div>
        </>
      )}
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

  if (loading) return <div className="p-20 text-center font-black text-slate-400">LOADING DASHBOARD...</div>;

  return (
    <div className="w-full space-y-8 animate-in fade-in duration-700">
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-6">
        <StatCard
          title="Active Shipments"
          value={kpis.activeShipments ?? '--'}
          trend={kpis.activeShipments > 50 ? 'High' : 'Optimal'}
          icon={<Truck className="text-blue-500" />}
          subtitle="Telemetry live from fleet"
        />
        <StatCard
          title="Inventory Levels"
          value={kpis.totalInventorySkus ?? '--'}
          trend="Stable"
          icon={<Package className="text-indigo-500" />}
          subtitle="MySQL Transactional sync: OK"
        />
        <StatCard
          title="Delivered Orders"
          value={kpis.deliveredOrders ?? '--'}
          trend={kpis.deliveredOrders > 0 ? 'Optimal' : 'High'}
          icon={<Activity className="text-green-500" />}
          subtitle="Order fulfillment rate"
        />
        <StatCard
          title="SLA Risk"
          value={kpis.slaRiskShipments ?? '--'}
          trend={kpis.slaRiskShipments > 0 ? 'High' : 'Optimal'}
          icon={<AlertTriangle className="text-red-500" />}
          subtitle="Potential ETA breaches"
        />
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-8">
        <div className="lg:col-span-2">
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
        <div className="bg-white rounded-3xl border border-slate-200 p-8 shadow-sm">
          <div className="flex items-center justify-between mb-6">
            <h3 className="text-xl font-bold text-slate-900 flex items-center gap-2">
              <Clock size={20} className="text-slate-400" />
              Live Event Stream
            </h3>
            <span className={`text-[10px] font-black uppercase px-2.5 py-1 rounded-full ${
              wsStatus === 'connected'
                ? 'bg-emerald-50 text-emerald-700'
                : wsStatus === 'reconnecting' || wsStatus === 'connecting'
                  ? 'bg-amber-50 text-amber-700'
                  : 'bg-slate-100 text-slate-500'
            }`}>
              {wsStatus === 'connected' ? 'LIVE' : wsStatus === 'reconnecting' || wsStatus === 'connecting' ? 'SYNCING' : 'OFFLINE'}
            </span>
          </div>
          <div className="space-y-6">
            {events.length > 0 ? (
              events.map((e, i) => {
                const colorMap = {
                  TELEMETRY_RECV: 'text-green-500',
                  ETA_RECALC: 'text-amber-500',
                  AUTH_SESSION: 'text-slate-500',
                  INVENTORY_UPDATE: 'text-blue-500',
                  ROUTE_VARIANCE: 'text-purple-500',
                  SLA_BREACH: 'text-red-500'
                };
                return (
                  <EventItem key={i} type={e.type || 'EVENT'} desc={e.description || '-'} time={e.timestamp ? new Date(e.timestamp).toLocaleTimeString([], {hour:'2-digit',minute:'2-digit'}) : 'now'} color={colorMap[e.type] || 'text-slate-500'} />
                );
              })
            ) : (
              <EventItem type="SYSTEM" desc="No recent telemetry events" time="--" color="text-slate-500" />
            )}
          </div>
        </div>
      </div>
    </div>
  );
};

export default Dashboard;
