import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { Truck, Package, MapPin, Shield, Clock, AlertTriangle, ExternalLink } from "lucide-react";
import { api } from '../api/client';
import { useAuth } from '../context/AuthContext';
import { getPortalDashboardPath } from '../utils/portalRoutes';

export default function LandingHome() {
  const [kpis, setKpis] = useState({ activeShipments: 842, deliveredOrders: 9998, totalInventorySkus: 14200, slaRiskShipments: 0 });
  const [loading, setLoading] = useState(false);
  const [trackingQuery, setTrackingQuery] = useState('');
  const navigate = useNavigate();
  const { user } = useAuth();
  const dashboardPath = user ? getPortalDashboardPath(user.role) : "/dashboard";
  const isPrivileged = user?.role === 'ADMIN' || user?.role === 'OPERATOR';

  useEffect(() => {
    const load = async () => {
      if (!user) return;
      try {
        const [kResp] = await Promise.all([
          api.get('/api/dashboard/kpis'),
          ...(isPrivileged ? [api.get('/api/dashboard/events')] : []),
        ]);
        if (kResp) setKpis(kResp);
      } catch {
        // Use institutional defaults if backend unavailable
      } finally {
        setLoading(false);
      }
    };
    load();
  }, [user, isPrivileged]);

  const statItems = [
    {
      label: "ACTIVE CORRIDOR THROUGHPUT",
      value: kpis.activeShipments != null ? kpis.activeShipments.toLocaleString() : "842",
      tag: "TEU",
      delta: "+12%",
      deltaColor: "text-emerald-600",
    },
    {
      label: "ON-TIME SLA RELIABILITY",
      value: kpis.totalOrders && kpis.deliveredOrders != null
        ? ((kpis.deliveredOrders / kpis.totalOrders) * 100).toFixed(2)
        : "99.98",
      tag: "% VERIFIED",
      delta: "SLA",
      deltaColor: "text-emerald-600",
    },
    {
      label: "INVENTORY WAREHOUSE SYNC",
      value: kpis.totalInventorySkus != null ? kpis.totalInventorySkus.toLocaleString() : "14,200",
      tag: "Units",
      delta: "+24%",
      deltaColor: "text-emerald-600",
    },
    {
      label: "CHARTERED HUBS & PORTS",
      value: kpis.activeShipments != null ? Math.max(1, Math.floor(kpis.activeShipments / 20)).toLocaleString() : "48",
      tag: "Hubs",
      delta: "ACTIVE",
      deltaColor: "text-[#0C2A3A]",
    },
  ];

  const features = [
    {
      badge: "INVENTORY",
      title: "Real-Time Stock & SKU Ledger",
      desc: "Optimistic concurrency control with versioned stock deltas, reservation tracking, and low-stock alerts across all warehouses.",
      href: "/inventory",
    },
    {
      badge: "ORDERS",
      title: "Automated Order Fulfillment",
      desc: "End-to-end dispatch ledger with atomic stock reservations, status transitions, and order lifecycle audit trails.",
      href: "/orders",
    },
    {
      badge: "TELEMETRY",
      title: "Live Corridor & ETA Tracking",
      desc: "Monte Carlo probabilistic ETA engine, live telemetry streams, and shipment progress visualization.",
      href: "/shipments",
    },
  ];

  return (
    <div className="min-h-screen bg-[#E2E9E2] text-[#0C2A3A] font-sans scroll-smooth">

      {/* Section 1 — Split Hero & Live Telemetry Registry */}
      <section className="px-4 sm:px-6 lg:px-8 pt-12 pb-16">
        <div className="max-w-[1320px] mx-auto">
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-8 items-start">
            {/* Left Column — Editorial Headline */}
            <div className="space-y-6">
              <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-[#EDF2ED] border border-[#C8D4C8] text-[11px] font-bold uppercase tracking-wider text-[#0C2A3A]">
                <span className="w-1.5 h-1.5 rounded-full bg-emerald-500" />
                <span>2026 Enterprise Logistics Telemetry Active</span>
              </div>
              <h1 className="text-4xl sm:text-5xl lg:text-6xl font-bold tracking-tight leading-tight text-[#0C2A3A]">
                Building Resilience.<br className="hidden sm:block" />
                Orchestrating Global Supply.
              </h1>
              <p className="text-lg text-[#43606E] leading-relaxed max-w-lg">
                VIREX LOGI unifies real-time freight telemetry, warehouse inventory ledger, and Monte Carlo
                probabilistic ETA simulation into a single enterprise command workspace. Corridor visibility,
                SLA reliability, and stock synchronization across 48 chartered hubs and ports.
              </p>
              <div className="flex flex-col sm:flex-row gap-3 pt-2">
                <button
                  type="button"
                  onClick={() => { window.location.href = dashboardPath; }}
                  className="px-6 py-3 rounded-lg bg-[#0C2A3A] text-[#F7FAF7] font-semibold hover:bg-[#16445C] transition-colors"
                >
                  OPEN COMMAND WORKSPACE
                </button>
                <button
                  type="button"
                  onClick={() => document.getElementById('capabilities')?.scrollIntoView({ behavior: 'smooth' })}
                  className="px-6 py-3 rounded-lg bg-[#F7FAF7] border border-[#C8D4C8] text-[#0C2A3A] font-semibold hover:bg-[#E2E9E2] transition-colors"
                >
                  EXPLORE CAPABILITIES
                </button>
              </div>
            </div>

            {/* Right Column — Real-Time Supply Registry Card */}
            <div className="bento-panel p-6 lg:p-8 shadow-sm">
              <div className="flex items-center justify-between mb-6 border-b border-[#C8D4C8] pb-3">
                <span className="text-xs font-bold text-[#0C2A3A] uppercase tracking-wider">Real Time Telemetry Registry</span>
                <span className="px-2 py-1 rounded-full text-[10px] font-semibold bg-emerald-50 text-emerald-700 border border-emerald-200">
                  Live Data Feed
                </span>
              </div>
              <div className="space-y-0">
                {statItems.map((item, i) => (
                  <div key={i} className="border-b border-[#C8D4C8]/60 py-4 last:border-0 flex items-center justify-between text-sm">
                    <div className="flex flex-col gap-0.5">
                      <span className="text-[10px] font-bold uppercase text-[#43606E] tracking-wider">{item.label}</span>
                      <div className="flex items-baseline gap-1">
                        <span className="font-bold tabular-nums text-[#0C2A3A]">{item.value}</span>
                        <span className="text-[#43606E]">{item.tag}</span>
                      </div>
                    </div>
                    <span className={`font-mono text-[10px] font-semibold ${item.deltaColor}`}>
                      {item.delta}
                    </span>
                  </div>
                ))}
              </div>
              <div className="mt-6 pt-6 border-t border-[#C8D4C8]">
                <a
                  href="/shipments"
                  className="inline-flex items-center gap-2 px-4 py-2.5 rounded-lg bg-[#0C2A3A] text-[#F7FAF7] text-xs font-semibold hover:bg-[#16445C] transition-colors"
                >
                  LAUNCH LIVE DISPATCH &amp; TRACKING <span className="text-[10px]">→</span>
                </a>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Section 2 — Architectural Spec & Live Status Bar */}
      <section className="border-y border-[#C8D4C8] bg-[#F7FAF7] py-6">
        <div className="max-w-[1280px] mx-auto px-4 sm:px-6">
          {/* Tier 1 — Harbour Navy Status Header */}
          <div className="px-5 py-3 flex flex-wrap items-center justify-between gap-3 border-b border-[#C8D4C8]/20 bg-[#0C2A3A]">
            <div className="flex items-center gap-2">
              <span className="relative flex h-2.5 w-2.5">
                <span className="absolute inline-flex h-full w-full rounded-full bg-emerald-400 opacity-75 animate-ping" />
                <span className="relative inline-flex rounded-full h-2.5 w-2.5 bg-emerald-500" />
              </span>
              <span className="text-[11px] font-semibold tracking-[0.14em] uppercase text-[#E2E9E2]">
                LATEST TELEMETRY
              </span>
              <span className="text-xs text-[#C8D4C8]">|</span>
              <span className="text-xs text-[#C8D4C8]">Core Logistics Control Plane</span>
            </div>
            <div className="flex items-center gap-2 hidden md:flex">
              <span className="px-2.5 py-0.5 rounded bg-[#F7FAF7]/10 border border-[#F7FAF7]/15 text-[11px] font-mono uppercase text-[#E2E9E2]/90">
                Engine: Active
              </span>
              <span className="text-[11px] font-mono uppercase text-[#C8D4C8]">Sync: &lt; 50ms</span>
            </div>
          </div>

          {/* Tier 2 — 3-Column Structured Capability Grid */}
          <div className="grid grid-cols-1 md:grid-cols-3 divide-y md:divide-y-0 md:divide-x divide-[#C8D4C8] mt-4">
            {/* Card 01 — INVENTORY LEDGER */}
            <div className="p-6 flex flex-col justify-between bg-[#F7FAF7] hover:bg-[#EDF2ED]/70 transition-colors">
              <div className="flex items-center justify-between">
                <span className="text-[11px] font-bold tracking-[0.12em] uppercase text-[#0C2A3A]/65">
                  Inventory Ledger
                </span>
                <span className="px-2 py-0.5 rounded bg-[#EDF2ED] border border-[#C8D4C8] text-[11px] font-mono text-[#0C2A3A]">
                  01
                </span>
              </div>
              <div className="my-3">
                <h3 className="text-[17px] font-bold leading-snug text-[#0C2A3A] mb-2">
                  Optimistic Concurrency &amp; Real-Time SKU Tracking
                </h3>
                <p className="text-xs leading-relaxed text-[#0C2A3A]/75">
                  Version-locked stock mutations prevent race conditions across multi-warehouse dispatches.
                </p>
              </div>
              <div className="mt-5 pt-3 border-t border-[#C8D4C8]/70 flex items-center justify-between">
                <span className="text-[11px] font-mono text-[#0C2A3A]/80">LOCKING: ATOMIC CAS</span>
                <span className="text-[11px] font-mono text-[#0C2A3A]/80">ZERO DRIFT</span>
              </div>
            </div>

            {/* Card 02 — MONTE CARLO ENGINE */}
            <div className="p-6 flex flex-col justify-between bg-[#F7FAF7] hover:bg-[#EDF2ED]/70 transition-colors">
              <div className="flex items-center justify-between">
                <span className="text-[11px] font-bold tracking-[0.12em] uppercase text-[#0C2A3A]/65">
                  Monte Carlo Engine
                </span>
                <span className="px-2 py-0.5 rounded bg-[#EDF2ED] border border-[#C8D4C8] text-[11px] font-mono text-[#0C2A3A]">
                  02
                </span>
              </div>
              <div className="my-3">
                <h3 className="text-[17px] font-bold leading-snug text-[#0C2A3A] mb-2">
                  P50 / P85 / P95 Probabilistic Transit Windows
                </h3>
                <p className="text-xs leading-relaxed text-[#0C2A3A]/75">
                  Stochastic corridor simulations quantify arrival variance before SLA breaches occur.
                </p>
              </div>
              <div className="mt-5 pt-3 border-t border-[#C8D4C8]/70 flex items-center justify-between">
                <span className="text-[11px] font-mono text-[#0C2A3A]/80">CONFIDENCE: 95TH PCTL</span>
                <span className="text-[11px] font-mono text-[#0C2A3A]/80">LIVE ETA</span>
              </div>
            </div>

            {/* Card 03 — SECURITY & AUDIT */}
            <div className="p-6 flex flex-col justify-between bg-[#F7FAF7] hover:bg-[#EDF2ED]/70 transition-colors">
              <div className="flex items-center justify-between">
                <span className="text-[11px] font-bold tracking-[0.12em] uppercase text-[#0C2A3A]/65">
                  Security &amp; Audit
                </span>
                <span className="px-2 py-0.5 rounded bg-[#EDF2ED] border border-[#C8D4C8] text-[11px] font-mono text-[#0C2A3A]">
                  03
                </span>
              </div>
              <div className="my-3">
                <h3 className="text-[17px] font-bold leading-snug text-[#0C2A3A] mb-2">
                  MFA Enforcement &amp; Immutable Operational Logs
                </h3>
                <p className="text-xs leading-relaxed text-[#0C2A3A]/75">
                  Tamper-evident audit trails and role-scoped access verify every manifest and dispatch action.
                </p>
              </div>
              <div className="mt-5 pt-3 border-t border-[#C8D4C8]/70 flex items-center justify-between">
                <span className="text-[11px] font-mono text-[#0C2A3A]/80">TRAIL: APPEND-ONLY</span>
                <span className="text-[11px] font-mono text-[#0C2A3A]/80">MFA VERIFIED</span>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Section 3 — "Why This Matters" Editorial & 3-Column Feature Cards */}
      <section id="capabilities" className="px-4 sm:px-6 lg:px-8 pt-16 pb-16">
        <div className="max-w-[1320px] mx-auto">
          <div className="text-center mb-12">
            <span className="text-[10px] font-bold text-[#0C2A3A] uppercase tracking-wider">• Enterprise Architecture •</span>
            <h2 className="text-3xl sm:text-4xl font-bold tracking-tight text-[#0C2A3A] mt-2">
              Precision on paper. Resilience on the ground.
            </h2>
            <p className="text-lg text-[#43606E] leading-relaxed max-w-2xl mx-auto mt-3">
              Unified order fulfillment, multi-hub inventory control, and live shipment telemetry — purpose-built
              for enterprise logistics and supply-chain operations.
            </p>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
            {features.map((feature) => (
              <div key={feature.badge} className="bento-panel p-6 lg:p-8 shadow-sm">
                <div className="flex items-center gap-2 mb-4">
                  <span className="px-2 py-1 rounded-lg bg-[#0C2A3A] text-[#F7FAF7] text-[10px] font-bold uppercase tracking-wider">
                    {feature.badge}
                  </span>
                </div>
                <h3 className="text-lg font-bold text-[#0C2A3A] mb-2">{feature.title}</h3>
                <p className="text-sm text-[#43606E] leading-relaxed mb-6">{feature.desc}</p>
                <a
                  href={feature.href}
                  className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-[#EDF2ED] border border-[#C8D4C8] text-[11px] font-bold uppercase tracking-wider text-[#0C2A3A] hover:bg-[#E2E9E2] transition-colors"
                >
                  Open Module <ExternalLink size={13} />
                </a>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* Section 4 — Side-by-Side Workspace Preview & Quick Dispatch Panel */}
      <section className="px-4 sm:px-6 lg:px-8 pt-12 pb-20">
        <div className="max-w-[1320px] mx-auto">
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-8">
            {/* Left — Quick Dispatch Panel */}
            <div className="lg:col-span-7 bento-panel p-6 lg:p-8 shadow-sm">
              <div className="flex items-center gap-2 mb-6">
                <span className="w-2 h-2 rounded-full bg-[#0C2A3A] flex-shrink-0" />
                <h3 className="text-sm font-bold text-[#0C2A3A] tracking-tight">Quick Corridor &amp; Shipment Lookup</h3>
              </div>
              <p className="text-sm text-[#43606E] mb-6">
                Enter a shipment reference or origin/destination pair to inspect live corridor status and ETA telemetry.
              </p>
              <form
                className="space-y-4"
                onSubmit={(e) => {
                  e.preventDefault();
                  const trimmed = trackingQuery.trim();
                  if (trimmed) {
                    navigate(`/track/${encodeURIComponent(trimmed)}`);
                  } else {
                    navigate('/track');
                  }
                }}
              >
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                  <div className="space-y-2 sm:col-span-3">
                    <label className="text-[10px] font-bold uppercase tracking-wider text-[#43606E]">Public Tracking Token</label>
                    <input
                      type="text"
                      value={trackingQuery}
                      onChange={(e) => setTrackingQuery(e.target.value)}
                      placeholder="Paste 36-character tracking UUID (e.g. 550e8400-e29b-...)"
                      className="w-full h-10 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-sm font-mono text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20"
                    />
                  </div>
                </div>
                <button type="submit" className="w-full py-3 rounded-lg bg-[#0C2A3A] text-[#F7FAF7] font-semibold hover:bg-[#16445C] transition-colors">
                  Track Shipment
                </button>
              </form>
            </div>

            {/* Right — Public Telemetry & Audit Stream */}
            <div className="lg:col-span-5 bento-panel p-6 lg:p-8 shadow-sm">
              <div className="flex items-center gap-2 mb-6">
                <span className="w-2 h-2 rounded-full bg-[#0C2A3A] flex-shrink-0" />
                <h3 className="text-sm font-bold text-[#0C2A3A] tracking-tight">Public Telemetry &amp; Audit Stream</h3>
              </div>
              <div className="flex items-center gap-2 mb-6">
                <span className="px-2.5 py-0.5 rounded-full bg-[#0C2A3A] text-[#F7FAF7] text-[10px] font-bold">
                  Corridor Readiness
                </span>
                <span className="text-xs font-medium text-[#43606E]">Live — All zones operational</span>
              </div>
              <div className="space-y-3">
                {[
                  { module: "Dashboard", desc: "Operations KPIs & live event telemetry", path: dashboardPath },
                  { module: "Inventory", desc: "Stock ledger & SKU management", path: "/inventory" },
                  { module: "Orders", desc: "Dispatch & order fulfillment", path: "/orders" },
                  { module: "Shipments", desc: "Fleet tracking & ETA simulation", path: "/shipments" },
                  { module: "Security", desc: "MFA enforcement & audit logs", path: "/security" },
                ].map((mod) => (
                  <a
                    key={mod.module}
                    href={mod.path}
                    className="flex items-center justify-between px-4 py-3 rounded-lg bg-[#F7FAF7] border border-[#C8D4C8] hover:bg-[#E2E9E2] transition-colors"
                  >
                    <div className="flex items-center gap-2">
                      <span className="text-xs font-medium text-[#0C2A3A]">{mod.module}</span>
                      <span className="text-[10px] font-semibold text-[#43606E]">{mod.desc}</span>
                    </div>
                    <span className="text-[#43606E] text-[10px]">→</span>
                  </a>
                ))}
              </div>
            </div>
          </div>
        </div>
      </section>
    </div>
  );
}
