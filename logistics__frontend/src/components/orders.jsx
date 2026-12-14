import React, { useState, useEffect, useMemo, useCallback } from "react";
import {
  ClipboardEdit, PlusCircle, Package, MapPin,
  Search, Trash2, Edit3, X, CheckCircle2,
  ExternalLink, Printer, Clock, FileText,
  Truck, ShoppingBag, Ban
} from "lucide-react";
import { api } from '../api/client';
import { useOptionalAuth } from '../context/AuthContext';
import { useStompSubscription } from '../hooks/useStompSubscription';
import ConflictBanner from './ConflictBanner';

function StatCard({ title, value, color, icon }) {
  const accent = {
    slate: "text-[#0C2A3A]",
    green: "text-emerald-700",
    amber: "text-amber-700",
    red: "text-rose-700",
  };
  return (
    <div className="bento-panel p-4 sm:p-5 hover:border-[#9EB2A0] transition-colors flex flex-col justify-between gap-2.5">
      <div className="flex items-center justify-between gap-2">
        <p className="text-[#43606E] text-xs font-semibold uppercase tracking-wider">{title}</p>
        <div className="p-2 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl">{icon}</div>
      </div>
      <h2 className={`text-2xl font-bold tabular-nums tracking-tight ${accent[color]}`}>{value}</h2>
    </div>
  );
}

function StatusBadge({ status }) {
  const styles = {
    DELIVERED: "bg-emerald-50 text-emerald-700 border-emerald-200",
    Delivered: "bg-emerald-50 text-emerald-700 border-emerald-200",
    IN_TRANSIT: "bg-amber-50 text-amber-700 border-amber-200",
    "In Transit": "bg-amber-50 text-amber-700 border-amber-200",
    PENDING: "bg-rose-50 text-rose-700 border-rose-200",
    Pending: "bg-rose-50 text-rose-700 border-rose-200",
    CANCELLED: "bg-[#EDF2ED] text-[#43606E] border-[#C8D4C8]",
    Cancelled: "bg-[#EDF2ED] text-[#43606E] border-[#C8D4C8]",
    RTO_REQUESTED: "bg-[#EDF2ED] text-[#0C2A3A] border-[#0C2A3A]/30",
    RTO_COMPLETED: "bg-rose-50 text-rose-700 border-rose-200",
  };
  return (
    <span className={`px-2 py-0.5 rounded-md text-[11px] font-mono uppercase tracking-wide border ${styles[status] || 'bg-[#EDF2ED] text-[#43606E] border-[#C8D4C8]'}`}>
      {status}
    </span>
  );
}

function Input({ label, value, onChange, ...props }) {
  return (
    <div className="space-y-1 flex-1">
      <label className="text-xs font-medium text-[#0C2A3A]">{label}</label>
      <input
        className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 transition-all"
        value={value}
        onChange={e => onChange(e.target.value)}
        {...props}
      />
    </div>
  );
}

function DetailRow({ label, value }) {
  return (
    <div className="flex justify-between items-center py-1">
      <span className="text-xs font-medium text-[#43606E] uppercase tracking-wider">{label}</span>
      <span className="font-mono text-xs font-semibold text-[#0C2A3A]">{value}</span>
    </div>
  );
}

export default function Orders() {
  const { user } = useOptionalAuth();
  const isCustomer = user?.role === 'CUSTOMER';
  const [orders, setOrders] = useState([]);
  const [loading, setLoading] = useState(true);
  const [searchTerm, setSearchTerm] = useState("");
  const [isAddModalOpen, setIsAddModalOpen] = useState(false);
  const [selectedOrder, setSelectedOrder] = useState(null);
  const [editingId, setEditingId] = useState(null);
  const [editForm, setEditForm] = useState({});
  const [mutationAlert, setMutationAlert] = useState(null);
  const [inventoryItems, setInventoryItems] = useState([]);
  const [catalogItems, setCatalogItems] = useState([]);
  const [customerHubs, setCustomerHubs] = useState([]);
  const [vehicles, setVehicles] = useState([]);
  const [partners, setPartners] = useState([]);
  const [dispatchTarget, setDispatchTarget] = useState(null);
  const [dispatchForm, setDispatchForm] = useState({
    vehicleCode: '',
    deliveryPartnerId: '',
    shipmentCode: '',
  });
  const [cancelTarget, setCancelTarget] = useState(null);
  const [cancelReason, setCancelReason] = useState('');
  const [actionLoading, setActionLoading] = useState(false);
  const [newOrder, setNewOrder] = useState({
    orderReference: "", customer: "", location: "", status: "PENDING",
    dispatchDate: new Date().toISOString().split('T')[0],
    inventoryItemId: "", itemSku: "", itemName: "", quantity: 1
  });

  const loadCatalogAndHubs = useCallback(async () => {
    if (!isCustomer) return;
    const [catRes, hubRes] = await Promise.all([
      api.get('/api/customer/catalog').catch(() => []),
      api.get('/api/customer/hubs').catch(() => []),
    ]);
    setCatalogItems(Array.isArray(catRes) ? catRes : []);
    setCustomerHubs(Array.isArray(hubRes) ? hubRes : []);
  }, [isCustomer]);

  useEffect(() => {
    loadOrders();
    if (isCustomer) {
      loadCatalogAndHubs();
    } else {
      Promise.all([
        api.get('/api/inventory?page=0&size=100').catch(() => ({ content: [] })),
        api.get('/api/vehicles').catch(() => []),
        api.get('/api/delivery-partners?activeOnly=true').catch(() => []),
      ]).then(([invRes, vehRes, partnerRes]) => {
        setInventoryItems(invRes?.content || []);
        setVehicles(Array.isArray(vehRes) ? vehRes : []);
        setPartners(Array.isArray(partnerRes) ? partnerRes : []);
      });
    }
  }, [isCustomer, loadCatalogAndHubs]);

  const loadOrders = useCallback(async () => {
    try {
      setLoading(true);
      const data = await api.get('/api/orders?page=0&size=100');
      setOrders(data.content || []);
    } catch (e) {
      console.error('Failed to load orders', e);
    } finally {
      setLoading(false);
    }
  }, []);

  const orgId = (user?.organizationId || 'DEFAULT').toUpperCase();
  const handleOrderStream = useCallback(() => {
    loadOrders();
  }, [loadOrders]);
  useStompSubscription(`/topic/org/${orgId}/orders`, handleOrderStream, {
    enabled: Boolean(user && !isCustomer),
  });
  useStompSubscription('/user/queue/orders', handleOrderStream, {
    enabled: Boolean(user && isCustomer),
  });

  const handleCreate = async (e) => {
    e.preventDefault();
    try {
      setMutationAlert(null);
      const dispatchDateIso = newOrder.dispatchDate
        ? (newOrder.dispatchDate.includes('T')
            ? new Date(newOrder.dispatchDate).toISOString()
            : new Date(`${newOrder.dispatchDate}T00:00:00Z`).toISOString())
        : new Date().toISOString();
      const payload = {
        orderReference: newOrder.orderReference,
        customer: newOrder.customer,
        location: newOrder.location,
        destinationCity: newOrder.location,
        status: newOrder.status,
        dispatchDate: dispatchDateIso,
        ...(newOrder.inventoryItemId
          ? {
              inventoryItemId: Number(newOrder.inventoryItemId),
              itemSku: newOrder.itemSku || undefined,
              itemName: newOrder.itemName || undefined,
              quantity: Math.max(1, Number(newOrder.quantity) || 1),
            }
          : {}),
      };
      await api.post(isCustomer ? '/api/customer/orders' : '/api/orders', payload);
      setIsAddModalOpen(false);
      setNewOrder({
        orderReference: "", customer: "", location: "", status: "PENDING",
        dispatchDate: new Date().toISOString().split('T')[0],
        inventoryItemId: "", itemSku: "", itemName: "", quantity: 1
      });
      await Promise.all([loadOrders(), loadCatalogAndHubs()]);
    } catch (e) {
      setMutationAlert({
        isConflict: e?.status === 409,
        message: e?.response?.data?.message || e?.message || 'Failed to create order.',
      });
    }
  };

  const openOrderModalForCatalog = (item) => {
    setMutationAlert(null);
    setNewOrder({
      orderReference: `ORD-${Date.now().toString().slice(-6)}`,
      customer: user?.email ? user.email.split('@')[0] : '',
      location: customerHubs[0]?.city || '',
      status: 'PENDING',
      dispatchDate: new Date().toISOString().split('T')[0],
      inventoryItemId: String(item.id),
      itemSku: item.sku || '',
      itemName: item.name || '',
      quantity: 1,
    });
    setIsAddModalOpen(true);
  };

  const handleDispatchSubmit = async (e) => {
    e.preventDefault();
    if (!dispatchTarget) return;
    setActionLoading(true);
    try {
      setMutationAlert(null);
      await api.post(`/api/orders/${dispatchTarget.id}/dispatch`, {
        vehicleCode: dispatchForm.vehicleCode || null,
        deliveryPartnerId: dispatchForm.deliveryPartnerId ? Number(dispatchForm.deliveryPartnerId) : null,
        shipmentCode: dispatchForm.shipmentCode?.trim() || null,
        version: dispatchTarget.version,
      });
      setDispatchTarget(null);
      setDispatchForm({ vehicleCode: '', deliveryPartnerId: '', shipmentCode: '' });
      await loadOrders();
    } catch (err) {
      setMutationAlert({
        isConflict: err?.status === 409,
        message: err?.response?.data?.message || err?.message || 'Failed to dispatch order.',
      });
    } finally {
      setActionLoading(false);
    }
  };

  const completeRto = async (order) => {
  const shipmentId = order.shipmentId;
  if (!shipmentId) return;
  setActionLoading(true);
  try {
    setMutationAlert(null);
    const res = await api.post(`/api/shipments/${shipmentId}/rto/complete`, null, {
      params: order.version !== undefined && order.version !== null ? { version: order.version } : {},
    });
    await loadOrders();
    if (res && res.data) {
      setSelectedOrder(res.data);
    }
  } catch (err) {
    setMutationAlert({
      isConflict: err?.status === 409,
      message: err?.message || 'Failed to complete RTO.',
    });
  } finally {
    setActionLoading(false);
  }
};

const handleCancelSubmit = async (e) => {
    e.preventDefault();
    if (!cancelTarget) return;
    setActionLoading(true);
    try {
      setMutationAlert(null);
      const url = isCustomer
        ? `/api/customer/orders/${cancelTarget.id}/cancel`
        : `/api/orders/${cancelTarget.id}/cancel`;
      await api.post(url, {
        reason: cancelReason.trim() || 'Cancelled by user',
        version: cancelTarget.version,
      });
      setCancelTarget(null);
      setCancelReason('');
      await Promise.all([loadOrders(), loadCatalogAndHubs()]);
    } catch (err) {
      setMutationAlert({
        isConflict: err?.status === 409,
        message: err?.response?.data?.message || err?.message || 'Failed to cancel order.',
      });
    } finally {
      setActionLoading(false);
    }
  };

  const handleConfirmDelivery = async (order) => {
    setActionLoading(true);
    try {
      setMutationAlert(null);
      const url = isCustomer
        ? `/api/customer/orders/${order.id}/confirm-delivery`
        : `/api/orders/${order.id}/confirm-delivery`;
      await api.post(url, null, {
        params: order.version !== undefined && order.version !== null ? { version: order.version } : undefined,
      });
      await loadOrders();
    } catch (err) {
      setMutationAlert({
        isConflict: err?.status === 409,
        message: err?.response?.data?.message || err?.message || 'Failed to confirm delivery.',
      });
    } finally {
      setActionLoading(false);
    }
  };

  const startEdit = (order) => {
    setMutationAlert(null);
    setEditingId(order.id);
    setEditForm({
      ...order,
      status: order.status,
      dispatchDate: order.dispatchDate ? String(order.dispatchDate).slice(0, 10) : '',
    });
  };

  const saveEdit = async () => {
    try {
      setMutationAlert(null);
      await api.patch(`/api/orders/${editingId}/status`, {
        status: editForm.status,
        ...(editForm.version !== undefined && editForm.version !== null
          ? { version: editForm.version }
          : {}),
      });
      setEditingId(null);
      setEditForm({});
      await loadOrders();
    } catch (e) {
      setMutationAlert({
        isConflict: e?.status === 409,
        message:
          e?.status === 409
            ? e.message || 'Order was modified concurrently. Refresh latest state and retry.'
            : e?.message || 'Failed to update order.',
      });
    }
  };

  const handleDelete = async (order) => {
    if (window.confirm("Delete this transaction from history?")) {
      try {
        setMutationAlert(null);
        await api.del(`/api/orders/${order.id}`, {
          params: order.version !== undefined && order.version !== null ? { version: order.version } : undefined,
        });
        await loadOrders();
      } catch (e) {
        setMutationAlert({
          isConflict: e?.status === 409,
          message: e?.message || 'Failed to delete order.',
        });
      }
    }
  };

  const stats = useMemo(() => ({
    total: orders.length,
    delivered: orders.filter(o => o.status === "DELIVERED").length,
    transit: orders.filter(o => o.status === "IN_TRANSIT").length,
    pending: orders.filter(o => o.status === "PENDING").length,
    rtoRequested: orders.filter(o => o.status === "RTO_REQUESTED").length,
    rtoCompleted: orders.filter(o => o.status === "RTO_COMPLETED").length,
  }), [orders]);

  const filteredOrders = useMemo(() => orders.filter(o =>
    o.orderReference?.toLowerCase().includes(searchTerm.toLowerCase()) ||
    o.customer?.toLowerCase().includes(searchTerm.toLowerCase())
  ), [searchTerm, orders]);

  if (loading) {
    return (
      <div className="w-full space-y-3">
        <div className="bento-panel p-4 sm:p-5 py-10 text-center text-xs font-semibold uppercase tracking-wider text-[#43606E]">
          Loading orders...
        </div>
      </div>
    );
  }

  return (
    <div className="w-full space-y-3">
      <ConflictBanner
        alert={mutationAlert}
        onReload={() => {
          setEditingId(null);
          setEditForm({});
          setMutationAlert(null);
          loadOrders();
        }}
        onDismiss={() => setMutationAlert(null)}
      />

      <div className="bento-panel p-4 sm:p-5 flex flex-col sm:flex-row justify-between items-start sm:items-center gap-4">
        <div className="flex items-center gap-3.5">
          <div className="w-11 h-11 bg-[#0C2A3A] rounded-2xl text-[#E2E9E2] flex items-center justify-center shrink-0 shadow-sm">
            <ClipboardEdit size={19} />
          </div>
          <div>
            <h1 className="text-xl font-semibold tracking-tight text-[#0C2A3A]">Order Ledger</h1>
            <p className="text-xs text-[#43606E] mt-0.5">Transaction tracking & atomic stock reservations</p>
          </div>
        </div>
        <button
          type="button"
          onClick={() => setIsAddModalOpen(true)}
          className="inline-flex items-center gap-1.5 bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] px-4 h-9 rounded-lg text-xs font-semibold transition-colors shadow-xs"
        >
          <PlusCircle size={15} />
          <span>{isCustomer ? 'Place Order' : 'Add New Dispatch'}</span>
        </button>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
        <StatCard title="Total Volume" value={stats.total} color="slate" icon={<Package size={16} className="text-[#0C2A3A]"/>} />
        <StatCard title="Successful" value={stats.delivered} color="green" icon={<CheckCircle2 size={16} className="text-emerald-600"/>} />
        <StatCard title="On Route" value={stats.transit} color="amber" icon={<Clock size={16} className="text-amber-600"/>} />
        <StatCard title="Awaiting" value={stats.pending} color="red" icon={<X size={16} className="text-rose-600"/>} />
        <StatCard title="RTO Requested" value={stats.rtoRequested} color="amber" icon={<Truck size={16} className="text-amber-600"/>} />
      </div>

      {isCustomer && catalogItems.length > 0 && (
        <div className="bento-panel p-4 sm:p-5 space-y-3">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 pb-2 border-b border-[#DCE5DC]">
            <div className="flex items-center gap-2">
              <ShoppingBag size={16} className="text-[#0C2A3A]" />
              <div>
                <h2 className="text-sm font-semibold text-[#0C2A3A]">Available Catalog &amp; Instant Ordering</h2>
                <p className="text-xs text-[#43606E]">Select a verified warehouse SKU to place a reserved shipment order</p>
              </div>
            </div>
            <span className="px-2 py-0.5 rounded-md text-[11px] font-mono bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A]">
              {catalogItems.length} Products
            </span>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
            {catalogItems.map((item) => {
              const avail = Number(item.availableQuantity ?? 0);
              const outOfStock = avail <= 0;
              return (
                <div key={item.id} className="bento-subcard p-4 flex flex-col justify-between gap-3">
                  <div className="space-y-1.5">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-mono text-[11px] font-semibold px-2 py-0.5 rounded-md bg-[#E2E9E2] border border-[#C8D4C8] text-[#0C2A3A]">
                        {item.sku}
                      </span>
                      <span className={`px-2 py-0.5 rounded-md text-[10px] font-mono uppercase border ${
                        outOfStock
                          ? 'bg-rose-50 text-rose-700 border-rose-200'
                          : 'bg-emerald-50 text-emerald-700 border-emerald-200'
                      }`}>
                        {avail} in stock
                      </span>
                    </div>
                    <h3 className="text-sm font-semibold text-[#0C2A3A] leading-snug">{item.name}</h3>
                    <p className="text-xs text-[#43606E]">
                      {[item.brand, item.variant].filter(Boolean).join(' · ') || item.category}
                    </p>
                    <p className="text-[11px] text-[#43606E] inline-flex items-center gap-1">
                      <MapPin size={11} /> {item.warehouse} ({item.location})
                    </p>
                  </div>

                  <div className="flex items-center justify-between gap-2 pt-2 border-t border-[#DCE5DC]">
                    <span className="font-mono text-sm font-bold text-[#0C2A3A]">
                      {item.currency || 'INR'} {Number(item.price || 0).toLocaleString()}
                    </span>
                    <button
                      type="button"
                      disabled={outOfStock}
                      onClick={() => openOrderModalForCatalog(item)}
                      className="px-3 h-8 rounded-lg bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold transition-colors disabled:opacity-40"
                    >
                      {outOfStock ? 'Unavailable' : 'Order Item'}
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      )}

      <div className="bento-panel overflow-hidden">
        <div className="p-4 sm:p-5 border-b border-[#C8D4C8] flex flex-col sm:flex-row justify-between sm:items-center gap-4">
          <div className="flex items-center gap-2">
            <h2 className="font-semibold text-[#0C2A3A] text-sm">Recent Dispatches</h2>
            <span className="px-2 py-0.5 rounded-md text-[11px] font-mono font-medium bg-[#EDF2ED] text-[#0C2A3A] border border-[#C8D4C8] tabular-nums">
              {filteredOrders.length}
            </span>
          </div>
          <div className="relative w-full sm:w-72">
            <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 text-[#43606E]" size={15} />
            <input
              type="text"
              placeholder="Search order reference or client..."
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              className="w-full h-9 pl-9 pr-4 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 transition-all placeholder:text-[#43606E]"
            />
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left">
            <thead className="bg-[#EDF2ED] border-y border-[#C8D4C8] text-[#43606E] text-[11px] font-semibold uppercase tracking-wider">
              <tr>
                <th className="px-5 py-3">Order Reference</th>
                <th className="px-5 py-3">Client Entity</th>
                <th className="px-5 py-3">Hub Location</th>
                <th className="px-5 py-3">Dispatch Date</th>
                <th className="px-5 py-3">Status</th>
                <th className="px-5 py-3 text-right">Operations</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#DCE5DC]">
              {filteredOrders.map((order) => (
                <tr key={order.id} className={`transition-colors ${editingId === order.id ? 'bg-[#E2E9E2]/60' : 'hover:bg-[#EDF2ED]/70'}`}>
                  <td className="px-5 py-3.5">
                    {editingId === order.id ? (
                      <input value={editForm.orderReference} onChange={e => setEditForm({...editForm, orderReference: e.target.value})} className="w-28 h-8 px-2.5 border border-[#0C2A3A]/40 text-[#0C2A3A] rounded-xl bg-white font-mono text-xs font-semibold" />
                    ) : (
                      <span className="font-mono text-xs font-semibold bg-[#EDF2ED] text-[#0C2A3A] px-2 py-0.5 rounded-md border border-[#C8D4C8]">
                        {order.orderReference}
                      </span>
                    )}
                  </td>
                  <td className="px-5 py-3.5">
                    {editingId === order.id ? (
                      <input value={editForm.customer} onChange={e => setEditForm({...editForm, customer: e.target.value})} className="w-full h-8 px-2.5 border border-[#0C2A3A]/40 rounded-xl bg-white text-[#0C2A3A] text-sm" />
                    ) : (
                      <div className="flex items-center gap-2.5">
                        <div className="p-1.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-full text-[#0C2A3A]"><Package size={13}/></div>
                        <div>
                          <span className="font-medium text-[#0C2A3A] text-sm block">{order.customer}</span>
                          {(order.itemSku || order.itemName) && (
                            <span className="font-mono text-[11px] text-[#43606E] block">
                              {order.itemSku || 'ITEM'}{order.itemName ? ` · ${order.itemName}` : ''} × {order.quantity || 1}
                            </span>
                          )}
                        </div>
                      </div>
                    )}
                  </td>
                  <td className="px-5 py-3.5">
                    {editingId === order.id ? (
                      <input value={editForm.location} onChange={e => setEditForm({...editForm, location: e.target.value})} className="w-full h-8 px-2.5 border border-[#0C2A3A]/40 rounded-xl bg-white text-[#0C2A3A] text-xs" />
                    ) : (
                      <div className="flex items-center gap-1.5 text-[#43606E] text-xs font-medium">
                        <MapPin size={13} className="text-[#43606E]" />
                        <span>{order.location}</span>
                      </div>
                    )}
                  </td>
                  <td className="px-5 py-3.5">
                    {editingId === order.id ? (
                      <input type="date" value={editForm.dispatchDate} onChange={e => setEditForm({...editForm, dispatchDate: e.target.value})} className="h-8 px-2.5 border border-[#0C2A3A]/40 rounded-xl bg-white text-[#0C2A3A] text-xs" style={{ colorScheme: "light" }}/>
                    ) : (
                      <span className="font-mono text-xs text-[#43606E] tabular-nums">{order.dispatchDate ? String(order.dispatchDate).slice(0, 10) : '—'}</span>
                    )}
                  </td>
                  <td className="px-5 py-3.5">
                    {editingId === order.id ? (
                      <select value={editForm.status} onChange={e => setEditForm({...editForm, status: e.target.value})} className="h-8 px-2.5 border border-[#0C2A3A]/40 rounded-lg bg-white text-xs text-[#0C2A3A] font-medium">
                        <option>PENDING</option>
                        <option>IN_TRANSIT</option>
                        <option>DELIVERED</option>
                        <option>CANCELLED</option>
                      </select>
                    ) : (
                      <div className="space-y-1">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <StatusBadge status={order.status} />
                          {order.shipmentCode && (
                            <span className="px-2 py-0.5 rounded-md text-[10px] font-mono bg-[#EDF2ED] text-[#0C2A3A] border border-[#C8D4C8]">
                              {order.shipmentCode}{order.deliveryPartnerName ? ` · ${order.deliveryPartnerName}` : ''}
                            </span>
                          )}
                          {order.reservationState && order.reservationState !== 'NONE' && (
                            <span className="px-2 py-0.5 rounded-md text-[10px] font-mono uppercase tracking-wide border bg-[#0C2A3A]/10 text-[#0C2A3A] border-[#0C2A3A]/20">
                              {order.reservationState}
                            </span>
                          )}
                          {order.version !== undefined && order.version !== null && (
                            <span className="px-2 py-0.5 rounded-md text-[10px] font-mono bg-[#EDF2ED] text-[#43606E] border border-[#C8D4C8]">
                              v{order.version}
                            </span>
                          )}
                        </div>
                        {order.status === 'CANCELLED' && order.cancellationReason && (
                          <span
                            title={order.cancellationReason}
                            className="inline-block px-2 py-0.5 rounded-md text-[11px] bg-rose-50 text-rose-700 border border-rose-200 max-w-xs truncate"
                          >
                            {order.cancelledByRole ? `${order.cancelledByRole}: ` : ''}{order.cancellationReason}
                          </span>
                        )}
                      </div>
                    )}
                  </td>
                  <td className="px-5 py-3.5 text-right">
                    <div className="flex justify-end flex-wrap gap-1.5">
{order.shipmentId && order.status === 'RTO_REQUESTED' && (
  <button type="button" onClick={(e) => { e.stopPropagation(); completeRto(order); }} className="p-1.5 rounded-lg bg-[#0C2A3A] text-[#E2E9E2] hover:bg-[#16445C] shadow-xs text-xs font-medium transition-colors" title="Complete RTO">
    <Truck size={14} className="-rotate-90" /> Complete RTO
  </button>
)}
                      {editingId === order.id ? (
                        <>
                          <button type="button" onClick={saveEdit} className="p-1.5 bg-[#0C2A3A] text-[#F7FAF7] rounded-lg hover:bg-[#16445C] transition-colors"><CheckCircle2 size={15}/></button>
                          <button type="button" onClick={() => setEditingId(null)} className="p-1.5 bg-[#EDF2ED] border border-[#C8D4C8] text-[#43606E] rounded-lg hover:bg-[#E2E9E2] transition-colors"><X size={15}/></button>
                        </>
                      ) : (
                        <>
                          {!isCustomer && (order.status === 'PENDING' || order.status === 'CONFIRMED') && !order.shipmentId && (
                            <>
                              <button
                                type="button"
                                onClick={() => {
                                  setDispatchTarget(order);
                                  setDispatchForm({
                                    vehicleCode: vehicles[0]?.vehicleCode || '',
                                    deliveryPartnerId: partners[0]?.id ? String(partners[0].id) : '',
                                    shipmentCode: `SHP-${order.orderReference}`,
                                  });
                                }}
                                className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold transition-colors"
                              >
                                <Truck size={12} /> Dispatch
                              </button>
                              <a
                                href={`/shipments?orderId=${order.id}&orderRef=${encodeURIComponent(order.orderReference)}&origin=${encodeURIComponent(order.originHub || order.location || '')}&destination=${encodeURIComponent(order.destinationCity || order.location || '')}`}
                                title="Open Shipment Dispatch Form pre-filled with this order"
                                className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] text-[#0C2A3A] hover:bg-[#0C2A3A] hover:text-[#F7FAF7] text-xs font-medium transition-colors"
                              >
                                <ExternalLink size={12} /> Shipments Form
                              </a>
                            </>
                          )}
                          {(order.status === 'IN_TRANSIT' || order.status === 'CONFIRMED') && (
                            <button
                              type="button"
                              disabled={actionLoading}
                              onClick={() => handleConfirmDelivery(order)}
                              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-emerald-700 hover:bg-emerald-800 text-white text-xs font-semibold transition-colors disabled:opacity-50"
                            >
                              <CheckCircle2 size={12} /> Confirm Delivery
                            </button>
                          )}
                          {order.publicTrackingToken && (
                            <a
                              href={`/track/${order.publicTrackingToken}`}
                              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] text-[#0C2A3A] hover:bg-[#0C2A3A] hover:text-[#F7FAF7] text-xs font-medium transition-colors"
                            >
                              <ExternalLink size={12} /> Track
                            </a>
                          )}
                          {(order.status === 'PENDING' || order.status === 'CONFIRMED' || order.status === 'IN_TRANSIT') && (
                            <button
                              type="button"
                              onClick={() => {
                                setCancelTarget(order);
                                setCancelReason('');
                              }}
                              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-rose-200 bg-rose-50 text-rose-700 hover:bg-rose-100 text-xs font-medium transition-colors"
                            >
                              <Ban size={12} /> Cancel
                            </button>
                          )}
                          <button type="button" onClick={() => setSelectedOrder(order)} className="px-3 py-1 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] text-[#0C2A3A] hover:bg-[#0C2A3A] hover:text-[#F7FAF7] hover:border-[#0C2A3A] transition-colors font-medium text-xs">View</button>
                          {!isCustomer && (
                            <>
                              <button type="button" onClick={() => startEdit(order)} className="p-1.5 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] text-[#43606E] hover:text-[#0C2A3A] hover:border-[#0C2A3A] hover:bg-[#E2E9E2] transition-colors" title="Edit Order"><Edit3 size={15}/></button>
                              <button type="button" onClick={() => handleDelete(order)} className="p-1.5 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] text-[#43606E] hover:text-rose-600 hover:border-rose-200 hover:bg-rose-50 transition-colors" title="Delete Order"><Trash2 size={15}/></button>
                            </>
                          )}
                        </>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
              {filteredOrders.length === 0 && (
                <tr>
                  <td colSpan={6} className="px-6 py-14 text-center enterprise-grid-bg bg-[#EDF2ED]/70">
                    <div className="inline-flex flex-col items-center">
                      <div className="w-11 h-11 rounded-2xl bg-[#0C2A3A] flex items-center justify-center text-[#E2E9E2] mb-2 shadow-xs">
                        <ClipboardEdit size={18} />
                      </div>
                      <p className="text-sm font-medium text-[#0C2A3A]">No orders found in the ledger</p>
                      <p className="text-xs text-[#43606E] mt-0.5">Create a new dispatch or adjust your search filter.</p>
                    </div>
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      {isAddModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0C2A3A]/50 backdrop-blur-xs p-4">
          <div className="bg-[#F7FAF7] w-full max-w-lg rounded-3xl shadow-2xl border border-[#C8D4C8] overflow-hidden">
            <div className="px-6 py-4 border-b border-[#164258] flex justify-between items-center bg-[#0C2A3A] text-[#F7FAF7]">
              <h2 className="text-base font-semibold">Initiate Dispatch</h2>
              <button type="button" onClick={() => setIsAddModalOpen(false)} className="p-1.5 text-[#B8C7C0] hover:text-white hover:bg-[#143D52] rounded-lg transition-colors"><X size={18}/></button>
            </div>
            <form onSubmit={handleCreate} className="p-6 space-y-4">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <Input label="Order ID" placeholder="ORD-XXXX" value={newOrder.orderReference} onChange={v => setNewOrder({...newOrder, orderReference: v})} required />
                <div className="space-y-1 flex-1">
                  <label className="text-xs font-medium text-[#0C2A3A]">Destination City *</label>
                  <input
                    list="customer-hub-cities"
                    className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 transition-all"
                    placeholder="e.g. Mumbai"
                    value={newOrder.location}
                    onChange={e => setNewOrder({...newOrder, location: e.target.value})}
                    required
                  />
                  <datalist id="customer-hub-cities">
                    {customerHubs.map((hub) => (
                      <option key={hub.code || hub.city} value={hub.city}>
                        {hub.city}{hub.code ? ` (${hub.code})` : ''}
                      </option>
                    ))}
                  </datalist>
                </div>
              </div>
              <Input label="Customer Entity" placeholder="Legal Name" value={newOrder.customer} onChange={v => setNewOrder({...newOrder, customer: v})} required />
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                {!isCustomer && (
                  <div className="space-y-1">
                    <label className="text-xs font-medium text-[#0C2A3A]">Initial Status</label>
                    <select
                      className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                      value={newOrder.status}
                      onChange={e => setNewOrder({...newOrder, status: e.target.value})}
                    >
                      <option>PENDING</option>
                      <option>IN_TRANSIT</option>
                      <option>DELIVERED</option>
                      <option>CANCELLED</option>
                    </select>
                  </div>
                )}
                <Input label="Date" type="date" value={newOrder.dispatchDate} onChange={v => setNewOrder({...newOrder, dispatchDate: v})} required />
              </div>
              {((isCustomer && catalogItems.length > 0) || (!isCustomer && inventoryItems.length > 0)) && (
                <div className="grid grid-cols-3 gap-4">
                  <div className="col-span-2 space-y-1">
                    <label className="text-xs font-medium text-[#0C2A3A]">
                      {isCustomer ? 'Catalog Product (Reserves Stock)' : 'Reserve SKU (Optional)'}
                    </label>
                    <select
                      className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                      value={newOrder.inventoryItemId}
                      onChange={e => {
                        const list = isCustomer ? catalogItems : inventoryItems;
                        const found = list.find((inv) => String(inv.id) === e.target.value);
                        setNewOrder({
                          ...newOrder,
                          inventoryItemId: e.target.value,
                          itemSku: found?.sku || '',
                          itemName: found?.name || '',
                        });
                      }}
                    >
                      <option value="">No inventory reservation</option>
                      {(isCustomer ? catalogItems : inventoryItems).map((inv) => (
                        <option key={inv.id} value={inv.id}>
                          {inv.sku} — {inv.name} (avail: {inv.availableQuantity ?? inv.stock})
                        </option>
                      ))}
                    </select>
                  </div>
                  <Input
                    label="Qty"
                    type="number"
                    min="1"
                    value={newOrder.quantity}
                    onChange={v => setNewOrder({ ...newOrder, quantity: Math.max(1, parseInt(v, 10) || 1) })}
                  />
                </div>
              )}
              <div className="pt-2 flex justify-end gap-2 border-t border-[#C8D4C8]">
                <button type="button" onClick={() => setIsAddModalOpen(false)} className="px-4 h-9 rounded-lg border border-[#C8D4C8] text-xs font-medium text-[#43606E] hover:bg-[#EDF2ED]">Cancel</button>
                <button type="submit" className="bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] px-5 h-9 rounded-lg font-semibold text-xs transition-colors">Deploy Transaction</button>
              </div>
            </form>
          </div>
        </div>
      )}

      {selectedOrder && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0C2A3A]/50 backdrop-blur-xs p-4">
          <div className="bg-[#F7FAF7] w-full max-w-md rounded-3xl shadow-2xl border border-[#C8D4C8] overflow-hidden">
            <div className="px-6 py-5 bg-[#0C2A3A] text-[#F7FAF7] flex items-center justify-between">
              <div className="flex items-center gap-3">
                <div className="w-10 h-10 rounded-2xl bg-[#E2E9E2] text-[#0C2A3A] flex items-center justify-center"><FileText size={18} /></div>
                <div>
                  <h2 className="text-base font-semibold">Dispatch Slip</h2>
                  <p className="font-mono text-xs text-[#B8C7C0]">{selectedOrder.orderReference}</p>
                </div>
              </div>
              <button type="button" onClick={() => setSelectedOrder(null)} className="p-1.5 text-[#B8C7C0] hover:text-white rounded-lg hover:bg-[#143D52]"><X size={18}/></button>
            </div>
            <div className="p-6 space-y-4">
              <div className="divide-y divide-[#DCE5DC] border-b border-[#C8D4C8] pb-3">
                <DetailRow label="Consignee" value={selectedOrder.customer} />
                {(selectedOrder.itemSku || selectedOrder.itemName) && (
                  <DetailRow label="Catalog Item" value={`${selectedOrder.itemSku || ''} ${selectedOrder.itemName || ''} × ${selectedOrder.quantity || 1}`.trim()} />
                )}
                <DetailRow label="Destination" value={selectedOrder.destinationCity || selectedOrder.location} />
                <DetailRow label="Timestamp" value={selectedOrder.dispatchDate} />
                <DetailRow label="System Status" value={selectedOrder.status} />
                {selectedOrder.shipmentCode && (
                  <DetailRow label="Shipment" value={`${selectedOrder.shipmentCode} (${selectedOrder.shipmentProgress ?? 0}%)`} />
                )}
                {selectedOrder.deliveryPartnerName && (
                  <DetailRow label="Delivery Partner" value={selectedOrder.deliveryPartnerName} />
                )}
                {selectedOrder.reservationState && selectedOrder.reservationState !== 'NONE' && (
                  <DetailRow label="Reservation" value={selectedOrder.reservationState} />
                )}
                {selectedOrder.cancellationReason && (
                  <DetailRow label="Cancellation" value={selectedOrder.cancellationReason} />
                )}
              </div>
              <div className="flex gap-2.5">
                <button type="button" onClick={() => window.print()} className="flex-1 inline-flex items-center justify-center gap-1.5 border border-[#C8D4C8] bg-[#EDF2ED] text-[#0C2A3A] h-9 rounded-lg font-medium text-xs hover:bg-[#E2E9E2]"><Printer size={14}/> Print Slip</button>
                {selectedOrder.publicTrackingToken ? (
                  <a href={`/track/${selectedOrder.publicTrackingToken}`} className="flex-1 inline-flex items-center justify-center gap-1.5 bg-[#0C2A3A] text-[#F7FAF7] h-9 rounded-lg font-semibold text-xs hover:bg-[#16445C]"><ExternalLink size={14}/> Track Live</a>
                ) : (
                  <a href="/shipments" className="flex-1 inline-flex items-center justify-center gap-1.5 bg-[#0C2A3A] text-[#F7FAF7] h-9 rounded-lg font-semibold text-xs hover:bg-[#16445C]"><ExternalLink size={14}/> Shipments</a>
                )}
              </div>
            </div>
          </div>
        </div>
      )}

      {dispatchTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0C2A3A]/50 backdrop-blur-xs p-4">
          <div className="bg-[#F7FAF7] w-full max-w-md rounded-3xl shadow-2xl border border-[#C8D4C8] overflow-hidden">
            <div className="px-6 py-4 border-b border-[#164258] flex justify-between items-center bg-[#0C2A3A] text-[#F7FAF7]">
              <div>
                <h2 className="text-base font-semibold">Dispatch Customer Order</h2>
                <p className="font-mono text-xs text-[#B8C7C0]">{dispatchTarget.orderReference} → {dispatchTarget.destinationCity || dispatchTarget.location}</p>
              </div>
              <button type="button" onClick={() => setDispatchTarget(null)} className="p-1.5 text-[#B8C7C0] hover:text-white hover:bg-[#143D52] rounded-lg transition-colors"><X size={18}/></button>
            </div>
            <form onSubmit={handleDispatchSubmit} className="p-6 space-y-4">
              <div className="space-y-1">
                <label className="text-xs font-medium text-[#0C2A3A]">Shipment Code</label>
                <input
                  type="text"
                  value={dispatchForm.shipmentCode}
                  onChange={e => setDispatchForm({ ...dispatchForm, shipmentCode: e.target.value.toUpperCase() })}
                  placeholder={`SHP-${dispatchTarget.orderReference}`}
                  className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl font-mono text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                />
              </div>
              <div className="space-y-1">
                <label className="text-xs font-medium text-[#0C2A3A]">Assign Fleet Truck</label>
                <select
                  value={dispatchForm.vehicleCode}
                  onChange={e => setDispatchForm({ ...dispatchForm, vehicleCode: e.target.value })}
                  className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl font-mono text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                >
                  <option value="">Unassigned / Partner Carrier Only</option>
                  {vehicles.map((v) => (
                    <option key={v.vehicleCode} value={v.vehicleCode}>
                      {v.vehicleCode} — {v.driverName} ({v.status})
                    </option>
                  ))}
                </select>
              </div>
              <div className="space-y-1">
                <label className="text-xs font-medium text-[#0C2A3A]">Delivery Partner</label>
                <select
                  value={dispatchForm.deliveryPartnerId}
                  onChange={e => setDispatchForm({ ...dispatchForm, deliveryPartnerId: e.target.value })}
                  className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                >
                  <option value="">In-House Fleet</option>
                  {partners.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.name} ({p.serviceTier})
                    </option>
                  ))}
                </select>
              </div>
              <div className="pt-2 flex justify-end gap-2 border-t border-[#C8D4C8]">
                <button type="button" onClick={() => setDispatchTarget(null)} className="px-4 h-9 rounded-lg border border-[#C8D4C8] text-xs font-medium text-[#43606E] hover:bg-[#EDF2ED]">Close</button>
                <button type="submit" disabled={actionLoading} className="bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] px-5 h-9 rounded-lg font-semibold text-xs transition-colors disabled:opacity-50">
                  {actionLoading ? 'Dispatching...' : 'Confirm Dispatch'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {cancelTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0C2A3A]/50 backdrop-blur-xs p-4">
          <div className="bg-[#F7FAF7] w-full max-w-md rounded-3xl shadow-2xl border border-[#C8D4C8] overflow-hidden">
            <div className="px-6 py-4 border-b border-[#164258] flex justify-between items-center bg-[#0C2A3A] text-[#F7FAF7]">
              <div>
                <h2 className="text-base font-semibold">Cancel Order</h2>
                <p className="font-mono text-xs text-[#B8C7C0]">{cancelTarget.orderReference}</p>
              </div>
              <button type="button" onClick={() => setCancelTarget(null)} className="p-1.5 text-[#B8C7C0] hover:text-white hover:bg-[#143D52] rounded-lg transition-colors"><X size={18}/></button>
            </div>
            <form onSubmit={handleCancelSubmit} className="p-6 space-y-4">
              <div className="space-y-1">
                <label className="text-xs font-medium text-[#0C2A3A]">Cancellation Reason *</label>
                <textarea
                  required
                  rows={3}
                  value={cancelReason}
                  onChange={e => setCancelReason(e.target.value)}
                  placeholder="Provide reason for cancellation (reserved stock will be released automatically)"
                  className="w-full p-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                />
              </div>
              <div className="pt-2 flex justify-end gap-2 border-t border-[#C8D4C8]">
                <button type="button" onClick={() => setCancelTarget(null)} className="px-4 h-9 rounded-lg border border-[#C8D4C8] text-xs font-medium text-[#43606E] hover:bg-[#EDF2ED]">Keep Order</button>
                <button type="submit" disabled={actionLoading} className="bg-rose-700 hover:bg-rose-800 text-white px-5 h-9 rounded-lg font-semibold text-xs transition-colors disabled:opacity-50">
                  {actionLoading ? 'Cancelling...' : 'Confirm Cancellation'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
