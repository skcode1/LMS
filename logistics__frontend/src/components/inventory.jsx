import React, { useState, useEffect, useMemo, useCallback } from 'react';
import { createPortal } from "react-dom";
import {
  Package, PlusCircle, Search, Edit3, Trash2, X,
  HardDrive, MapPin, CheckCircle2, Clock, Upload
} from "lucide-react";
import { api } from '../api/client';
import { useOptionalAuth } from '../context/AuthContext';
import ConflictBanner from './ConflictBanner';
import MasterDataImportModal from './MasterDataImportModal';
import { buildMutationAlert } from '../utils/apiError';

function InventoryStat({ title, value, color, icon, onClick }) {
  const accent = {
    slate: "text-[#0C2A3A]",
    green: "text-emerald-700",
    amber: "text-amber-700",
    red: "text-rose-700",
  };
  return (
    <div
      onClick={onClick}
      className="bento-panel p-4 sm:p-5 hover:border-[#9EB2A0] transition-colors cursor-pointer flex flex-col justify-between gap-2.5"
    >
      <div className="flex items-center justify-between gap-2">
        <p className="text-[#43606E] text-xs font-semibold uppercase tracking-wider">{title}</p>
        <div className="p-2 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl">{icon}</div>
      </div>
      <h2 className={`text-2xl font-bold tabular-nums tracking-tight ${accent[color]}`}>{value}</h2>
    </div>
  );
}

function StockBadge({ qty }) {
  const status = qty === 0 ? "Out of Stock" : qty <= 200 ? "Low Stock" : "In Stock";
  const styles = {
    "In Stock": "bg-emerald-50 text-emerald-700 border-emerald-200",
    "Low Stock": "bg-amber-50 text-amber-700 border-amber-200",
    "Out of Stock": "bg-rose-50 text-rose-700 border-rose-200"
  };
  return (
    <span className={`px-2 py-0.5 rounded-md text-[11px] font-mono uppercase tracking-wide border ${styles[status]}`}>
      {status}
    </span>
  );
}

export default function Inventory() {
  const { user } = useOptionalAuth();
  const isCustomer = user?.role === 'CUSTOMER';
  const canImportMasterData = user?.role === 'ADMIN' || user?.role === 'OPERATOR';
  const [itemsList, setItemsList] = useState([]);
  const [loading, setLoading] = useState(true);
  const [activeTab, setActiveTab] = useState('all');
  const [searchQuery, setSearchQuery] = useState('');
  const [editingId, setEditingId] = useState(null);
  const [editForm, setEditForm] = useState({});
  const [isAddModalOpen, setIsAddModalOpen] = useState(false);
  const [isImportModalOpen, setIsImportModalOpen] = useState(false);
  const [mutationAlert, setMutationAlert] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [newItem, setNewItem] = useState({
    name: '', brand: '', variant: '', category: 'ELECTRONICS',
    sku: '', stock: 0, price: 0, warehouse: '', location: ''
  });

  const loadInventory = useCallback(async (targetPage = page) => {
    try {
      setLoading(true);
      let url = `/api/inventory?page=${targetPage}&size=100`;
      if (activeTab !== 'all') {
        if (activeTab === 'low-stock') {
          url = `/api/inventory?stockStatus=LOW_STOCK&page=${targetPage}&size=100`;
        } else {
          url = `/api/inventory?category=${activeTab}&page=${targetPage}&size=100`;
        }
      }
      if (searchQuery.trim()) {
        url += `&keyword=${encodeURIComponent(searchQuery)}`;
      }
      const data = await api.get(url);
      setItemsList(data.content || []);
      setTotalPages(Math.max(1, Number(data?.totalPages ?? 1)));
    } catch (e) {
      setMutationAlert(buildMutationAlert(e, 'Failed to load inventory.'));
    } finally {
      setLoading(false);
    }
  }, [activeTab, searchQuery, page]);

  useEffect(() => {
    loadInventory(page);
  }, [loadInventory, page]);

  const startEdit = (item) => {
    setMutationAlert(null);
    setEditingId(item.id);
    setEditForm({ ...item, category: item.category || 'ELECTRONICS' });
  };

  const handleUpdate = async () => {
    if (!editingId || submitting) return;
    setSubmitting(true);
    try {
      setMutationAlert(null);
      const original = itemsList.find((item) => item.id === editingId);
      const metadataChanged = original && (
        String(editForm.name ?? '') !== String(original.name ?? '')
        || String(editForm.sku ?? '') !== String(original.sku ?? '')
        || Number(editForm.price ?? 0) !== Number(original.price ?? 0)
        || String(editForm.warehouse ?? '') !== String(original.warehouse ?? '')
        || String(editForm.location ?? '') !== String(original.location ?? '')
      );
      if (metadataChanged) {
        await api.put(`/api/inventory/${editingId}`, {
          sku: editForm.sku,
          name: editForm.name,
          stock: Math.max(0, Number(editForm.stock) || 0),
          price: Math.max(0, Number(editForm.price) || 0),
          warehouse: editForm.warehouse,
          location: editForm.location,
          ...(editForm.version !== undefined && editForm.version !== null
            ? { version: editForm.version }
            : {}),
        });
      } else {
        await api.patch(`/api/inventory/${editingId}/stock`, null, {
          params: {
            stock: Math.max(0, Number(editForm.stock) || 0),
            ...(editForm.version !== undefined && editForm.version !== null
              ? { version: editForm.version }
              : {}),
          },
        });
      }
      setEditingId(null);
      setEditForm({});
      await loadInventory();
    } catch (e) {
      setMutationAlert(
        buildMutationAlert(
          e,
          e?.status === 409
            ? 'Stock was modified concurrently. Refresh the latest inventory before retrying.'
            : 'Failed to update inventory stock.'
        )
      );
    } finally {
      setSubmitting(false);
    }
  };

  const handleDeleteItem = async (item) => {
    if (submitting) return;
    if (window.confirm("Remove this item from inventory?")) {
      setSubmitting(true);
      try {
        setMutationAlert(null);
        await api.del(`/api/inventory/${item.id}`, {
          params: item.version !== undefined && item.version !== null ? { version: item.version } : undefined,
        });
        setItemsList(prev => prev.filter(entry => entry.id !== item.id));
      } catch (e) {
        setMutationAlert(buildMutationAlert(e, 'Failed to delete inventory item.'));
      } finally {
        setSubmitting(false);
      }
    }
  };

  const handleSaveItem = async (e) => {
    e.preventDefault();
    if (submitting) return;
    setSubmitting(true);
    try {
      setMutationAlert(null);
      await api.post('/api/inventory', {
        sku: newItem.sku,
        name: newItem.name,
        variant: newItem.variant,
        brand: newItem.brand,
        category: newItem.category,
        stock: Math.max(1, Number(newItem.stock) || 1),
        price: Math.max(0, Number(newItem.price) || 0),
        warehouse: newItem.warehouse,
        location: newItem.location,
      });
      setIsAddModalOpen(false);
      setNewItem({ name: '', brand: '', variant: '', category: 'ELECTRONICS', sku: '', stock: 0, price: 0, warehouse: '', location: '' });
      await loadInventory();
    } catch (e) {
      setMutationAlert(buildMutationAlert(e, 'Failed to create inventory item.'));
    } finally {
      setSubmitting(false);
    }
  };

  const filteredItems = useMemo(() => {
    let result = itemsList;
    if (activeTab === 'low-stock') {
      result = result.filter(item => (item.stock || 0) <= 50 && (item.stock || 0) > 0);
    }
    if (searchQuery.trim()) {
      const query = searchQuery.toLowerCase();
      result = result.filter(item =>
        item.name?.toLowerCase().includes(query) ||
        item.sku?.toLowerCase().includes(query) ||
        item.brand?.toLowerCase().includes(query)
      );
    }
    return result;
  }, [itemsList, activeTab, searchQuery]);

  const categories = useMemo(() => [
    { id: 'all', label: 'All Items' },
    { id: 'ELECTRONICS', label: 'Electronics' },
    { id: 'APPAREL', label: 'Apparel' },
    { id: 'HOME_KITCHEN', label: 'Home & Kitchen' },
    { id: 'BEAUTY', label: 'Beauty' },
    { id: 'GROCERY', label: 'Grocery' },
    { id: 'FURNITURE', label: 'Furniture' },
    { id: 'SPORTS', label: 'Sports' },
    { id: 'low-stock', label: 'Low Stock' }
  ], []);

  if (loading) {
    return (
      <div className="w-full space-y-3">
        <div className="bento-panel p-4 sm:p-5 py-10 text-center text-xs font-semibold uppercase tracking-wider text-[#43606E]">
          Loading inventory...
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
          loadInventory();
        }}
        onDismiss={() => setMutationAlert(null)}
      />

      <div className="bento-panel p-4 sm:p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-xl font-semibold tracking-tight text-[#0C2A3A]">Inventory & Stock Ledger</h1>
          <p className="text-xs text-[#43606E] mt-0.5">
            Real-time warehouse stock levels, reservations, and optimistic version tracking
          </p>
        </div>
        {!isCustomer && (
          <button
            type="button"
            onClick={() => setIsAddModalOpen(true)}
            title="Add New Asset"
            className="inline-flex items-center justify-center gap-1.5 bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold px-4 h-9 rounded-lg transition-colors shrink-0 self-start sm:self-center shadow-xs"
          >
            <PlusCircle size={15} />
            <span>Add SKU</span>
          </button>
        )}
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
        <InventoryStat title="Total SKUs" value={itemsList.length} color="slate" icon={<Package className="text-[#0C2A3A]" size={16}/>}/>
        <InventoryStat title="In Stock" value={itemsList.filter(i => (i.stock||0) > 50).length} color="green" icon={<CheckCircle2 size={16} className="text-emerald-600"/>}/>
        <InventoryStat title="Low Stock" value={itemsList.filter(i => (i.stock||0) <= 50 && (i.stock||0) > 0).length} color="amber" icon={<Clock size={16} className="text-amber-600"/>}/>
        <InventoryStat title="Out of Stock" value={itemsList.filter(i => (i.stock||0) === 0).length} color="red" icon={<X size={16} className="text-rose-600"/>}/>
      </div>

      {itemsList.length === 0 && !searchQuery && activeTab === 'all' && canImportMasterData && (
        <div className="harbour-glass text-[#F7FAF7] border border-[#164258] p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4 shadow-sm">
          <div>
            <p className="text-sm font-semibold">No Inventory SKUs Onboarded</p>
            <p className="text-xs text-[#B8C7C0] mt-0.5">
              Production starts with an empty catalog. Import locations and initial SKUs via CSV or JSON.
            </p>
          </div>
          <button
            type="button"
            onClick={() => setIsImportModalOpen(true)}
            className="inline-flex items-center justify-center gap-1.5 bg-[#E2E9E2] hover:bg-white text-[#0C2A3A] text-xs font-semibold px-4 h-9 rounded-lg transition-colors shrink-0"
          >
            <Upload size={14} />
            <span>Import Master Data CSV/JSON</span>
          </button>
        </div>
      )}

      <MasterDataImportModal
        isOpen={isImportModalOpen}
        onClose={() => setIsImportModalOpen(false)}
        onImported={loadInventory}
        defaultDomain="inventory"
        userRole={user?.role}
      />

      <div className="bento-panel overflow-hidden flex flex-col">
        <div className="p-4 sm:p-5 border-b border-[#C8D4C8] flex flex-col sm:flex-row justify-between sm:items-center gap-4">
          <div className="flex items-center gap-2.5">
            <div className="p-2 bg-[#0C2A3A] rounded-xl text-[#E2E9E2]">
              <HardDrive size={16} />
            </div>
            <h2 className="text-sm font-semibold text-[#0C2A3A]">Stock Ledger</h2>
            <span className="px-2 py-0.5 rounded-md text-[11px] font-mono font-medium bg-[#EDF2ED] text-[#0C2A3A] border border-[#C8D4C8] tabular-nums">
              {filteredItems.length}
            </span>
          </div>
          <div className="relative w-full sm:w-72">
            <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 text-[#43606E]" size={15} />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search SKUs, name, brand..."
              className="w-full h-9 pl-9 pr-4 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 transition-all placeholder:text-[#43606E]"
            />
          </div>
        </div>

        <div className="border-b border-[#C8D4C8] bg-[#EDF2ED]/90 px-4 py-2 flex gap-1.5 overflow-x-auto">
          {categories.map(cat => (
            <button
              type="button"
              key={cat.id}
              onClick={() => setActiveTab(cat.id)}
              className={`px-3.5 py-1.5 rounded-lg text-xs whitespace-nowrap transition-all ${
                activeTab === cat.id
                  ? 'bg-[#0C2A3A] text-[#E2E9E2] font-semibold shadow-xs'
                  : 'text-[#43606E] hover:text-[#0C2A3A] hover:bg-[#E2E9E2]'
              }`}
            >
              {cat.label}
            </button>
          ))}
        </div>

        {isAddModalOpen &&
          createPortal(
            <div
              className="fixed inset-0 z-50 flex items-center justify-center p-4 sm:p-6 bg-[#0C2A3A]/70 backdrop-blur-md overflow-y-auto"
              role="dialog"
              aria-modal="true"
            >
              <div className="w-full max-w-2xl rounded-3xl bg-[#F7FAF7] border border-[#C8D4C8] shadow-[0_24px_60px_rgba(6,22,32,0.55)] overflow-hidden my-auto max-h-[90vh] flex flex-col">
                <div className="px-6 py-4 border-b border-[#164258] flex justify-between items-center bg-[#0C2A3A] text-[#F7FAF7]">
                  <div>
                    <h2 className="text-base font-semibold">Add New Asset</h2>
                    <p className="text-xs text-[#B8C7C0]">Register product specifications and warehouse allocation.</p>
                  </div>
                  <button type="button" onClick={() => setIsAddModalOpen(false)} className="p-1.5 text-[#B8C7C0] hover:text-white hover:bg-[#143D52] rounded-lg transition-colors"><X size={18} /></button>
                </div>
                <form onSubmit={handleSaveItem} className="p-6 space-y-4 flex-1 overflow-y-auto">
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div className="space-y-1">
                      <label className="text-xs font-medium text-[#0C2A3A]">Product Name</label>
                      <input required className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none transition-all" placeholder="e.g. MacBook Pro" onChange={(e) => setNewItem({...newItem, name: e.target.value})} />
                    </div>
                    <div className="space-y-1">
                      <label className="text-xs font-medium text-[#0C2A3A]">Brand</label>
                      <input required className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none transition-all" placeholder="e.g. Apple" onChange={(e) => setNewItem({...newItem, brand: e.target.value})} />
                    </div>
                  </div>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div className="space-y-1">
                      <label className="text-xs font-medium text-[#0C2A3A]">Variant / Model</label>
                      <input className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none transition-all" placeholder="e.g. 16GB / 512GB" onChange={(e) => setNewItem({...newItem, variant: e.target.value})} />
                    </div>
                    <div className="space-y-1">
                      <label className="text-xs font-medium text-[#0C2A3A]">Category</label>
                      <select className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none transition-all" onChange={(e) => setNewItem({...newItem, category: e.target.value})}>
                        <option value="ELECTRONICS">Electronics</option>
                        <option value="APPAREL">Apparel</option>
                        <option value="HOME_KITCHEN">Home & Kitchen</option>
                        <option value="BEAUTY">Beauty</option>
                        <option value="GROCERY">Grocery</option>
                        <option value="FURNITURE">Furniture</option>
                        <option value="SPORTS">Sports</option>
                      </select>
                    </div>
                  </div>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div className="space-y-1">
                      <label className="text-xs font-medium text-[#0C2A3A]">SKU Code</label>
                      <input required className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl font-mono text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none transition-all" placeholder="AP-MBP-16" onChange={(e) => setNewItem({...newItem, sku: e.target.value})} />
                    </div>
                    <div className="space-y-1">
                      <label className="text-xs font-medium text-[#0C2A3A]">Stock Count</label>
                      <input type="number" min="1" required className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] tabular-nums focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none transition-all" onChange={(e) => setNewItem({...newItem, stock: Math.max(1, parseInt(e.target.value, 10) || 1)})} />
                    </div>
                  </div>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div className="space-y-1">
                      <label className="text-xs font-medium text-[#0C2A3A]">Price</label>
                      <input type="number" step="0.01" min="0" required className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] tabular-nums focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none transition-all" placeholder="0.00" onChange={(e) => setNewItem({...newItem, price: Math.max(0, parseFloat(e.target.value) || 0)})} />
                    </div>
                    <div className="space-y-1">
                      <label className="text-xs font-medium text-[#0C2A3A]">Warehouse</label>
                      <input required className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none transition-all" placeholder="Main DC" onChange={(e) => setNewItem({...newItem, warehouse: e.target.value})} />
                    </div>
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-medium text-[#0C2A3A]">Zone / Location</label>
                    <input required className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none transition-all" placeholder="Zone B-12" onChange={(e) => setNewItem({...newItem, location: e.target.value})} />
                  </div>
                  <div className="pt-3 flex items-center justify-end gap-2 border-t border-[#C8D4C8]">
                    <button type="button" onClick={() => setIsAddModalOpen(false)} className="px-4 h-9 rounded-lg border border-[#C8D4C8] text-xs font-medium text-[#43606E] hover:bg-[#EDF2ED]">Cancel</button>
                    <button type="submit" disabled={submitting} className="px-5 h-9 bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold rounded-lg transition-colors disabled:opacity-50">Confirm & Save</button>
                  </div>
                </form>
              </div>
            </div>,
            document.body
          )}

        <div className="overflow-x-auto">
          <table className="w-full text-left">
            <thead className="bg-[#EDF2ED] text-[#43606E] text-[11px] font-semibold uppercase tracking-wider border-b border-[#C8D4C8]">
              <tr>
                <th className="px-5 py-3">Product</th>
                <th className="px-5 py-3">SKU</th>
                <th className="px-5 py-3">Stock &amp; Price</th>
                <th className="px-5 py-3">Warehouse / Hub</th>
                <th className="px-5 py-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#DCE5DC]">
              {filteredItems.map((item) => (
                <tr key={item.id} className={`transition-colors ${editingId === item.id ? 'bg-[#E2E9E2]/60' : 'hover:bg-[#EDF2ED]/70'}`}>
                  <td className="px-5 py-3.5">
                    {editingId === item.id ? (
                      <input value={editForm.name} onChange={(e) => setEditForm({...editForm, name: e.target.value})} className="w-full h-8 px-2.5 bg-white border border-[#0C2A3A]/40 rounded-xl text-sm font-medium text-[#0C2A3A] outline-none focus:ring-2 focus:ring-[#0C2A3A]/20" />
                    ) : (
                      <div className="flex items-center gap-3">
                        <div className="w-8 h-8 bg-[#EDF2ED] border border-[#C8D4C8] rounded-full flex items-center justify-center text-xs font-semibold text-[#0C2A3A] shrink-0">
                          {item.category?.charAt(0) || 'P'}
                        </div>
                        <div className="min-w-0">
                          <p className="font-medium text-[#0C2A3A] text-sm truncate">{item.name}</p>
                          <p className="text-xs text-[#43606E] truncate">{item.brand}{item.variant ? ` • ${item.variant}` : ''}</p>
                        </div>
                      </div>
                    )}
                  </td>
                  <td className="px-5 py-3.5">
                    {editingId === item.id ? (
                      <input value={editForm.sku} onChange={(e) => setEditForm({...editForm, sku: e.target.value})} className="w-full h-8 px-2.5 bg-white border border-[#C8D4C8] rounded-xl font-mono text-xs text-[#0C2A3A] outline-none focus:border-[#0C2A3A]" />
                    ) : (
                      <span className="font-mono text-xs bg-[#EDF2ED] text-[#0C2A3A] px-2 py-0.5 rounded-md border border-[#C8D4C8]">{item.sku}</span>
                    )}
                  </td>
                  <td className="px-5 py-3.5">
                    {editingId === item.id ? (
                      <div className="flex flex-col gap-1.5 w-44">
                        <div className="flex items-center gap-1.5">
                          <input type="number" min="0" value={editForm.stock ?? 0} onChange={(e) => setEditForm({...editForm, stock: parseInt(e.target.value, 10) || 0})} aria-label="Edit stock quantity" className="w-20 h-8 px-2 bg-white border border-[#C8D4C8] rounded-lg font-mono text-xs text-[#0C2A3A]" />
                          <span className="text-[11px] font-mono text-[#43606E]">qty</span>
                        </div>
                        <div className="flex items-center gap-1.5">
                          <input type="number" step="0.01" min="0" value={editForm.price ?? 0} onChange={(e) => setEditForm({...editForm, price: e.target.value})} aria-label="Edit unit price" className="w-24 h-8 px-2 bg-white border border-[#C8D4C8] rounded-lg font-mono text-xs text-[#0C2A3A]" />
                          <span className="text-[11px] font-mono text-[#43606E]">{item.currency || 'INR'}</span>
                        </div>
                      </div>
                    ) : (
                      <div className="space-y-1">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="text-sm font-semibold text-[#0C2A3A] tabular-nums">
                            {item.availableQuantity ?? item.stock}
                          </span>
                          {item.reservedQuantity > 0 && (
                            <span className="font-mono text-[11px] font-medium text-amber-700 tabular-nums">
                              ({item.reservedQuantity} rsv)
                            </span>
                          )}
                          <StockBadge qty={item.availableQuantity ?? item.stock} />
                          {item.version !== undefined && item.version !== null && (
                            <span className="px-2 py-0.5 rounded-md text-[10px] font-mono bg-[#EDF2ED] text-[#43606E] border border-[#C8D4C8]">
                              v{item.version}
                            </span>
                          )}
                        </div>
                        {item.price !== undefined && item.price !== null && (
                          <p className="font-mono text-[11px] text-[#43606E] tabular-nums">
                            {item.currency || 'INR'} {Number(item.price).toLocaleString()}
                          </p>
                        )}
                      </div>
                    )}
                  </td>
                  <td className="px-5 py-3.5">
                    {editingId === item.id ? (
                      <div className="flex flex-col gap-1.5 w-44">
                        <input value={editForm.warehouse || ''} onChange={(e) => setEditForm({...editForm, warehouse: e.target.value})} aria-label="Edit warehouse" placeholder="Warehouse" className="w-full h-8 px-2 bg-white border border-[#C8D4C8] rounded-lg text-xs text-[#0C2A3A]" />
                        <input value={editForm.location || ''} onChange={(e) => setEditForm({...editForm, location: e.target.value})} aria-label="Edit location" placeholder="Hub City / Zone" className="w-full h-8 px-2 bg-white border border-[#C8D4C8] rounded-lg font-mono text-xs text-[#0C2A3A]" />
                      </div>
                    ) : (
                      <div className="flex flex-col">
                        <div className="flex items-center gap-1.5 text-xs font-medium text-[#0C2A3A]">
                          <MapPin size={13} className="text-[#43606E]" />
                          <span>{item.warehouse}</span>
                        </div>
                        <p className="text-xs font-mono text-[#43606E] uppercase mt-0.5">{item.location}</p>
                      </div>
                    )}
                  </td>
                  <td className="px-5 py-3.5 text-right">
                    <div className="flex justify-end gap-1.5">
                      {editingId === item.id ? (
                        <>
                          <button type="button" onClick={handleUpdate} disabled={submitting} title="Save" aria-label="Save inventory changes" className="p-1.5 rounded-lg bg-[#0C2A3A] text-[#F7FAF7] hover:bg-[#16445C] transition-colors disabled:opacity-50"><CheckCircle2 size={15} /></button>
                          <button type="button" onClick={() => { setEditingId(null); setEditForm({}); }} title="Cancel" className="p-1.5 rounded-lg bg-[#EDF2ED] border border-[#C8D4C8] text-[#43606E] hover:bg-[#E2E9E2] transition-colors"><X size={15} /></button>
                        </>
                      ) : !isCustomer ? (
                        <>
                          <button type="button" onClick={() => startEdit(item)} className="p-1.5 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] text-[#43606E] hover:text-[#0C2A3A] hover:border-[#0C2A3A] hover:bg-[#E2E9E2] transition-colors" title="Edit"><Edit3 size={15} /></button>
                          <button type="button" onClick={() => handleDeleteItem(item)} className="p-1.5 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] text-[#43606E] hover:text-rose-600 hover:border-rose-200 hover:bg-rose-50 transition-colors" title="Delete"><Trash2 size={15} /></button>
                        </>
                      ) : null}
                    </div>
                  </td>
                </tr>
              ))}
              {filteredItems.length === 0 && (
                <tr>
                  <td colSpan={5} className="px-6 py-12 text-center">
                    <div className="inline-flex flex-col items-center">
                      <Package size={24} className="text-[#43606E] mb-2" />
                      <p className="text-sm font-medium text-[#0C2A3A]">No items found matching your criteria</p>
                      <p className="text-xs text-[#43606E] mt-0.5">Try clearing filters or add a new SKU to the ledger.</p>
                    </div>
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
        {totalPages > 1 && (
          <div className="px-5 py-3 border-t border-[#C8D4C8] bg-[#EDF2ED]/70 flex items-center justify-between text-xs text-[#43606E]">
            <span className="font-mono tabular-nums">
              Page {page + 1} of {totalPages}
            </span>
            <div className="flex items-center gap-2">
              <button
                type="button"
                disabled={page === 0}
                onClick={() => setPage((p) => Math.max(0, p - 1))}
                className="px-3 py-1 rounded-lg border border-[#C8D4C8] bg-[#F7FAF7] text-[#0C2A3A] font-medium disabled:opacity-40"
              >
                Previous
              </button>
              <button
                type="button"
                disabled={page + 1 >= totalPages}
                onClick={() => setPage((p) => p + 1)}
                className="px-3 py-1 rounded-lg border border-[#C8D4C8] bg-[#F7FAF7] text-[#0C2A3A] font-medium disabled:opacity-40"
              >
                Next
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
