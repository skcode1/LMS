import React, { useState, useEffect, useMemo, useCallback } from 'react';
import {
  Package, PlusCircle, Search, Edit3, Trash2, X,
  HardDrive, MapPin, CheckCircle2, Clock, Upload
} from "lucide-react";
import { api } from '../api/client';
import { useOptionalAuth } from '../context/AuthContext';
import ConflictBanner from './ConflictBanner';
import MasterDataImportModal from './MasterDataImportModal';

function InventoryStat({ title, value, color, icon, onClick }) {
  const accent = {
    slate: "text-slate-900",
    green: "text-emerald-700",
    amber: "text-amber-700",
    red: "text-rose-700",
  };
  return (
    <div
      onClick={onClick}
      className="bg-white p-4 rounded-xl border border-slate-200/90 shadow-xs hover:border-slate-300 transition-colors cursor-pointer flex flex-col justify-between gap-2"
    >
      <div className="flex items-center justify-between gap-2">
        <p className="text-slate-500 text-xs font-semibold uppercase tracking-wider">{title}</p>
        <div className="p-1.5 bg-slate-50 border border-slate-200/70 rounded-lg">{icon}</div>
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
    <span className={`px-2.5 py-0.5 rounded-full text-[11px] font-semibold uppercase tracking-wide border ${styles[status]}`}>
      {status}
    </span>
  );
}

export default function Inventory() {
  const { user } = useOptionalAuth();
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
  const [newItem, setNewItem] = useState({
    name: '', brand: '', variant: '', category: 'ELECTRONICS',
    sku: '', stock: 0, price: 0, warehouse: '', location: ''
  });

  useEffect(() => {
    loadInventory();
  }, []);

  const loadInventory = useCallback(async () => {
    try {
      setLoading(true);
      let url = `/api/inventory?page=0&size=1000`;
      if (activeTab !== 'all') {
        if (activeTab === 'low-stock') {
          url = `/api/inventory?stockStatus=LOW_STOCK&page=0&size=1000`;
        } else {
          url = `/api/inventory?category=${activeTab}&page=0&size=1000`;
        }
      }
      if (searchQuery.trim()) {
        url += `&keyword=${encodeURIComponent(searchQuery)}`;
      }
      const data = await api.get(url);
      setItemsList(data.content || []);
    } catch (e) {
      console.error('Failed to load inventory', e);
    } finally {
      setLoading(false);
    }
  }, [activeTab, searchQuery]);

  const startEdit = (item) => {
    setMutationAlert(null);
    setEditingId(item.id);
    setEditForm({ ...item, category: item.category || 'ELECTRONICS' });
  };

  const handleUpdate = async () => {
    if (!editingId) return;
    try {
      setMutationAlert(null);
      await api.patch(`/api/inventory/${editingId}/stock`, null, {
        params: {
          stock: editForm.stock,
          ...(editForm.version !== undefined && editForm.version !== null
            ? { version: editForm.version }
            : {}),
        },
      });
      setEditingId(null);
      setEditForm({});
      await loadInventory();
    } catch (e) {
      setMutationAlert({
        isConflict: e?.status === 409,
        message:
          e?.status === 409
            ? e.message || 'Stock was modified concurrently. Refresh the latest inventory before retrying.'
            : e?.message || 'Failed to update inventory stock.',
      });
    }
  };

  const handleDeleteItem = async (item) => {
    if (window.confirm("Remove this item from inventory?")) {
      try {
        setMutationAlert(null);
        await api.del(`/api/inventory/${item.id}`, {
          params: item.version !== undefined && item.version !== null ? { version: item.version } : undefined,
        });
        setItemsList(prev => prev.filter(entry => entry.id !== item.id));
      } catch (e) {
        setMutationAlert({
          isConflict: e?.status === 409,
          message: e?.message || 'Failed to delete inventory item.',
        });
      }
    }
  };

  const handleSaveItem = async (e) => {
    e.preventDefault();
    try {
      setMutationAlert(null);
      await api.post('/api/inventory', {
        sku: newItem.sku,
        name: newItem.name,
        variant: newItem.variant,
        brand: newItem.brand,
        category: newItem.category,
        stock: newItem.stock,
        price: newItem.price,
        warehouse: newItem.warehouse,
        location: newItem.location,
      });
      setIsAddModalOpen(false);
      setNewItem({ name: '', brand: '', variant: '', category: 'ELECTRONICS', sku: '', stock: 0, price: 0, warehouse: '', location: '' });
      await loadInventory();
    } catch (e) {
      setMutationAlert({
        isConflict: e?.status === 409,
        message: e?.message || 'Failed to create inventory item.',
      });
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
      <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6">
        <div className="bg-white rounded-xl border border-slate-200/90 p-12 text-center text-xs font-semibold uppercase tracking-wider text-slate-400">
          Loading inventory...
        </div>
      </div>
    );
  }

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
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

      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-xl font-semibold tracking-tight text-slate-900">Inventory & Stock Ledger</h1>
          <p className="text-xs text-slate-500 mt-0.5">
            Real-time warehouse stock levels, reservations, and optimistic version tracking
          </p>
        </div>
        <button
          type="button"
          onClick={() => setIsAddModalOpen(true)}
          title="Add New Asset"
          className="inline-flex items-center justify-center gap-1.5 bg-blue-600 hover:bg-blue-700 text-white text-sm font-medium px-3.5 h-9 rounded-lg transition-colors shrink-0 self-start sm:self-center"
        >
          <PlusCircle size={15} />
          <span>Add SKU</span>
        </button>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <InventoryStat title="Total SKUs" value={itemsList.length} color="slate" icon={<Package className="text-slate-500" size={16}/>}/>
        <InventoryStat title="In Stock" value={itemsList.filter(i => (i.stock||0) > 50).length} color="green" icon={<CheckCircle2 size={16} className="text-emerald-600"/>}/>
        <InventoryStat title="Low Stock" value={itemsList.filter(i => (i.stock||0) <= 50 && (i.stock||0) > 0).length} color="amber" icon={<Clock size={16} className="text-amber-600"/>}/>
        <InventoryStat title="Out of Stock" value={itemsList.filter(i => (i.stock||0) === 0).length} color="red" icon={<X size={16} className="text-rose-600"/>}/>
      </div>

      {itemsList.length === 0 && !searchQuery && activeTab === 'all' && canImportMasterData && (
        <div className="bg-slate-900 text-white rounded-xl border border-slate-800 p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4 shadow-xs">
          <div>
            <p className="text-sm font-semibold">No Inventory SKUs Onboarded</p>
            <p className="text-xs text-slate-300 mt-0.5">
              Production starts with an empty catalog. Import locations and initial SKUs via CSV or JSON.
            </p>
          </div>
          <button
            type="button"
            onClick={() => setIsImportModalOpen(true)}
            className="inline-flex items-center justify-center gap-1.5 bg-blue-600 hover:bg-blue-700 text-white text-xs font-medium px-4 h-9 rounded-lg transition-colors shrink-0"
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

      <div className="bg-white rounded-xl border border-slate-200/90 shadow-xs overflow-hidden flex flex-col">
        <div className="px-5 py-4 border-b border-slate-200 flex flex-col sm:flex-row justify-between sm:items-center gap-4">
          <div className="flex items-center gap-2.5">
            <div className="p-2 bg-slate-100 rounded-lg text-slate-700">
              <HardDrive size={16} />
            </div>
            <h2 className="text-sm font-semibold text-slate-900">Stock Ledger</h2>
            <span className="px-2 py-0.5 rounded-full text-[11px] font-mono font-medium bg-slate-100 text-slate-600 border border-slate-200 tabular-nums">
              {filteredItems.length}
            </span>
          </div>
          <div className="relative w-full sm:w-72">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" size={15} />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search SKUs, name, brand..."
              className="w-full h-9 pl-9 pr-3 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 outline-none focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 transition-all placeholder:text-slate-400"
            />
          </div>
        </div>

        <div className="border-b border-slate-200 bg-slate-50/60 px-4 flex gap-1 overflow-x-auto">
          {categories.map(cat => (
            <button
              type="button"
              key={cat.id}
              onClick={() => setActiveTab(cat.id)}
              className={`px-3 py-2.5 text-xs whitespace-nowrap transition-colors border-b-2 ${
                activeTab === cat.id
                  ? 'border-blue-600 text-blue-600 font-semibold'
                  : 'border-transparent text-slate-600 hover:text-slate-900 hover:bg-slate-100/70 font-medium'
              }`}
            >
              {cat.label}
            </button>
          ))}
        </div>

        {isAddModalOpen && (
          <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 backdrop-blur-xs p-4">
            <div className="bg-white w-full max-w-xl rounded-xl shadow-xl border border-slate-200 overflow-hidden">
              <div className="px-6 py-4 border-b border-slate-200 flex justify-between items-center bg-slate-50/70">
                <div>
                  <h2 className="text-base font-semibold text-slate-900">Add New Asset</h2>
                  <p className="text-xs text-slate-500">Register product specifications and warehouse allocation.</p>
                </div>
                <button type="button" onClick={() => setIsAddModalOpen(false)} className="p-1.5 text-slate-400 hover:text-slate-700 hover:bg-slate-100 rounded-lg transition-colors"><X size={18} /></button>
              </div>
              <form onSubmit={handleSaveItem} className="p-6 space-y-4">
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div className="space-y-1">
                    <label className="text-xs font-medium text-slate-700">Product Name</label>
                    <input required className="w-full h-9 px-3 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 outline-none transition-all" placeholder="e.g. MacBook Pro" onChange={(e) => setNewItem({...newItem, name: e.target.value})} />
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-medium text-slate-700">Brand</label>
                    <input required className="w-full h-9 px-3 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 outline-none transition-all" placeholder="e.g. Apple" onChange={(e) => setNewItem({...newItem, brand: e.target.value})} />
                  </div>
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div className="space-y-1">
                    <label className="text-xs font-medium text-slate-700">Variant / Model</label>
                    <input className="w-full h-9 px-3 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 outline-none transition-all" placeholder="e.g. 16GB / 512GB" onChange={(e) => setNewItem({...newItem, variant: e.target.value})} />
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-medium text-slate-700">Category</label>
                    <select className="w-full h-9 px-3 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 outline-none transition-all" onChange={(e) => setNewItem({...newItem, category: e.target.value})}>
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
                    <label className="text-xs font-medium text-slate-700">SKU Code</label>
                    <input required className="w-full h-9 px-3 bg-slate-50 border border-slate-200 rounded-lg font-mono text-sm text-slate-900 focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 outline-none transition-all" placeholder="AP-MBP-16" onChange={(e) => setNewItem({...newItem, sku: e.target.value})} />
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-medium text-slate-700">Stock Count</label>
                    <input type="number" required className="w-full h-9 px-3 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 tabular-nums focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 outline-none transition-all" onChange={(e) => setNewItem({...newItem, stock: parseInt(e.target.value) || 0})} />
                  </div>
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div className="space-y-1">
                    <label className="text-xs font-medium text-slate-700">Price</label>
                    <input type="number" required className="w-full h-9 px-3 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 tabular-nums focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 outline-none transition-all" placeholder="0.00" onChange={(e) => setNewItem({...newItem, price: parseFloat(e.target.value) || 0})} />
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-medium text-slate-700">Warehouse</label>
                    <input required className="w-full h-9 px-3 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 outline-none transition-all" placeholder="Main DC" onChange={(e) => setNewItem({...newItem, warehouse: e.target.value})} />
                  </div>
                </div>
                <div className="space-y-1">
                  <label className="text-xs font-medium text-slate-700">Zone / Location</label>
                  <input required className="w-full h-9 px-3 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 outline-none transition-all" placeholder="Zone B-12" onChange={(e) => setNewItem({...newItem, location: e.target.value})} />
                </div>
                <div className="pt-3 flex items-center justify-end gap-2 border-t border-slate-200">
                  <button type="button" onClick={() => setIsAddModalOpen(false)} className="px-3.5 h-9 rounded-lg border border-slate-200 text-xs font-medium text-slate-600 hover:bg-slate-50">Cancel</button>
                  <button type="submit" className="px-4 h-9 bg-blue-600 hover:bg-blue-700 text-white text-xs font-medium rounded-lg transition-colors">Confirm & Save</button>
                </div>
              </form>
            </div>
          </div>
        )}

        <div className="overflow-x-auto">
          <table className="w-full text-left">
            <thead className="bg-slate-50 text-slate-500 text-[11px] font-semibold uppercase tracking-wider border-b border-slate-200">
              <tr>
                <th className="px-5 py-3">Product</th>
                <th className="px-5 py-3">SKU</th>
                <th className="px-5 py-3">Stock</th>
                <th className="px-5 py-3">Warehouse</th>
                <th className="px-5 py-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filteredItems.map((item) => (
                <tr key={item.id} className={`transition-colors ${editingId === item.id ? 'bg-blue-50/40' : 'hover:bg-slate-50/80'}`}>
                  <td className="px-5 py-3.5">
                    {editingId === item.id ? (
                      <input value={editForm.name} onChange={(e) => setEditForm({...editForm, name: e.target.value})} className="w-full h-8 px-2.5 bg-white border border-blue-300 rounded-md text-sm font-medium text-slate-900 outline-none focus:ring-2 focus:ring-blue-500/20" />
                    ) : (
                      <div className="flex items-center gap-3">
                        <div className="w-8 h-8 bg-slate-100 border border-slate-200 rounded-lg flex items-center justify-center text-xs font-semibold text-slate-600 shrink-0">
                          {item.category?.charAt(0) || 'P'}
                        </div>
                        <div className="min-w-0">
                          <p className="font-medium text-slate-900 text-sm truncate">{item.name}</p>
                          <p className="text-xs text-slate-500 truncate">{item.brand}{item.variant ? ` • ${item.variant}` : ''}</p>
                        </div>
                      </div>
                    )}
                  </td>
                  <td className="px-5 py-3.5">
                    {editingId === item.id ? (
                      <input value={editForm.sku} onChange={(e) => setEditForm({...editForm, sku: e.target.value})} className="w-full h-8 px-2.5 bg-white border border-slate-300 rounded-md font-mono text-xs text-slate-900 outline-none focus:border-blue-500" />
                    ) : (
                      <span className="font-mono text-xs bg-slate-100 text-slate-700 px-2 py-0.5 rounded border border-slate-200">{item.sku}</span>
                    )}
                  </td>
                  <td className="px-5 py-3.5">
                    {editingId === item.id ? (
                      <div className="flex flex-col gap-1 w-40">
                        <input type="range" min="0" max="1000" step="10" value={editForm.stock} onChange={(e) => setEditForm({...editForm, stock: parseInt(e.target.value)})} className="w-full h-1.5 bg-slate-200 rounded-lg appearance-none cursor-pointer accent-blue-600" />
                        <span className="font-mono text-xs font-medium text-slate-600 tabular-nums">{editForm.stock} qty</span>
                      </div>
                    ) : (
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-sm font-semibold text-slate-900 tabular-nums">
                          {item.availableQuantity ?? item.stock}
                        </span>
                        {item.reservedQuantity > 0 && (
                          <span className="font-mono text-[11px] font-medium text-amber-700 tabular-nums">
                            ({item.reservedQuantity} rsv)
                          </span>
                        )}
                        <StockBadge qty={item.availableQuantity ?? item.stock} />
                        {item.version !== undefined && item.version !== null && (
                          <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-slate-100 text-slate-600 border border-slate-200">
                            v{item.version}
                          </span>
                        )}
                      </div>
                    )}
                  </td>
                  <td className="px-5 py-3.5">
                    <div className="flex flex-col">
                      <div className="flex items-center gap-1.5 text-xs font-medium text-slate-700">
                        <MapPin size={13} className="text-slate-400" />
                        <span>{item.warehouse}</span>
                      </div>
                      <p className="text-xs font-mono text-slate-400 uppercase mt-0.5">{item.location}</p>
                    </div>
                  </td>
                  <td className="px-5 py-3.5 text-right">
                    <div className="flex justify-end gap-1.5">
                      {editingId === item.id ? (
                        <>
                          <button type="button" onClick={handleUpdate} title="Save" aria-label="Save inventory changes" className="p-1.5 rounded-lg bg-blue-600 text-white hover:bg-blue-700 transition-colors"><CheckCircle2 size={15} /></button>
                          <button type="button" onClick={() => { setEditingId(null); setEditForm({}); }} title="Cancel" className="p-1.5 rounded-lg bg-white border border-slate-200 text-slate-600 hover:bg-slate-50 transition-colors"><X size={15} /></button>
                        </>
                      ) : (
                        <>
                          <button type="button" onClick={() => startEdit(item)} className="p-1.5 rounded-lg border border-slate-200 bg-white text-slate-600 hover:text-blue-600 hover:border-blue-200 hover:bg-blue-50 transition-colors" title="Edit"><Edit3 size={15} /></button>
                          <button type="button" onClick={() => handleDeleteItem(item)} className="p-1.5 rounded-lg border border-slate-200 bg-white text-slate-600 hover:text-rose-600 hover:border-rose-200 hover:bg-rose-50 transition-colors" title="Delete"><Trash2 size={15} /></button>
                        </>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
              {filteredItems.length === 0 && (
                <tr>
                  <td colSpan={5} className="px-6 py-12 text-center">
                    <div className="inline-flex flex-col items-center">
                      <Package size={24} className="text-slate-300 mb-2" />
                      <p className="text-sm font-medium text-slate-700">No items found matching your criteria</p>
                      <p className="text-xs text-slate-400 mt-0.5">Try clearing filters or add a new SKU to the ledger.</p>
                    </div>
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
