import React from "react";
import { ClipboardEdit, PlusCircle, Package, MapPin } from "lucide-react";

const orders = [
  {
    id: "ORD-1021",
    customer: "Amazon Warehouse",
    location: "Chennai",
    status: "Delivered",
    date: "12 Mar 2026"
  },
  {
    id: "ORD-1022",
    customer: "Flipkart Hub",
    location: "Bangalore",
    status: "In Transit",
    date: "11 Mar 2026"
  },
  {
    id: "ORD-1023",
    customer: "Reliance Retail",
    location: "Hyderabad",
    status: "Pending",
    date: "10 Mar 2026"
  },
  {
    id: "ORD-1024",
    customer: "Tata Distribution",
    location: "Mumbai",
    status: "Delivered",
    date: "9 Mar 2026"
  }
];

export default function Orders() {
  return (
    <div className="animate-in fade-in duration-500">
      {/* Header */}
      <div className="flex justify-between items-center mb-6">
        <div className="flex items-center gap-2">
          <ClipboardEdit className="text-blue-600" />
          <h1 className="text-2xl font-bold text-slate-900">Orders Management</h1>
        </div>

        <button className="flex items-center gap-2 bg-blue-600 text-white px-4 py-2 rounded-lg hover:bg-blue-700 transition-colors shadow-lg shadow-blue-200">
          <PlusCircle size={18} />
          Add New Order
        </button>
      </div>

      {/* Stats Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-6 mb-8">
        <div className="bg-white p-6 rounded-2xl shadow-sm border border-slate-100">
          <p className="text-slate-500 text-xs font-bold uppercase tracking-wider">Total Orders</p>
          <h2 className="text-3xl font-black text-slate-900 mt-2">128</h2>
        </div>

        <div className="bg-white p-6 rounded-2xl shadow-sm border border-slate-100">
          <p className="text-slate-500 text-xs font-bold uppercase tracking-wider">Delivered</p>
          <h2 className="text-3xl font-black text-green-600 mt-2">82</h2>
        </div>

        <div className="bg-white p-6 rounded-2xl shadow-sm border border-slate-100">
          <p className="text-slate-500 text-xs font-bold uppercase tracking-wider">In Transit</p>
          <h2 className="text-3xl font-black text-yellow-500 mt-2">34</h2>
        </div>

        <div className="bg-white p-6 rounded-2xl shadow-sm border border-slate-100">
          <p className="text-slate-500 text-xs font-bold uppercase tracking-wider">Pending</p>
          <h2 className="text-3xl font-black text-red-500 mt-2">12</h2>
        </div>
      </div>

      {/* Orders Table Container */}
      <div className="bg-white rounded-2xl shadow-sm border border-slate-100 overflow-hidden">
        <div className="flex flex-col sm:flex-row justify-between items-center p-6 border-b border-slate-50 gap-4">
          <h2 className="font-bold text-lg text-slate-800">Recent Transactions</h2>
          <input
            type="text"
            placeholder="Search by ID or Customer..."
            className="w-full sm:w-64 border border-slate-200 px-4 py-2 rounded-xl text-sm focus:border-blue-500 outline-none bg-slate-50"
          />
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left">
            <thead className="bg-slate-50/50 text-slate-400 text-xs font-black uppercase tracking-widest">
              <tr>
                <th className="p-4">Order ID</th>
                <th className="p-4">Customer</th>
                <th className="p-4">Location</th>
                <th className="p-4">Date</th>
                <th className="p-4">Status</th>
                <th className="p-4">Action</th>
              </tr>
            </thead>

            <tbody className="divide-y divide-slate-50 text-slate-700">
              {orders.map((order) => (
                <tr key={order.id} className="hover:bg-slate-50/50 transition-colors">
                  <td className="p-4 font-bold text-slate-900">{order.id}</td>
                  <td className="p-4">
                    <div className="flex items-center gap-2">
                      <div className="p-1.5 bg-blue-50 text-blue-600 rounded-md">
                        <Package size={14} />
                      </div>
                      <span className="font-medium">{order.customer}</span>
                    </div>
                  </td>
                  <td className="p-4">
                    <div className="flex items-center gap-2 text-slate-500">
                      <MapPin size={14} />
                      <span>{order.location}</span>
                    </div>
                  </td>
                  <td className="p-4 text-sm font-medium">{order.date}</td>
                  <td className="p-4">
                    <StatusBadge status={order.status} />
                  </td>
                  <td className="p-4">
                    <button className="text-blue-600 font-bold text-xs hover:text-blue-800 uppercase tracking-tighter transition-colors">
                      View Details
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}

/**
 * Helper component for status pill styling
 */
function StatusBadge({ status }) {
  const styles = {
    "Delivered": "bg-green-50 text-green-700 border-green-100",
    "In Transit": "bg-yellow-50 text-yellow-700 border-yellow-100",
    "Pending": "bg-red-50 text-red-700 border-red-100",
  };

  return (
    <span className={`px-3 py-1 rounded-full text-[10px] font-bold uppercase border ${styles[status]}`}>
      {status}
    </span>
  );
}