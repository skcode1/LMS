import React, { useState, useEffect, useMemo, useCallback } from 'react';
import {
  Package, PlusCircle, Search, Edit3, Trash2, X,
  ClipboardEdit, HardDrive, MapPin, CheckCircle2, Clock,
  ChevronRight
} from "lucide-react";
import { api } from '../api/client';
import ConflictBanner from './ConflictBanner';

const professionalInventory = [];

function InventoryStat({ title, value, color, icon, onClick }) {
  const colors = { slate: "text-slate-900", green: "text-green-600", amber: "text-amber-500", red: "text-red-500" };
  return (
    <div onClick={onClick} className="bg-white p-6 rounded-3xl border border-slate-100 shadow-sm transition-all cursor-pointer hover:scale-[1.02] hover:shadow-xl">
      <div className="flex justify-between items-start">
        <div>
          <p className="text-slate-400 text-[10px] font-black uppercase tracking-widest">{title}</p>
          <h2 className={`text-3xl font-black mt-2 ${colors[color]}`}>{value}</h2>
        </div>
        {icon}
      </div>
    </div>
  );
}

function StockBadge({ qty }) {
  const status = qty === 0 ? "Out of Stock" : qty <= 200 ? "Low Stock" : "In Stock";
  const styles = {
    "In Stock": "bg-green-50 text-green-700 border-green-100",
    "Low Stock": "bg-amber-50 text-amber-700 border-amber-100",
    "Out of Stock": "bg-red-50 text-red-700 border-red-100"
  };
  return <span className={`px-3 py-1 rounded-full text-[10px] font-black uppercase border ${styles[status]}`}>{status}</span>;
}

export default function Inventory() {
  const [itemsList, setItemsList] = useState([]);
  const [loading, setLoading] = useState(true);
  const [activeTab, setActiveTab] = useState('all');
  const [searchQuery, setSearchQuery] = useState('');
  const [editingId, setEditingId] = useState(null);
  const [editForm, setEditForm] = useState({});
  const [isAddModalOpen, setIsAddModalOpen] = useState(false);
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

  if (loading) return <div className="p-20 text-center font-black text-slate-400">LOADING INVENTORY...</div>;

  return (
    <div className="p-6 lg:p-12 space-y-10 bg-slate-50 min-h-screen">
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
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-6">
        <InventoryStat title="Total SKUs" value={itemsList.length} color="slate" icon={<Package className="text-slate-400" size={24}/>}/>
        <InventoryStat title="In Stock" value={itemsList.filter(i => (i.stock||0) > 50).length} color="green" icon={<CheckCircle2 size={24} className="text-green-400"/>}/>
        <InventoryStat title="Low Stock" value={itemsList.filter(i => (i.stock||0) <= 50 && (i.stock||0) > 0).length} color="amber" icon={<Clock size={24} className="text-amber-400"/>}/>
        <InventoryStat title="Out of Stock" value={itemsList.filter(i => (i.stock||0) === 0).length} color="red" icon={<X size={24} className="text-red-400"/>}/>
      </div>

      <div className="bg-white rounded-[2.5rem] shadow-2xl border-2 border-slate-100 overflow-hidden flex flex-col">
        <div className="p-8 border-b-2 border-slate-100 bg-gradient-to-r from-slate-50 to-indigo-50">
          <div className="flex flex-col lg:flex-row justify-between items-center gap-6">
            <div className="flex items-center gap-4">
              <div className="p-3 bg-indigo-600 rounded-2xl shadow-lg"><HardDrive className="text-white" size={20} /></div>
              <h2 className="text-2xl font-black text-slate-900 tracking-tight">Stock Ledger</h2>
            </div>
            <div className="flex items-center gap-2 w-full lg:w-auto">
              <div className="relative flex-1 lg:w-80 group">
                <Search className="absolute left-5 top-1/2 -translate-y-1/2 text-slate-400" size={18} />
                <input
                  type="text"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  placeholder="Search SKUs..."
                  className="w-full pl-14 pr-5 py-3 bg-white border-2 border-slate-100 rounded-2xl text-sm font-semibold text-slate-900 outline-none focus:border-indigo-500 transition-all placeholder:text-slate-400 shadow-sm"
                />
              </div>
              <button
                onClick={() => setIsAddModalOpen(true)}
                title="Add New Asset"
                className="flex items-center justify-center px-4 py-3 bg-slate-900 hover:bg-slate-800 text-white rounded-2xl transition-all active:scale-95 shadow-md border border-slate-800 shrink-0 h-[48px]"
              >
                <PlusCircle size={18} className="text-indigo-400" />
                <span className="ml-2 text-xs font-bold whitespace-nowrap">Add</span>
              </button>
            </div>
          </div>
        </div>

        <div className="px-8 py-5 border-b border-slate-100 bg-slate-50 overflow-x-auto flex gap-2">
          {categories.map(cat => (
            <button
              key={cat.id}
              onClick={() => setActiveTab(cat.id)}
              className={`px-6 py-3 rounded-2xl text-[11px] font-black uppercase tracking-widest transition-all ${
                activeTab === cat.id ? 'bg-indigo-600 text-white shadow-lg' : 'text-slate-500 hover:bg-slate-100'
              }`}
            >
              {cat.label}
            </button>
          ))}
        </div>

        {isAddModalOpen && (
          <div className="fixed inset-0 z-[50] flex items-center justify-center bg-slate-900/20 backdrop-blur-md p-4 animate-in fade-in duration-300">
            <div className="bg-white w-full max-w-xl rounded-2xl shadow-2xl border border-slate-100 overflow-hidden transform animate-in zoom-in-95 duration-200">
              <div className="px-6 py-4 border-b border-slate-100 flex justify-between items-center bg-white">
                <div>
                  <h2 className="text-lg font-bold text-slate-900">Add New Asset</h2>
                  <p className="text-xs text-slate-500">Register all product and logistics details below.</p>
                </div>
                <button onClick={() => setIsAddModalOpen(false)} className="p-2 text-slate-400 hover:bg-slate-50 rounded-lg transition-colors"><X size={20} /></button>
              </div>
              <form onSubmit={handleSaveItem} className="p-6 space-y-5">
                <div className="grid grid-cols-2 gap-4">
                  <div className="space-y-1.5">
                    <label className="text-[12px] font-semibold text-slate-700">Product Name</label>
                    <input required className="w-full px-4 py-2 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:ring-4 focus:ring-indigo-500/10 outline-none transition-all" placeholder="e.g. MacBook Pro" onChange={(e) => setNewItem({...newItem, name: e.target.value})} />
                  </div>
                  <div className="space-y-1.5">
                    <label className="text-[12px] font-semibold text-slate-700">Brand</label>
                    <input required className="w-full px-4 py-2 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:ring-4 focus:ring-indigo-500/10 outline-none transition-all" placeholder="e.g. Apple" onChange={(e) => setNewItem({...newItem, brand: e.target.value})} />
                  </div>
                </div>
                <div className="grid grid-cols-2 gap-4">
                  <div className="space-y-1.5">
                    <label className="text-[12px] font-semibold text-slate-700">Variant/Model</label>
                    <input className="w-full px-4 py-2 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:ring-4 focus:ring-indigo-500/10 outline-none transition-all" placeholder="e.g. 16GB / 512GB" onChange={(e) => setNewItem({...newItem, variant: e.target.value})} />
                  </div>
                  <div className="space-y-1.5">
                    <label className="text-[12px] font-semibold text-slate-700">Category</label>
                    <select className="w-full px-4 py-2 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:ring-4 focus:ring-indigo-500/10 outline-none transition-all" onChange={(e) => setNewItem({...newItem, category: e.target.value})}>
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
                <div className="grid grid-cols-2 gap-4">
                  <div className="space-y-1.5">
                    <label className="text-[12px] font-semibold text-slate-700">SKU Code</label>
                    <input required className="w-full px-4 py-2 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:ring-4 focus:ring-indigo-500/10 outline-none transition-all" placeholder="AP-MBP-16" onChange={(e) => setNewItem({...newItem, sku: e.target.value})} />
                  </div>
                  <div className="space-y-1.5">
                    <label className="text-[12px] font-semibold text-slate-700">Stock Count</label>
                    <input type="number" required className="w-full px-4 py-2 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:ring-4 focus:ring-indigo-500/10 outline-none transition-all" onChange={(e) => setNewItem({...newItem, stock: parseInt(e.target.value) || 0})} />
                  </div>
                </div>
                <div className="grid grid-cols-2 gap-4">
                  <div className="space-y-1.5">
                    <label className="text-[12px] font-semibold text-slate-700">Price</label>
                    <input type="number" required className="w-full px-4 py-2 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:ring-4 focus:ring-indigo-500/10 outline-none transition-all" placeholder="0.00" onChange={(e) => setNewItem({...newItem, price: parseFloat(e.target.value) || 0})} />
                  </div>
                  <div className="space-y-1.5">
                    <label className="text-[12px] font-semibold text-slate-700">Warehouse</label>
                    <input required className="w-full px-4 py-2 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:ring-4 focus:ring-indigo-500/10 outline-none transition-all" placeholder="Main DC" onChange={(e) => setNewItem({...newItem, warehouse: e.target.value})} />
                  </div>
                </div>
                <div className="grid grid-cols-2 gap-4">
                  <div className="space-y-1.5">
                    <label className="text-[12px] font-semibold text-slate-700">Zone / Location</label>
                    <input required className="w-full px-4 py-2 bg-slate-50 border border-slate-200 rounded-lg text-sm text-slate-900 focus:bg-white focus:ring-4 focus:ring-indigo-500/10 outline-none transition-all" placeholder="Zone B-12" onChange={(e) => setNewItem({...newItem, location: e.target.value})} />
                  </div>
                </div>
                <div className="pt-4 flex items-center justify-end gap-3 border-t border-slate-100">
                  <button type="submit" className="px-8 py-2.5 bg-slate-900 hover:bg-slate-800 text-white text-sm font-bold rounded-xl shadow-lg active:scale-95 transition-all">Confirm & Save</button>
                </div>
              </form>
            </div>
          </div>
        )}

        <table className="w-full text-left">
          <thead className="bg-slate-50 text-slate-900 text-[11px] font-black uppercase tracking-[0.3em] border-b-2 border-slate-100">
            <tr>
              <th className="p-8">Product</th>
              <th className="p-8">SKU</th>
              <th className="p-8">Stock</th>
              <th className="p-8">Warehouse</th>
              <th className="p-8 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-50">
            {filteredItems.map((item) => (
              <tr key={item.id} className={`group transition-all ${editingId === item.id ? 'bg-indigo-50/30' : 'hover:bg-slate-50/80'}`}>
                <td className="px-8 py-4">
                  {editingId === item.id ? (
                    <input value={editForm.name} onChange={(e) => setEditForm({...editForm, name: e.target.value})} className="w-full px-3 py-1.5 bg-white border-2 border-indigo-200 rounded-lg text-sm font-bold text-black outline-none focus:border-indigo-500 shadow-sm" />
                  ) : (
                    <div className="flex items-center gap-3">
                      <div className="w-10 h-10 bg-slate-100 rounded-xl flex items-center justify-center font-bold text-slate-400 shrink-0">{item.category?.charAt(0) || 'P'}</div>
                      <div className="truncate">
                        <p className="font-black text-slate-900 text-sm truncate">{item.name}</p>
                        <p className="text-[10px] font-bold text-slate-400 uppercase">{item.brand} • {item.variant}</p>
                      </div>
                    </div>
                  )}
                </td>
                <td className="px-8 py-4">
                  {editingId === item.id ? (
                    <input value={editForm.sku} onChange={(e) => setEditForm({...editForm, sku: e.target.value})} className="w-full px-3 py-1.5 bg-white border-2 border-slate-200 rounded-lg font-mono text-xs text-black outline-none focus:border-indigo-500" />
                  ) : (
                    <span className="font-mono text-[11px] font-bold bg-slate-100 px-2.5 py-1 rounded-md text-slate-600">{item.sku}</span>
                  )}
                </td>
                <td className="px-8 py-4">
                  {editingId === item.id ? (
                    <div className="flex flex-col gap-1.5 w-40">
                      <input type="range" min="0" max="1000" step="10" value={editForm.stock} onChange={(e) => setEditForm({...editForm, stock: parseInt(e.target.value)})} className="w-full h-1.5 bg-slate-200 rounded-lg appearance-none cursor-pointer accent-indigo-600" />
                      <span className="text-[10px] font-bold text-slate-400">{editForm.stock} Qty</span>
                    </div>
                  ) : (
                    <div className="flex flex-col gap-1">
                      <span className="text-base font-black text-slate-900">
                        {item.availableQuantity ?? item.stock}
                        {item.reservedQuantity > 0 && (
                          <span className="ml-2 text-[11px] font-bold text-amber-600">
                            ({item.reservedQuantity} reserved)
                          </span>
                        )}
                      </span>
                      <div className="flex items-center gap-2">
                        <StockBadge qty={item.availableQuantity ?? item.stock} />
                        {item.version !== undefined && item.version !== null && (
                          <span className="text-[10px] font-mono text-slate-400">v{item.version}</span>
                        )}
                      </div>
                    </div>
                  )}
                </td>
                <td className="px-8 py-4">
                  <div className="flex flex-col">
                    <div className="flex items-center gap-1.5 text-xs font-bold text-indigo-600"><MapPin size={12} /> {item.warehouse}</div>
                    <p className="text-[9px] text-slate-400 uppercase font-black mt-0.5">{item.location}</p>
                  </div>
                </td>
                <td className="px-8 py-4 text-right">
                  <div className="flex justify-end gap-1.5">
                    {editingId === item.id ? (
                      <>
                        <button onClick={handleUpdate} title="Save" aria-label="Save inventory changes" className="p-2 bg-indigo-600 text-white rounded-lg shadow-md hover:bg-indigo-700 transition-all active:scale-90"><CheckCircle2 size={16} /></button>
                        <button onClick={() => { setEditingId(null); setEditForm({}); }} className="p-2 bg-white border border-slate-200 text-slate-500 rounded-lg hover:bg-slate-50 transition-all active:scale-90"><X size={16} /></button>
                      </>
                    ) : (
                      <>
                        <button onClick={() => startEdit(item)} className="p-2.5 text-blue-500 hover:bg-blue-50 rounded-xl transition-all" title="Edit"><Edit3 size={16} /></button>
                        <button onClick={() => handleDeleteItem(item)} className="p-2.5 text-red-400 hover:bg-red-50 rounded-xl transition-all" title="Delete"><Trash2 size={16} /></button>
                      </>
                    )}
                  </div>
                </td>
              </tr>
            ))}
            {filteredItems.length === 0 && (
              <tr><td colSpan={5} className="p-20 text-center"><p className="text-slate-400 font-bold">No items found matching your criteria.</p></td></tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
