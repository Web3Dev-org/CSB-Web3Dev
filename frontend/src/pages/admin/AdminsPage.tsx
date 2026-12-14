import React, { useEffect, useState } from "react";
import { Link } from "react-router";
import { ShieldCheck } from "lucide-react";
import { apiClient, unwrap } from "../../api";
import type { components } from "../../api/schema";

type AdminUser = components["schemas"]["AdminUser"];

function formatDateTime(iso: string): string {
  return new Date(iso).toLocaleString("ro-RO", {
    dateStyle: "short",
    timeStyle: "short",
  });
}

export const AdminsPage: React.FC = () => {
  const [admins, setAdmins] = useState<AdminUser[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    unwrap(apiClient.GET("/admin/admins"))
      .then((data) => {
        if (!cancelled) {
          setAdmins(data);
          setError(null);
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(
            err instanceof Error ? err.message : "Nu s-au putut încărca adminii.",
          );
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  return (
    <div className="space-y-4">
      {error && (
        <div className="rounded-xl border border-rose-700/60 bg-rose-950/50 px-4 py-3 text-sm text-rose-300">
          {error}
        </div>
      )}

      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-5 shadow-sm">
        <h2 className="mb-1 text-base font-bold text-white">Administratori</h2>
        <p className="mb-4 text-xs text-slate-400">
          Adminii noi se adaugă din tab-ul Utilizatori (buton „Promovează ca
          admin” în detaliul unui cont). Primul admin este seed-uit la instalare
          din variabilele de mediu.
        </p>

        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-slate-700/60 text-xs font-semibold text-slate-400">
                <th className="py-3 pl-2">Admin</th>
                <th className="py-3">Email</th>
                <th className="py-3">Ultimul login</th>
                <th className="py-3">Stare</th>
                <th className="py-3 pr-2 text-right">
                  <span className="sr-only">Detaliu</span>
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/80 text-sm">
              {loading ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    Se încarcă adminii...
                  </td>
                </tr>
              ) : admins.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    Nu există admini.
                  </td>
                </tr>
              ) : (
                admins.map((a) => (
                  <tr key={a.id} className="transition hover:bg-slate-800/30">
                    <td className="py-3 pl-2 font-medium text-slate-100">
                      <span className="inline-flex items-center gap-1.5">
                        <ShieldCheck className="w-4 h-4 text-sky-400" />
                        {a.fullName}
                      </span>
                    </td>
                    <td className="py-3 text-slate-300">{a.email}</td>
                    <td className="py-3 text-slate-400">
                      {a.lastLoginAt ? formatDateTime(a.lastLoginAt) : "—"}
                    </td>
                    <td className="py-3">
                      <span
                        className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                          a.isActive
                            ? "bg-emerald-950/90 text-emerald-400 border border-emerald-700/40"
                            : "bg-rose-950/90 text-rose-400 border border-rose-700/40"
                        }`}
                      >
                        {a.isActive ? "Activ" : "Inactiv"}
                      </span>
                    </td>
                    <td className="py-3 pr-2 text-right text-xs">
                      <Link
                        to={`/admin/users/${a.id}`}
                        className="text-sky-400 hover:text-sky-300"
                      >
                        Detaliu →
                      </Link>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
};

export default AdminsPage;
