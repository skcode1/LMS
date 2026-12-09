import React, { useState } from 'react';
import { NavLink } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import { getPortalDashboardPath } from "../utils/portalRoutes";
import {
  LogOut,
  Package,
  MapPin,
  ClipboardEdit,
  LayoutDashboard,
  Shield,
  User,
  Menu,
  X
} from "lucide-react";

export default function Navbar() {
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState(false);
  const { user, logout } = useAuth();

  const dashboardPath = user ? getPortalDashboardPath(user.role) : "/dashboard";

  const navLinks = [
    { icon: <LayoutDashboard size={15} />, label: "Dashboard", path: dashboardPath },
    { icon: <Package size={15} />, label: "Inventory", path: "/inventory" },
    { icon: <MapPin size={15} />, label: "Shipments", path: "/shipments" },
    { icon: <ClipboardEdit size={15} />, label: "Orders", path: "/orders" },
    { icon: <Shield size={15} />, label: "Security", path: "/security" },
  ];

  return (
    <nav className="bg-[#0C2A3A] text-[#E2E9E2] border-b border-[#164258] sticky top-0 z-40 w-full h-14">
      <div className="max-w-7xl mx-auto h-full px-4 sm:px-6 flex justify-between items-center">
        <div className="flex items-center gap-6">
          <button
            type="button"
            aria-label="Toggle navigation menu"
            className="lg:hidden p-1.5 rounded-md text-[#B8C7C0] hover:text-white hover:bg-[#143D52] transition-colors"
            onClick={() => setIsMobileMenuOpen(!isMobileMenuOpen)}
          >
            {isMobileMenuOpen ? <X size={18} /> : <Menu size={18} />}
          </button>

          <div className="flex items-center gap-2.5 select-none">
            <span className="inline-flex h-7 w-7 items-center justify-center rounded-md bg-[#E2E9E2] text-[#0C2A3A] text-xs font-bold tracking-tight">
              VL
            </span>
            <span className="text-sm font-bold text-[#F7FAF7] tracking-tight uppercase">
              VIREX LOGI
            </span>
          </div>

          <div className="hidden lg:flex items-center gap-1 border-l border-[#164258] pl-6 h-14">
            {navLinks.map((link, idx) => (
              <NavLink
                key={idx}
                to={link.path}
                className={({ isActive }) => `
                  h-full flex items-center gap-2 px-3 text-xs font-medium transition-colors border-b-2
                  ${isActive
                    ? 'border-[#E2E9E2] text-white bg-[#143D52]'
                    : 'border-transparent text-[#B8C7C0] hover:text-[#F7FAF7] hover:bg-[#143D52]/60'}
                `}
              >
                {({ isActive }) => (
                  <>
                    <span className={isActive ? 'text-[#E2E9E2]' : 'text-[#7FA0B0]'}>
                      {link.icon}
                    </span>
                    <span>{link.label}</span>
                  </>
                )}
              </NavLink>
            ))}
          </div>
        </div>

        <div className="flex items-center gap-3">
          {user && (
            <div className="flex items-center gap-2.5 px-2.5 py-1 bg-[#143D52] rounded-lg border border-[#1E526C]">
              <div className="w-6 h-6 bg-[#0C2A3A] rounded-md flex items-center justify-center text-[#E2E9E2]">
                <User size={13} />
              </div>
              <div className="hidden sm:flex items-center gap-2">
                <span className="text-xs font-medium text-[#F7FAF7] leading-none">{user.email}</span>
                <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold uppercase tracking-wide bg-[#E2E9E2]/15 text-[#E2E9E2] border border-[#E2E9E2]/30">
                  {user.role} Portal
                </span>
              </div>
            </div>
          )}

          <button
            type="button"
            onClick={logout}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-[#1E526C] bg-[#143D52] text-[#E2E9E2] hover:text-white hover:bg-[#1A4B64] hover:border-[#2A6887] text-xs font-medium transition-colors"
          >
            <LogOut size={14} className="text-[#B8C7C0]" />
            <span className="hidden sm:inline">Logout</span>
          </button>
        </div>
      </div>

      {isMobileMenuOpen && (
        <div className="lg:hidden absolute top-14 left-0 w-full bg-[#0C2A3A] border-b border-[#164258] py-2 px-4 flex flex-col gap-1 shadow-xl">
          {navLinks.map((link, idx) => (
            <NavLink
              key={idx}
              to={link.path}
              onClick={() => setIsMobileMenuOpen(false)}
              className={({ isActive }) => `
                flex items-center gap-3 px-3 py-2.5 rounded-lg text-sm font-medium transition-colors
                ${isActive ? 'bg-[#143D52] text-white' : 'text-[#E2E9E2] hover:bg-[#143D52]/60'}
              `}
            >
              <span className="opacity-80">{link.icon}</span>
              <span>{link.label}</span>
            </NavLink>
          ))}
        </div>
      )}
    </nav>
  );
}
