import React, { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Package,
  ShoppingBag,
  Truck,
  MapPin,
  Clock,
  CheckCircle2,
  Ban,
  ExternalLink,
  RefreshCw,
  Search,
  X,
  AlertCircle,
} from 'lucide-react';
import { api } from '../api/client';
import { useOptionalAuth } from '../context/AuthContext';
import { useStompSubscription } from '../hooks/useStompSubscription';
import ConflictBanner from '../components/ConflictBanner';
import OrderRadialTelemetry from '../components/OrderRadialTelemetry';
import KpiStrip from '../components/customer-dashboard/KpiStrip';
import DeliveryStatusDonut from '../components/customer-dashboard/DeliveryStatusDonut';
import MonthlyFulfillmentBarChart from '../components/customer-dashboard/MonthlyFulfillmentBarChart';
import DeliverySpeedCard from '../components/customer-dashboard/DeliverySpeedCard';
import PlacedVsDeliveredTrend from '../components/customer-dashboard/PlacedVsDeliveredTrend';
import CorridorDistributionCard from '../components/customer-dashboard/CorridorDistributionCard';

const ANALYTICS_RANGES = ['30D', '6M', 'ALL'];

const CANCELLATION_REASONS = [
  'Schedule Changed — Delivery window no longer needed',
  'Incorrect Destination — Wrong delivery hub or city selected',
  'Duplicate Order — Order placed more than once',
  'Order Quantity Adjustment — Need different SKU or units',
  'Other',
];

function computeDisplayStatus(order, linkedShipment) {
  const raw = linkedShipment?.status || order?.status || 'PENDING';
  if (raw === 'IN_TRANSIT') return 'IN_TRANSIT';
  if (raw === 'OUT_FOR_DELIVERY') return 'OUT_FOR_DELIVERY';
  if (raw === 'DELIVERED') return 'DELIVERED';
  if (raw === 'CANCELLED') return 'CANCELLED';
  if (raw === 'RTO_REQUESTED') return 'RTO_REQUESTED';
  if (raw === 'RTO_COMPLETED') return 'RTO_COMPLETED';
  return 'PENDING';
}

function StatusPill({ status }) {
  const styles = {
    PENDING: 'bg-amber-50 text-amber-800 border-amber-200',
    IN_TRANSIT: 'bg-[#EDF2ED] text-[#0C2A3A] border-[#0C2A3A]/30',
    OUT_FOR_DELIVERY: 'bg-[#EDF2ED] text-[#0C2A3A] border-[#0C2A3A]/30',
    DELIVERED: 'bg-emerald-50 text-emerald-700 border-emerald-200',
    CANCELLED: 'bg-rose-50 text-rose-700 border-rose-200',
    RTO_REQUESTED: 'bg-[#EDF2ED] text-[#0C2A3A] border-[#0C2A3A]/30',
    RTO_COMPLETED: 'bg-rose-50 text-rose-700 border-rose-200',
  };
  const labelMap = {
    PENDING: 'Pending',
    IN_TRANSIT: 'In Transit',
    OUT_FOR_DELIVERY: 'Out For Delivery',
    DELIVERED: 'Delivered',
    CANCELLED: 'Cancelled',
    RTO_REQUESTED: 'RTO Requested',
    RTO_COMPLETED: 'Return Complete',
  };
  return (
    <span
      className={`px-2 py-0.5 rounded-md text-[11px] font-mono uppercase tracking-wide border ${
        styles[status] || 'bg-[#EDF2ED] text-[#43606E] border-[#C8D4C8]'
      }`}
    >
      {labelMap[status] || status}
    </span>
  );
}

export default function CustomerPortal() {
  const { user } = useOptionalAuth();
  const orgId = (user?.organizationId || 'DEFAULT').toUpperCase();

  const [catalog, setCatalog] = useState([]);
  const [hubs, setHubs] = useState([]);
  const [orders, setOrders] = useState([]);
  const [shipmentsByOrder, setShipmentsByOrder] = useState({});
  const [etaByShipment, setEtaByShipment] = useState({});
  const [analytics, setAnalytics] = useState(null);
  const [orderTelemetry, setOrderTelemetry] = useState(null);
  const [analyticsRange, setAnalyticsRange] = useState('6M');
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [searchTerm, setSearchTerm] = useState('');
  const [alert, setAlert] = useState(null);

  const [selectedCatalogItem, setSelectedCatalogItem] = useState(null);
  const [orderForm, setOrderForm] = useState({
    quantity: 1,
    destinationCity: '',
    recipientName: '',
    recipientPhone: '',
    notes: '',
  });
  const [submittingOrder, setSubmittingOrder] = useState(false);

  const [cancelModalOrder, setCancelModalOrder] = useState(null);
  const [cancelReasonType, setCancelReasonType] = useState(CANCELLATION_REASONS[0]);
  const [cancelReasonDetails, setCancelReasonDetails] = useState('');
  const [cancelItemConfirmed, setCancelItemConfirmed] = useState(true);
  const [mutatingOrderId, setMutatingOrderId] = useState(null);

  const loadAll = useCallback(async (silent = false, targetRange = analyticsRange) => {
    if (silent) {
      setRefreshing(true);
    } else {
      setLoading(true);
    }
    try {
      const [catRes, hubRes, ordRes, shpRes, analyticsRes, telemetryRes] = await Promise.all([
        api.get('/api/customer/catalog').catch(() => []),
        api.get('/api/customer/hubs').catch(() => []),
        api.get('/api/orders', { params: { page: 0, size: 50 } }).catch(() => ({ content: [] })),
        api.get('/api/shipments', { params: { page: 0, size: 50 } }).catch(() => ({ content: [] })),
        api
          .get('/api/customer/dashboard/analytics', { params: { range: targetRange } })
          .catch(() => null),
        api.get('/api/customer/orders/telemetry').catch(() => null),
      ]);

      const catalogList = Array.isArray(catRes) ? catRes : [];
      const hubList = Array.isArray(hubRes) ? hubRes : [];
      const orderList = Array.isArray(ordRes?.content) ? ordRes.content : [];
      const shipmentList = Array.isArray(shpRes?.content) ? shpRes.content : [];

      setCatalog(catalogList);
      setHubs(hubList);
      setOrders(orderList);
      if (analyticsRes && !Array.isArray(analyticsRes) && typeof analyticsRes === 'object') {
        setAnalytics(analyticsRes);
      } else {
        setAnalytics(null);
      }
      if (telemetryRes && !Array.isArray(telemetryRes) && typeof telemetryRes === 'object') {
        setOrderTelemetry(telemetryRes);
      } else {
        setOrderTelemetry(null);
      }

      const mapByOrderId = {};
      shipmentList.forEach((s) => {
        if (s.orderId != null) {
          mapByOrderId[s.orderId] = s;
        }
      });
      setShipmentsByOrder(mapByOrderId);

      // Fetch Monte Carlo P50-P95 ETA window for active dispatched shipments
      const activeShipments = shipmentList.filter(
        (s) => s.id && (s.status === 'IN_TRANSIT' || s.status === 'PENDING')
      );
      if (activeShipments.length > 0) {
        const etaEntries = await Promise.all(
          activeShipments.slice(0, 8).map(async (s) => {
            try {
              const eta = await api.get(`/api/shipments/${s.id}/eta`);
              return [s.id, eta];
            } catch {
              return [s.id, null];
            }
          })
        );
        setEtaByShipment((prev) => {
          const next = { ...prev };
          etaEntries.forEach(([id, val]) => {
            if (val) next[id] = val;
          });
          return next;
        });
      }
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, [analyticsRange]);

  useEffect(() => {
    loadAll(false, analyticsRange);
  }, [loadAll, analyticsRange]);

  const handleRangeChange = (nextRange) => {
    setAnalyticsRange(nextRange);
  };

  const handleRealtimeEvent = useCallback(() => {
    loadAll(true);
  }, [loadAll]);

  const { status: catalogWsStatus } = useStompSubscription(
    `/topic/org/${orgId}/catalog`,
    handleRealtimeEvent,
    { enabled: Boolean(user) }
  );

  useStompSubscription('/user/queue/orders', handleRealtimeEvent, {
    enabled: Boolean(user),
  });

  useEffect(() => {
    if (catalogWsStatus === 'connected') return undefined;
    const timer = setInterval(() => loadAll(true), 15000);
    return () => clearInterval(timer);
  }, [catalogWsStatus, loadAll]);

  const openOrderDrawer = (item) => {
    setAlert(null);
    setSelectedCatalogItem(item);
    setOrderForm({
      quantity: 1,
      destinationCity: hubs[0]?.city || '',
      recipientName: user?.email ? user.email.split('@')[0] : '',
      recipientPhone: '',
      notes: '',
    });
  };

  const handleSubmitOrder = async (e) => {
    e.preventDefault();
    if (!selectedCatalogItem) return;
    setSubmittingOrder(true);
    setAlert(null);
    try {
      const avail = Number(selectedCatalogItem.availableQuantity ?? 0);
      const qty = Math.max(1, Math.min(avail || 1, Number(orderForm.quantity) || 1));
      await api.post('/api/customer/orders', {
        inventoryItemId: selectedCatalogItem.id,
        itemSku: selectedCatalogItem.sku,
        itemName: selectedCatalogItem.name,
        quantity: qty,
        originHub: selectedCatalogItem.warehouseCode || selectedCatalogItem.location || selectedCatalogItem.warehouse,
        destinationCity: orderForm.destinationCity.trim(),
        location: orderForm.destinationCity.trim(),
        recipientName: orderForm.recipientName.trim(),
        customer: orderForm.recipientName.trim() || user?.email || 'Customer',
        recipientPhone: orderForm.recipientPhone.trim() || null,
        notes: orderForm.notes.trim() || null,
      });
      setSelectedCatalogItem(null);
      await loadAll(true);
    } catch (err) {
      setAlert({
        isConflict: err?.status === 409,
        message: err?.response?.data?.message || err?.message || 'Unable to place order.',
      });
    } finally {
      setSubmittingOrder(false);
    }
  };

  const handleConfirmDelivery = async (order, linkedShipment) => {
    setMutatingOrderId(order.id);
    setAlert(null);
    try {
      const shipmentId = linkedShipment?.id || order.shipmentId;
      if (shipmentId) {
        await api.patch(`/api/customer/shipments/${shipmentId}/status`, {
          status: 'DELIVERED',
          version: linkedShipment?.version,
        });
      } else {
        await api.post(`/api/customer/orders/${order.id}/confirm-delivery`, null, {
          params: order.version !== undefined && order.version !== null ? { version: order.version } : undefined,
        });
      }
      await loadAll(true);
    } catch (err) {
      setAlert({
        isConflict: err?.status === 409,
        message: err?.response?.data?.message || err?.message || 'Unable to confirm delivery.',
      });
    } finally {
      setMutatingOrderId(null);
    }
  };

  const handleCancelOrder = async (e) => {
    e.preventDefault();
    if (!cancelModalOrder) return;
    const { order, linkedShipment } = cancelModalOrder;
    const baseReason = cancelReasonType === 'Other' ? '' : cancelReasonType;
    const extra = cancelReasonDetails.trim();
    const combinedReason = [baseReason, extra].filter(Boolean).join(' — ').trim();
    if (combinedReason.length < 10) {
      setAlert({
        isConflict: false,
        message: 'Please provide at least 10 characters explaining the cancellation reason.',
      });
      return;
    }
    if (!cancelItemConfirmed) {
      setAlert({
        isConflict: false,
        message: 'Please confirm the order SKU and quantity before cancelling.',
      });
      return;
    }

    setMutatingOrderId(order.id);
    setAlert(null);
    try {
      const shipmentId = linkedShipment?.id || order.shipmentId;
      if (shipmentId) {
        await api.patch(`/api/customer/shipments/${shipmentId}/status`, {
          status: 'CANCELLED',
          reason: combinedReason,
          itemConfirmation: true,
          version: linkedShipment?.version,
        });
      } else {
        await api.post(`/api/customer/orders/${order.id}/cancel`, {
          reason: combinedReason,
          version: order.version,
        });
      }
      setCancelModalOrder(null);
      setCancelReasonDetails('');
      await loadAll(true);
    } catch (err) {
      setAlert({
        isConflict: err?.status === 409,
        message: err?.response?.data?.message || err?.message || 'Unable to cancel order.',
      });
    } finally {
      setMutatingOrderId(null);
    }
  };

  const filteredCatalog = useMemo(() => {
    const q = searchTerm.trim().toLowerCase();
    if (!q) return catalog;
    return catalog.filter(
      (item) =>
        item.sku?.toLowerCase().includes(q) ||
        item.name?.toLowerCase().includes(q) ||
        item.category?.toLowerCase().includes(q) ||
        item.warehouseLocation?.toLowerCase().includes(q) ||
        item.warehouse?.toLowerCase().includes(q)
    );
  }, [catalog, searchTerm]);

  return (
    <div className="w-full space-y-4">
      <ConflictBanner
        alert={alert}
        onReload={() => {
          setAlert(null);
          loadAll(false);
        }}
        onDismiss={() => setAlert(null)}
      />

      {/* Compact Executive Header Bar */}
      <div className="bg-[#F7FAF7] border border-[#C8D4C8] rounded-2xl p-4 sm:px-5 sm:py-4 flex flex-col lg:flex-row lg:items-center justify-between gap-4 shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
        <div className="flex items-center gap-3.5">
          <div className="w-10 h-10 rounded-xl bg-[#0C2A3A] text-[#E2E9E2] flex items-center justify-center shrink-0">
            <ShoppingBag size={18} />
          </div>
          <div>
            <span className="text-[11px] font-mono font-semibold uppercase tracking-wider text-[#43606E]">
              Customer Portal
            </span>
            <h1 className="text-lg sm:text-xl font-semibold tracking-tight text-[#0C2A3A] leading-tight">
              Catalog Ordering &amp; Shipment Tracking
            </h1>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <span
            className={`px-2.5 py-1 rounded-md text-[11px] font-mono uppercase border ${
              catalogWsStatus === 'connected'
                ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                : 'bg-[#EDF2ED] text-[#43606E] border-[#C8D4C8]'
            }`}
          >
            {catalogWsStatus === 'connected' ? 'Catalog Live Sync' : 'Auto Polling'}
          </span>

          <div
            role="group"
            aria-label="Analytics timeframe"
            className="inline-flex items-center rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] p-0.5"
          >
            {ANALYTICS_RANGES.map((rangeOption) => {
              const active = analyticsRange === rangeOption;
              return (
                <button
                  key={rangeOption}
                  type="button"
                  onClick={() => handleRangeChange(rangeOption)}
                  aria-pressed={active}
                  className={`h-8 px-2.5 rounded-md text-[11px] font-mono font-semibold transition-colors ${
                    active
                      ? 'bg-[#0C2A3A] text-[#F7FAF7]'
                      : 'text-[#43606E] hover:text-[#0C2A3A]'
                  }`}
                >
                  {rangeOption}
                </button>
              );
            })}
          </div>

          <button
            type="button"
            onClick={() => loadAll(true)}
            disabled={refreshing}
            className="h-9 px-3.5 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] hover:bg-[#E2E9E2] text-[#0C2A3A] text-xs font-semibold inline-flex items-center gap-1.5 transition-colors disabled:opacity-50"
          >
            <RefreshCw size={13} className={refreshing ? 'animate-spin' : ''} />
            Sync
          </button>
        </div>
      </div>

      {/* Row 1 — 5-Column Executive KPI Strip */}
      <KpiStrip kpis={analytics?.kpis} />

      {/* Order Lifecycle Radial Telemetry */}
      <OrderRadialTelemetry telemetry={orderTelemetry} orders={orders} scope="CUSTOMER" />

      {/* Row 2 — Primary Charts Row */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-5">
          <DeliveryStatusDonut statusBreakdown={analytics?.statusBreakdown} />
        </div>
        <div className="lg:col-span-7">
          <MonthlyFulfillmentBarChart monthlyActivity={analytics?.monthlyActivity} />
        </div>
      </div>

      {/* Row 3 — Secondary Operational Telemetry */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-3">
          <DeliverySpeedCard deliverySpeedTiers={analytics?.deliverySpeedTiers} />
        </div>
        <div className="lg:col-span-5">
          <PlacedVsDeliveredTrend monthlyActivity={analytics?.monthlyActivity} />
        </div>
        <div className="lg:col-span-4">
          <CorridorDistributionCard corridorBreakdown={analytics?.corridorBreakdown} />
        </div>
      </div>

      {/* Section A — Live Inventory Catalog Grid */}
      <section aria-label="Live Inventory Catalog" className="bento-panel overflow-hidden">
        <div className="p-4 sm:p-5 border-b border-[#C8D4C8] flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div>
            <h2 className="text-sm font-semibold text-[#0C2A3A]">Live Inventory Catalog</h2>
            <p className="text-xs text-[#43606E] mt-0.5">
              Real-time stock allocation across organization hubs
            </p>
          </div>
          <div className="relative w-full sm:w-72">
            <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 text-[#43606E]" size={15} />
            <input
              type="text"
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              placeholder="Search SKU, item, hub..."
              className="w-full h-9 pl-9 pr-4 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
            />
          </div>
        </div>

        {loading ? (
          <div className="p-8 text-center text-xs font-semibold uppercase tracking-wider text-[#43606E]">
            Loading live product catalog...
          </div>
        ) : filteredCatalog.length > 0 ? (
          <div className="p-4 sm:p-5 grid grid-cols-1 md:grid-cols-3 gap-3">
            {filteredCatalog.map((item) => {
              const avail = Number(item.availableQuantity ?? 0);
              const isInStock = item.inStock !== undefined ? Boolean(item.inStock) && avail > 0 : avail > 0;
              const unitPrice = item.unitPrice ?? item.price ?? 0;
              return (
                <div key={item.id || item.sku} className="bento-subcard p-4 flex flex-col justify-between gap-3">
                  <div className="space-y-1.5">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-mono text-[11px] font-semibold px-2 py-0.5 rounded-md bg-[#E2E9E2] border border-[#C8D4C8] text-[#0C2A3A]">
                        {item.sku}
                      </span>
                      <span
                        className={`px-2 py-0.5 rounded-md text-[10px] font-mono uppercase border ${
                          isInStock
                            ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                            : 'bg-rose-50 text-rose-700 border-rose-200'
                        }`}
                      >
                        {avail} Available
                      </span>
                    </div>
                    <h3 className="text-sm font-semibold text-[#0C2A3A]">{item.name}</h3>
                    <p className="text-[11px] font-mono uppercase tracking-wide text-[#43606E]">
                      {item.category}
                    </p>
                    <p className="text-xs text-[#43606E] inline-flex items-center gap-1">
                      <MapPin size={12} /> {item.warehouseLocation || item.warehouse || item.location}
                    </p>
                  </div>

                  <div className="flex items-center justify-between pt-2.5 border-t border-[#DCE5DC]">
                    <span className="font-mono text-sm font-bold text-[#0C2A3A] tabular-nums">
                      {item.currency || 'INR'} {Number(unitPrice).toLocaleString()}
                    </span>
                    <button
                      type="button"
                      disabled={!isInStock}
                      onClick={() => openOrderDrawer(item)}
                      className="px-3.5 h-8 rounded-lg bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold transition-colors disabled:opacity-40"
                    >
                      {isInStock ? 'Place Order' : 'Out of Stock'}
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        ) : (
          <div className="p-10 text-center text-xs text-[#43606E]">
            No catalog SKUs available right now. Ask your organization admin or operator to onboard inventory.
          </div>
        )}
      </section>

      {/* Section C — My Orders & Active Shipments Ledger */}
      <section aria-label="My Orders and Active Shipments" className="bento-panel overflow-hidden">
        <div className="p-4 sm:p-5 border-b border-[#C8D4C8] flex items-center justify-between">
          <div>
            <h2 className="text-sm font-semibold text-[#0C2A3A]">My Orders &amp; Active Shipments</h2>
            <p className="text-xs text-[#43606E] mt-0.5">
              Track dispatches, view Monte Carlo P50–P95 delivery windows, cancel pending orders, or confirm receipt
            </p>
          </div>
          <span className="px-2 py-0.5 rounded-md text-[11px] font-mono bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A] tabular-nums">
            {orders.length} Orders
          </span>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left">
            <thead className="bg-[#EDF2ED] border-b border-[#C8D4C8] text-[#43606E] text-[11px] font-semibold uppercase tracking-wider">
              <tr>
                <th className="px-5 py-3">Order &amp; Item</th>
                <th className="px-5 py-3">Corridor</th>
                <th className="px-5 py-3">Dispatch &amp; ETA</th>
                <th className="px-5 py-3">Status</th>
                <th className="px-5 py-3 text-right">Customer Controls</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#DCE5DC]">
              {orders.map((order) => {
                const linkedShipment = shipmentsByOrder[order.id];
                const effectiveStatus = computeDisplayStatus(order, linkedShipment);
                const shipmentId = linkedShipment?.id || order.shipmentId;
                const trackingToken = linkedShipment?.publicTrackingToken || order.publicTrackingToken;
                const eta = shipmentId ? etaByShipment[shipmentId] : null;
                const progress = linkedShipment?.progress ?? order.shipmentProgress ?? 0;
                const partnerName = linkedShipment?.deliveryPartnerName || order.deliveryPartnerName;
                const isTerminal = effectiveStatus === 'DELIVERED' || effectiveStatus === 'CANCELLED' || effectiveStatus === 'RTO_COMPLETED';
                const canConfirmDelivery =
                  effectiveStatus === 'IN_TRANSIT' ||
                  (effectiveStatus === 'PENDING' && Boolean(shipmentId));

                return (
                  <tr key={order.id} className="hover:bg-[#EDF2ED]/70 transition-colors">
                    <td className="px-5 py-3.5">
                      <span className="font-mono text-xs font-semibold px-2 py-0.5 rounded-md bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A]">
                        {order.orderReference}
                      </span>
                      {(order.itemSku || order.itemName) && (
                        <p className="text-xs font-medium text-[#0C2A3A] mt-1">
                          {order.itemSku} · {order.itemName || 'Catalog Order'} × {order.quantity || 1}
                        </p>
                      )}
                    </td>
                    <td className="px-5 py-3.5 text-xs text-[#43606E]">
                      <span className="font-medium text-[#0C2A3A]">
                        {order.originHub || linkedShipment?.origin || 'Hub'} → {order.destinationCity || order.location}
                      </span>
                      {order.recipientName && (
                        <span className="block text-[11px] text-[#43606E] mt-0.5">
                          Recipient: {order.recipientName}
                        </span>
                      )}
                    </td>
                    <td className="px-5 py-3.5 text-xs text-[#43606E]">
                      {order.shipmentCode || linkedShipment?.shipmentCode ? (
                        <div className="space-y-1">
                          <div className="flex items-center gap-1.5">
                            <Truck size={12} className="text-[#0C2A3A]" />
                            <span className="font-mono text-xs font-semibold text-[#0C2A3A]">
                              {linkedShipment?.shipmentCode || order.shipmentCode}
                            </span>
                            {partnerName && (
                              <span className="text-[11px] text-[#43606E]">({partnerName})</span>
                            )}
                          </div>
                          <div className="flex items-center gap-2">
                            <div className="w-20 h-1.5 rounded-full bg-[#DCE5DC] overflow-hidden">
                              <div className="h-full bg-[#0C2A3A]" style={{ width: `${progress}%` }} />
                            </div>
                            <span className="font-mono text-[11px] tabular-nums">{progress}%</span>
                          </div>
                          {eta?.p50Hours !== undefined && eta?.p95Hours !== undefined && (
                            <p className="font-mono text-[11px] text-[#0C2A3A] inline-flex items-center gap-1">
                              <Clock size={11} /> ETA P50 {Number(eta.p50Hours).toFixed(1)}h – P95 {Number(eta.p95Hours).toFixed(1)}h
                            </p>
                          )}
                        </div>
                      ) : (
                        <span className="text-xs text-[#43606E]">Awaiting fleet assignment</span>
                      )}
                    </td>
                    <td className="px-5 py-3.5">
                      <StatusPill status={effectiveStatus} />
                      {effectiveStatus === 'CANCELLED' && order.cancellationReason && (
                        <p className="text-[11px] text-rose-700 mt-1 max-w-xs">
                          {order.cancellationReason}
                        </p>
                      )}
                    </td>
                    <td className="px-5 py-3.5 text-right">
                      <div className="flex justify-end flex-wrap gap-1.5">
                        {trackingToken && (
                          <a
                            href={`/track/${trackingToken}`}
                            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-[#C8D4C8] text-[#0C2A3A] hover:bg-[#E2E9E2] text-[11px] font-semibold transition-colors"
                          >
                            <ExternalLink size={12} /> Track Shipment
                          </a>
                        )}
                        {canConfirmDelivery && (
                          <button
                            type="button"
                            disabled={mutatingOrderId === order.id}
                            onClick={() => handleConfirmDelivery(order, linkedShipment)}
                            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-emerald-700 hover:bg-emerald-800 text-white text-xs font-semibold transition-colors disabled:opacity-50"
                          >
                            <CheckCircle2 size={12} /> Confirm Delivery
                          </button>
                        )}
                        {!isTerminal && linkedShipment && (effectiveStatus === 'IN_TRANSIT' || effectiveStatus === 'OUT_FOR_DELIVERY') && (
                          <button
                            type="button"
                            disabled={mutatingOrderId === order.id}
                            onClick={() => {
                              setCancelModalOrder({ order, linkedShipment });
                              setCancelReasonType(CANCELLATION_REASONS[0]);
                              setCancelReasonDetails('');
                              setCancelItemConfirmed(true);
                            }}
                            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-[#0C2A3A] bg-[#F7FAF7] text-[#0C2A3A] text-xs font-semibold hover:bg-[#0C2A3A]/10 transition-colors disabled:opacity-50"
                          >
                            <Ban size={12} /> Request Return (RTO)
                          </button>
                        )}
                        {!isTerminal && !linkedShipment && (
                          <button
                            type="button"
                            disabled={mutatingOrderId === order.id}
                            onClick={() => {
                              setCancelModalOrder({ order, linkedShipment });
                              setCancelReasonType(CANCELLATION_REASONS[0]);
                              setCancelReasonDetails('');
                              setCancelItemConfirmed(true);
                            }}
                            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] text-[#0C2A3A] text-xs font-medium hover:bg-[#E2E9E2] transition-colors disabled:opacity-50"
                          >
                            <Ban size={12} /> Cancel Order
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                );
              })}
              {orders.length === 0 && (
                <tr>
                  <td colSpan={5} className="px-6 py-12 text-center text-xs text-[#43606E]">
                    <Package size={20} className="mx-auto mb-2 text-[#43606E]" />
                    You have not placed any orders yet. Select a product from the catalog above to begin.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </section>

      {/* Section B — Customer Order Placement Modal */}
      {selectedCatalogItem && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Place Customer Order"
          className="fixed inset-0 z-50 flex items-center justify-center bg-[#0C2A3A]/55 backdrop-blur-xs p-4"
        >
          <div className="bg-[#F7FAF7] w-full max-w-lg rounded-3xl shadow-2xl border border-[#C8D4C8] overflow-hidden">
            <div className="px-6 py-4 bg-[#0C2A3A] text-[#F7FAF7] flex items-center justify-between">
              <div>
                <h2 className="text-base font-semibold">Place Order</h2>
                <p className="font-mono text-xs text-[#B8C7C0]">
                  {selectedCatalogItem.sku} — {selectedCatalogItem.name}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setSelectedCatalogItem(null)}
                aria-label="Close order modal"
                className="p-1.5 text-[#B8C7C0] hover:text-white rounded-lg hover:bg-[#143D52]"
              >
                <X size={18} />
              </button>
            </div>
            <form onSubmit={handleSubmitOrder} className="p-6 space-y-4">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div className="space-y-1">
                  <label htmlFor="cust-order-qty" className="text-xs font-medium text-[#0C2A3A]">
                    Quantity (max {selectedCatalogItem.availableQuantity}) *
                  </label>
                  <input
                    id="cust-order-qty"
                    type="number"
                    min="1"
                    max={Math.max(1, Number(selectedCatalogItem.availableQuantity ?? 1))}
                    required
                    value={orderForm.quantity}
                    onChange={(e) => setOrderForm({ ...orderForm, quantity: e.target.value })}
                    className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl font-mono text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="cust-order-dest" className="text-xs font-medium text-[#0C2A3A]">
                    Destination City *
                  </label>
                  <input
                    id="cust-order-dest"
                    list="customer-portal-hubs"
                    required
                    placeholder="e.g. Delhi"
                    value={orderForm.destinationCity}
                    onChange={(e) => setOrderForm({ ...orderForm, destinationCity: e.target.value })}
                    className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                  />
                  <datalist id="customer-portal-hubs">
                    {hubs.map((h) => (
                      <option key={h.code || h.city} value={h.city}>
                        {h.city}{h.code ? ` (${h.code})` : ''}
                      </option>
                    ))}
                  </datalist>
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div className="space-y-1">
                  <label htmlFor="cust-order-recipient" className="text-xs font-medium text-[#0C2A3A]">
                    Recipient Name *
                  </label>
                  <input
                    id="cust-order-recipient"
                    type="text"
                    required
                    placeholder="Receiver full name"
                    value={orderForm.recipientName}
                    onChange={(e) => setOrderForm({ ...orderForm, recipientName: e.target.value })}
                    className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="cust-order-phone" className="text-xs font-medium text-[#0C2A3A]">
                    Recipient Phone
                  </label>
                  <input
                    id="cust-order-phone"
                    type="text"
                    placeholder="+919820011223"
                    value={orderForm.recipientPhone}
                    onChange={(e) => setOrderForm({ ...orderForm, recipientPhone: e.target.value })}
                    className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl font-mono text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                  />
                </div>
              </div>

              <div className="space-y-1">
                <label htmlFor="cust-order-notes" className="text-xs font-medium text-[#0C2A3A]">
                  Delivery Notes
                </label>
                <textarea
                  id="cust-order-notes"
                  rows={2}
                  placeholder="Dock gate instructions or handling requirements"
                  value={orderForm.notes}
                  onChange={(e) => setOrderForm({ ...orderForm, notes: e.target.value })}
                  className="w-full p-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                />
              </div>

              <div className="pt-2 flex justify-end gap-2 border-t border-[#C8D4C8]">
                <button
                  type="button"
                  onClick={() => setSelectedCatalogItem(null)}
                  className="px-4 h-9 rounded-lg border border-[#C8D4C8] text-xs font-medium text-[#43606E] hover:bg-[#EDF2ED]"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={submittingOrder}
                  className="bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] px-5 h-9 rounded-lg text-xs font-semibold transition-colors disabled:opacity-50"
                >
                  {submittingOrder ? 'Reserving Stock...' : 'Submit Order'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Structured Order Cancellation Modal */}
      {cancelModalOrder && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Order Cancellation Modal"
          className="fixed inset-0 z-50 flex items-center justify-center bg-[#0C2A3A]/55 backdrop-blur-xs p-4"
        >
          <div className="bg-[#F7FAF7] w-full max-w-md rounded-3xl shadow-2xl border border-[#C8D4C8] overflow-hidden">
            <div className="px-6 py-4 bg-[#0C2A3A] text-[#F7FAF7] flex items-center justify-between">
              <div className="flex items-center gap-2">
                <AlertCircle size={17} />
                <div>
                  <h2 className="text-base font-semibold">Cancel Order</h2>
                  <p className="font-mono text-xs text-[#B8C7C0]">
                    {cancelModalOrder.order.orderReference}
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setCancelModalOrder(null)}
                aria-label="Close cancel modal"
                className="p-1.5 text-[#B8C7C0] hover:text-white rounded-lg hover:bg-[#143D52]"
              >
                <X size={18} />
              </button>
            </div>
            <form onSubmit={handleCancelOrder} className="p-6 space-y-4">
              <div className="bento-subcard p-3 space-y-1 text-xs">
                <p className="font-mono font-semibold text-[#0C2A3A]">
                  Order: {cancelModalOrder.order.orderReference}
                </p>
                <p className="text-[#43606E]">
                  Item: {cancelModalOrder.order.itemSku || 'ORD'} · {cancelModalOrder.order.itemName || cancelModalOrder.order.customer} × {cancelModalOrder.order.quantity || 1}
                </p>
              </div>

              <div className="space-y-1">
                <label htmlFor="cancel-reason-select" className="text-xs font-medium text-[#0C2A3A]">
                  Reason for Cancellation *
                </label>
                <select
                  id="cancel-reason-select"
                  value={cancelReasonType}
                  onChange={(e) => setCancelReasonType(e.target.value)}
                  className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-xs font-medium text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                >
                  {CANCELLATION_REASONS.map((r) => (
                    <option key={r} value={r}>{r}</option>
                  ))}
                </select>
              </div>

              <div className="space-y-1">
                <label htmlFor="cancel-reason-details" className="text-xs font-medium text-[#0C2A3A]">
                  Detailed Explanation (min 10 characters total)
                </label>
                <textarea
                  id="cancel-reason-details"
                  rows={3}
                  required={cancelReasonType === 'Other'}
                  value={cancelReasonDetails}
                  onChange={(e) => setCancelReasonDetails(e.target.value)}
                  placeholder="Provide additional context for cancellation & inventory release..."
                  className="w-full p-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                />
              </div>

              <label className="flex items-start gap-2 text-xs text-[#0C2A3A] cursor-pointer">
                <input
                  type="checkbox"
                  checked={cancelItemConfirmed}
                  onChange={(e) => setCancelItemConfirmed(e.target.checked)}
                  className="mt-0.5 accent-[#0C2A3A]"
                />
                <span>
                  I confirm cancelling {cancelModalOrder.order.quantity || 1} unit(s) of{' '}
                  {cancelModalOrder.order.itemSku || cancelModalOrder.order.orderReference} and restoring reserved stock.
                </span>
              </label>

              <div className="pt-2 flex justify-end gap-2 border-t border-[#C8D4C8]">
                <button
                  type="button"
                  onClick={() => setCancelModalOrder(null)}
                  className="px-4 h-9 rounded-lg border border-[#C8D4C8] text-xs font-medium text-[#43606E] hover:bg-[#EDF2ED]"
                >
                  Keep Order
                </button>
                <button
                  type="submit"
                  disabled={mutatingOrderId === cancelModalOrder.order.id}
                  className="bg-rose-700 hover:bg-rose-800 text-white px-5 h-9 rounded-lg text-xs font-semibold transition-colors disabled:opacity-50"
                >
                  {mutatingOrderId === cancelModalOrder.order.id ? 'Cancelling...' : 'Confirm Cancellation'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
