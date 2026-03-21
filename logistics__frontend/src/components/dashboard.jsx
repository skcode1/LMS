import React from 'react';
import { Package, Truck, Activity, AlertTriangle, TrendingUp, Clock } from "lucide-react";

/**
 * StatCard Component
 * Internal helper for the status grid
 */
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

/**
 * EventItem Component
 * Internal helper for the Redis stream
 */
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

const Dashboard = () => {
  return (
    <div className="w-full space-y-8 animate-in fade-in duration-700">
      
      {/* Real-time Status Grid */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-6">
        <StatCard 
          title="Active Shipments" 
          value="1,284" 
          trend="+12%" 
          icon={<Truck className="text-blue-500" />} 
          subtitle="Telemetry live from 8 nodes" 
        />
        <StatCard 
          title="Inventory Levels" 
          value="85.2k" 
          trend="Stable" 
          icon={<Package className="text-indigo-500" />} 
          subtitle="MySQL Transactional sync: OK" 
        />
        <StatCard 
          title="Redis Stream Lag" 
          value="12ms" 
          trend="Optimal" 
          icon={<Activity className="text-green-500" />} 
          subtitle="99.9% Service Availability" 
        />
        <StatCard 
          title="SLA Risk" 
          value="3" 
          trend="High" 
          icon={<AlertTriangle className="text-red-500" />} 
          subtitle="Potential ETA breaches" 
        />
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-8">
        {/* Monte Carlo ETA Simulation Module */}
        <div className="lg:col-span-2 bg-white rounded-3xl border border-slate-200 p-8 shadow-sm">
          <div className="flex justify-between items-start mb-8">
            <div>
              <h3 className="text-xl font-bold text-slate-900">Shipment Service: Monte Carlo ETA Analysis</h3>
              <p className="text-slate-500 text-sm">Probabilistic distribution vs. Single-point estimates</p> 
            </div>
            <button className="px-4 py-2 bg-slate-900 text-white rounded-xl text-xs font-bold hover:bg-slate-800 transition-colors">
              Run New Simulation
            </button>
          </div>
          
          {/* Bell Curve Visualization */}
          <div className="h-64 w-full bg-slate-50 rounded-2xl flex items-end justify-between px-8 pb-4 relative overflow-hidden">
             <div className="absolute inset-0 flex items-center justify-center opacity-10">
                <TrendingUp size={120} className="text-blue-600" />
             </div>
             {[40, 60, 85, 100, 90, 70, 45].map((h, i) => (
               <div key={i} className="w-12 bg-blue-500/20 rounded-t-lg border-t-2 border-blue-500" style={{ height: `${h}%` }}></div>
             ))}
          </div>
          <div className="mt-6 flex justify-between text-xs font-bold text-slate-400 uppercase tracking-widest">
            <span>Early Arrival</span>
            <span>Median Arrival (94.2% Confidence)</span>
            <span>SLA Breach Window</span> 
          </div>
        </div>

        {/* Redis Event Stream */}
        <div className="bg-white rounded-3xl border border-slate-200 p-8 shadow-sm">
          <h3 className="text-xl font-bold text-slate-900 mb-6 flex items-center gap-2">
            <Clock size={20} className="text-slate-400" />
            Live Event Stream
          </h3>
          <div className="space-y-6">
            <EventItem type="INVENTORY_UPDATE" desc="SKU-8829 Stock Updated" time="Just now" color="text-blue-500" /> 
            <EventItem type="TELEMETRY_RECV" desc="Truck-42 GPS updated" time="2 min ago" color="text-green-500" /> 
            <EventItem type="ETA_RECALC" desc="Route variance (+15m)" time="5 min ago" color="text-amber-500" /> 
            <EventItem type="AUTH_SESSION" desc="Admin session started" time="12 min ago" color="text-slate-500" /> 
          </div>
        </div>
      </div>
    </div>
  );
};

// CRITICAL: Ensure this export exists at the bottom
export default Dashboard;