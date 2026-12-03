import React, { useState, useEffect, useCallback } from 'react';
import { Package, Truck, Activity, AlertTriangle, TrendingUp, Clock } from "lucide-react";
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

const EtaChart = ({ result }) => {
  if (!result) return null;
  const bars = [
    { label: 'p50 (Median)', value: result.p50Hours, color: 'bg-green-500' },
    { label: 'p85', value: result.p85Hours, color: 'bg-amber-500' },
    { label: 'p95 (SLA Window)', value: result.p95Hours, color: 'bg-red-500' },
  ];
  const max = Math.max(result.p50Hours, result.p85Hours, result.p95Hours);
  return (
    <div className="bg-white rounded-3xl border border-slate-200 p-8 shadow-sm">
      <h3 className="text-xl font-bold text-slate-900 mb-6 flex items-center gap-2">
        <TrendingUp size={20} className="text-blue-600" />
        Monte Carlo ETA Simulation
      </h3>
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
        <p className="text-xs text-blue-800 font-bold uppercase tracking-wider">Base ETA</p>
        <p className="text-sm font-black text-blue-900">{result.baseTimeHours.toFixed(2)} hours</p>
        <p className="text-[10px] text-blue-600 mt-1">Simulations: {result.simulations} | Seed: {result.seed}</p>
      </div>
    </div>
  );
};

const Dashboard = () => {
  const [kpis, setKpis] = useState({});
  const [events, setEvents] = useState([]);
  const [etaResult, setEtaResult] = useState(null);
  const [loading, setLoading] = useState(true);

  const handleTelemetryEvent = useCallback((event) => {
    if (!event || typeof event !== 'object') return;
    setEvents((prev) => [event, ...prev].slice(0, 50));
  }, []);

  const { status: wsStatus } = useStompSubscription('/topic/telemetry', handleTelemetryEvent);

  useEffect(() => {
    const load = async () => {
      try {
        const [k, e] = await Promise.all([
          api.get('/api/dashboard/kpis'),
          api.get('/api/dashboard/events')
        ]);
        setKpis(k || {});
        setEvents(e || []);
      } catch (err) {
        console.error('Failed to load dashboard', err);
      } finally {
        setLoading(false);
      }
    };
    load();

    // Run a sample Monte Carlo simulation for the dashboard chart
    try {
      api.post('/api/eta/simulate', { distanceKm: 1500, averageSpeedKmh: 60, simulations: 10000, seed: 42 })
        .then(setEtaResult);
    } catch (err) { console.error(err); }
  }, []);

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
          <EtaChart result={etaResult} />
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
