import React from "react";
import { NavLink, Navigate, Outlet } from "react-router";

interface AdminTab {
  to: string;
  label: string;
}

// Tab-urile panoului de administrare (KAN-91 … KAN-98)
const TABS: AdminTab[] = [
  { to: "/admin/overview", label: "Prezentare generală" },
  { to: "/admin/requests", label: "Cereri" },
  { to: "/admin/calendar", label: "Calendar" },
  { to: "/admin/blocks", label: "Blocări" },
  { to: "/admin/facilities", label: "Facilități" },
  { to: "/admin/users", label: "Utilizatori" },
  { to: "/admin/admins", label: "Admini" },
  { to: "/admin/equipment", label: "Echipamente" },
  { to: "/admin/settings", label: "Setări" },
  { to: "/admin/audit", label: "Audit" },
];

export const AdminLayout: React.FC = () => {
  return (
    <div className="min-h-screen bg-[#0d1522] text-slate-100 font-sans">
      <main className="mx-auto max-w-6xl px-6 py-7">
        <h1 className="text-2xl font-bold tracking-tight text-white mb-5">
          Panou administrator
        </h1>

        <nav className="mb-6 flex flex-wrap gap-2 border-b border-slate-800 pb-3">
          {TABS.map((tab) => (
            <NavLink
              key={tab.to}
              to={tab.to}
              className={({ isActive }) =>
                `rounded-xl px-4 py-2 text-sm font-semibold transition ${
                  isActive
                    ? "bg-[#64a3e8] text-[#0c1624] shadow"
                    : "bg-[#0f1826] text-slate-300 hover:bg-[#131f30]"
                }`
              }
            >
              {tab.label}
            </NavLink>
          ))}
        </nav>

        <Outlet />
      </main>
    </div>
  );
};

export const AdminIndexRedirect: React.FC = () => (
  <Navigate to="/admin/overview" replace />
);

export default AdminLayout;
