import React, { useState, useEffect, useMemo, useCallback } from "react";
import {
  ClipboardEdit, PlusCircle, Package, MapPin,
  Search, Trash2, Edit3, X, CheckCircle2,
  ExternalLink, Printer, Clock, FileText
} from "lucide-react";
import { api } from '../api/client';
import { useOptionalAuth } from '../context/AuthContext';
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
  };
  return (
    <span className={`px-2.5 py-0.5 rounded-full text-[11px] font-semibold uppercase tracking-wide border ${styles[status] || 'bg-[#EDF2ED] text-[#43606E] border-[#C8D4C8]'}`}>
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
  const [newOrder, setNewOrder] = useState({
    orderReference: "", customer: "", location: "", status: "PENDING",
    dispatchDate: new Date().toISOString().split('T')[0],
    inventoryItemId: "", quantity: 1
  });

  useEffect(() => {
    loadOrders();
    if (!isCustomer) {
      api.get('/api/inventory?page=0&size=100')
        .then((res) => setInventoryItems(res?.content || []))
        .catch(() => {});
    }
  }, [isCustomer]);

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
        status: newOrder.status,
        dispatchDate: dispatchDateIso,
        ...(!isCustomer && newOrder.inventoryItemId
          ? {
              items: [
                {
                  inventoryItemId: Number(newOrder.inventoryItemId),
                  quantity: Math.max(1, Number(newOrder.quantity) || 1),
                },
              ],
            }
          : {}),
      };
      await api.post(isCustomer ? '/api/customer/orders' : '/api/orders', payload);
      setIsAddModalOpen(false);
      setNewOrder({
        orderReference: "", customer: "", location: "", status: "PENDING",
        dispatchDate: new Date().toISOString().split('T')[0],
        inventoryItemId: "", quantity: 1
      });
      await loadOrders();
    } catch (e) {
      setMutationAlert({
        isConflict: e?.status === 409,
        message: e?.message || 'Failed to create order.',
      });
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
          className="inline-flex items-center gap-1.5 bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] px-4 h-9 rounded-full text-xs font-semibold transition-colors shadow-xs"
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
      </div>

      <div className="bento-panel overflow-hidden">
        <div className="p-4 sm:p-5 border-b border-[#C8D4C8] flex flex-col sm:flex-row justify-between sm:items-center gap-4">
          <div className="flex items-center gap-2">
            <h2 className="font-semibold text-[#0C2A3A] text-sm">Recent Dispatches</h2>
            <span className="px-2.5 py-0.5 rounded-full text-[11px] font-mono font-medium bg-[#EDF2ED] text-[#0C2A3A] border border-[#C8D4C8] tabular-nums">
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
              className="w-full h-9 pl-9 pr-4 bg-[#EDF2ED] border border-[#C8D4C8] rounded-full text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 transition-all placeholder:text-[#43606E]"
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
                      <span className="font-mono text-xs font-semibold bg-[#EDF2ED] text-[#0C2A3A] px-2.5 py-0.5 rounded-full border border-[#C8D4C8]">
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
                        <span className="font-medium text-[#0C2A3A] text-sm">{order.customer}</span>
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
                      <select value={editForm.status} onChange={e => setEditForm({...editForm, status: e.target.value})} className="h-8 px-2.5 border border-[#0C2A3A]/40 rounded-full bg-white text-xs text-[#0C2A3A] font-medium">
                        <option>PENDING</option>
                        <option>IN_TRANSIT</option>
                        <option>DELIVERED</option>
                        <option>CANCELLED</option>
                      </select>
                    ) : (
                      <div className="flex flex-wrap items-center gap-1.5">
                        <StatusBadge status={order.status} />
                        {order.reservationState && order.reservationState !== 'NONE' && (
                          <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold uppercase tracking-wide border bg-[#0C2A3A]/10 text-[#0C2A3A] border-[#0C2A3A]/20">
                            {order.reservationState}
                          </span>
                        )}
                        {order.version !== undefined && order.version !== null && (
                          <span className="px-2 py-0.5 rounded-full text-[10px] font-mono bg-[#EDF2ED] text-[#43606E] border border-[#C8D4C8]">
                            v{order.version}
                          </span>
                        )}
                      </div>
                    )}
                  </td>
                  <td className="px-5 py-3.5 text-right">
                    <div className="flex justify-end gap-1.5">
                      {editingId === order.id ? (
                        <>
                          <button type="button" onClick={saveEdit} className="p-1.5 bg-[#0C2A3A] text-[#F7FAF7] rounded-full hover:bg-[#16445C] transition-colors"><CheckCircle2 size={15}/></button>
                          <button type="button" onClick={() => setEditingId(null)} className="p-1.5 bg-[#EDF2ED] border border-[#C8D4C8] text-[#43606E] rounded-full hover:bg-[#E2E9E2] transition-colors"><X size={15}/></button>
                        </>
                      ) : (
                        <>
                          <button type="button" onClick={() => setSelectedOrder(order)} className="px-3 py-1 rounded-full border border-[#C8D4C8] bg-[#EDF2ED] text-[#0C2A3A] hover:bg-[#0C2A3A] hover:text-[#F7FAF7] hover:border-[#0C2A3A] transition-colors font-medium text-xs">View</button>
                          {!isCustomer && (
                            <>
                              <button type="button" onClick={() => startEdit(order)} className="p-1.5 rounded-full border border-[#C8D4C8] bg-[#EDF2ED] text-[#43606E] hover:text-[#0C2A3A] hover:border-[#0C2A3A] hover:bg-[#E2E9E2] transition-colors" title="Edit Order"><Edit3 size={15}/></button>
                              <button type="button" onClick={() => handleDelete(order)} className="p-1.5 rounded-full border border-[#C8D4C8] bg-[#EDF2ED] text-[#43606E] hover:text-rose-600 hover:border-rose-200 hover:bg-rose-50 transition-colors" title="Delete Order"><Trash2 size={15}/></button>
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
              <button type="button" onClick={() => setIsAddModalOpen(false)} className="p-1.5 text-[#B8C7C0] hover:text-white hover:bg-[#143D52] rounded-full transition-colors"><X size={18}/></button>
            </div>
            <form onSubmit={handleCreate} className="p-6 space-y-4">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <Input label="Order ID" placeholder="ORD-XXXX" value={newOrder.orderReference} onChange={v => setNewOrder({...newOrder, orderReference: v})} required />
                <Input label="Hub City" placeholder="e.g. Mumbai" value={newOrder.location} onChange={v => setNewOrder({...newOrder, location: v})} required />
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
              {!isCustomer && inventoryItems.length > 0 && (
                <div className="grid grid-cols-3 gap-4">
                  <div className="col-span-2 space-y-1">
                    <label className="text-xs font-medium text-[#0C2A3A]">Reserve SKU (Optional)</label>
                    <select
                      className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                      value={newOrder.inventoryItemId}
                      onChange={e => setNewOrder({ ...newOrder, inventoryItemId: e.target.value })}
                    >
                      <option value="">No inventory reservation</option>
                      {inventoryItems.map((inv) => (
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
                <button type="button" onClick={() => setIsAddModalOpen(false)} className="px-4 h-9 rounded-full border border-[#C8D4C8] text-xs font-medium text-[#43606E] hover:bg-[#EDF2ED]">Cancel</button>
                <button type="submit" className="bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] px-5 h-9 rounded-full font-semibold text-xs transition-colors">Deploy Transaction</button>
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
              <button type="button" onClick={() => setSelectedOrder(null)} className="p-1.5 text-[#B8C7C0] hover:text-white rounded-full hover:bg-[#143D52]"><X size={18}/></button>
            </div>
            <div className="p-6 space-y-4">
              <div className="divide-y divide-[#DCE5DC] border-b border-[#C8D4C8] pb-3">
                <DetailRow label="Consignee" value={selectedOrder.customer} />
                <DetailRow label="Terminal" value={selectedOrder.location} />
                <DetailRow label="Timestamp" value={selectedOrder.dispatchDate} />
                <DetailRow label="System Status" value={selectedOrder.status} />
                {selectedOrder.reservationState && selectedOrder.reservationState !== 'NONE' && (
                  <DetailRow label="Reservation" value={selectedOrder.reservationState} />
                )}
              </div>
              <div className="flex gap-2.5">
                <button type="button" className="flex-1 inline-flex items-center justify-center gap-1.5 border border-[#C8D4C8] bg-[#EDF2ED] text-[#0C2A3A] h-9 rounded-full font-medium text-xs hover:bg-[#E2E9E2]"><Printer size={14}/> Print Slip</button>
                <button type="button" className="flex-1 inline-flex items-center justify-center gap-1.5 bg-[#0C2A3A] text-[#F7FAF7] h-9 rounded-full font-semibold text-xs hover:bg-[#16445C]"><ExternalLink size={14}/> Track Live</button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
