import React, { useEffect, useState } from "react";
import { Link, useParams } from "react-router";
import { apiClient, unwrap } from "../../api";
import type { components } from "../../api/schema";

type AdminUserDetail = components["schemas"]["AdminUserDetail"];
type BookingSummary = components["schemas"]["BookingSummary"];

const STATUS_LABELS: Record<string, string> = {
  student: "Student",
  cadru: "Cadru",
  extern: "Extern",
};

const BOOKING_STATUS_LABELS: Record<string, string> = {
  in_asteptare: "În așteptare",
  aprobata: "Aprobată",
  respinsa: "Respinsă",
  anulata: "Anulată",
  finalizata: "Finalizată",
};

function formatDateTime(iso: string): string {
  return new Date(iso).toLocaleString("ro-RO", {
    dateStyle: "short",
    timeStyle: "short",
  });
}

export const UserDetailPage: React.FC = () => {
  const { id } = useParams<{ id: string }>();
  const [user, setUser] = useState<AdminUserDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!id) return;
    let cancelled = false;
    unwrap(
      apiClient.GET("/admin/users/{id}", { params: { path: { id: Number(id) } } }),
    )
      .then((data) => {
        if (!cancelled) {
          setUser(data);
          setError(null);
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(
            err instanceof Error
              ? err.message
              : "Nu s-a putut încărca utilizatorul.",
          );
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [id]);

  if (loading) {
    return <p className="py-8 text-center text-slate-400">Se încarcă detaliile...</p>;
  }

  if (error || !user) {
    return (
      <div className="space-y-4">
        <Link to="/admin/users" className="text-sm text-sky-400 hover:text-sky-300">
          ← Înapoi la utilizatori
        </Link>
        <div className="rounded-xl border border-rose-700/60 bg-rose-950/50 px-4 py-3 text-sm text-rose-300">
          {error ?? "Utilizator negăsit."}
        </div>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <Link to="/admin/users" className="text-sm text-sky-400 hover:text-sky-300">
          ← Înapoi la utilizatori
        </Link>
      </div>

      {/* Date cont */}
      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-5 shadow-sm">
        <h2 className="mb-4 text-base font-bold text-white">
          {user.fullName}
          <span className="ml-2 text-sm font-normal text-slate-400">{user.email}</span>
        </h2>
        <dl className="grid grid-cols-1 gap-3 text-sm sm:grid-cols-2 lg:grid-cols-3">
          <div>
            <dt className="text-xs font-semibold text-slate-500">Telefon</dt>
            <dd className="text-slate-200">{user.phone ?? "—"}</dd>
          </div>
          <div>
            <dt className="text-xs font-semibold text-slate-500">Rol</dt>
            <dd className="text-slate-200">{user.role === "admin" ? "Admin" : "Utilizator"}</dd>
          </div>
          <div>
            <dt className="text-xs font-semibold text-slate-500">Statut</dt>
            <dd className="text-slate-200">
              {STATUS_LABELS[user.statusCode] ?? user.statusCode}
              {user.statusVerified ? (
                <span className="ml-2 inline-flex items-center rounded-full bg-emerald-950/90 px-2 py-0.5 text-xs font-semibold text-emerald-400 border border-emerald-700/40">
                  Verificat
                </span>
              ) : (
                <span className="ml-2 inline-flex items-center rounded-full bg-amber-950/90 px-2 py-0.5 text-xs font-semibold text-amber-400 border border-amber-700/40">
                  Neverificat
                </span>
              )}
            </dd>
          </div>
          <div>
            <dt className="text-xs font-semibold text-slate-500">Stare cont</dt>
            <dd className="text-slate-200">{user.isActive ? "Activ" : "Inactiv"}</dd>
          </div>
          <div>
            <dt className="text-xs font-semibold text-slate-500">Creat la</dt>
            <dd className="text-slate-200">{formatDateTime(user.createdAt)}</dd>
          </div>
          <div>
            <dt className="text-xs font-semibold text-slate-500">Ultimul login</dt>
            <dd className="text-slate-200">
              {user.lastLoginAt ? formatDateTime(user.lastLoginAt) : "—"}
            </dd>
          </div>
          <div>
            <dt className="text-xs font-semibold text-slate-500">Rezervări totale</dt>
            <dd className="text-slate-200">{user.bookingsCount}</dd>
          </div>
          <div>
            <dt className="text-xs font-semibold text-slate-500">Sugestie statut (din email)</dt>
            <dd className="text-slate-200">
              {user.suggestedStatus
                ? (STATUS_LABELS[user.suggestedStatus] ?? user.suggestedStatus)
                : "—"}
            </dd>
          </div>
        </dl>
      </section>

      {/* Istoric rezervări */}
      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-5 shadow-sm">
        <h2 className="mb-3 text-base font-bold text-white">Ultimele rezervări</h2>
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-slate-700/60 text-xs font-semibold text-slate-400">
                <th className="py-3 pl-2">Facilitate</th>
                <th className="py-3">Start</th>
                <th className="py-3">Ore</th>
                <th className="py-3">Total</th>
                <th className="py-3 pr-2">Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/80 text-sm">
              {user.bookings.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-6 text-center text-slate-400">
                    Fără rezervări.
                  </td>
                </tr>
              ) : (
                user.bookings.map((b: BookingSummary) => (
                  <tr key={b.id} className="transition hover:bg-slate-800/30">
                    <td className="py-3 pl-2 font-medium text-slate-100">{b.facilityName}</td>
                    <td className="py-3 text-slate-300">{formatDateTime(b.startAt)}</td>
                    <td className="py-3 text-slate-300">{b.hoursCount}</td>
                    <td className="py-3 text-slate-300">{b.totalAmount} RON</td>
                    <td className="py-3 pr-2">
                      <span className="inline-flex items-center rounded-full bg-slate-800/90 px-2.5 py-0.5 text-xs font-semibold text-slate-300 border border-slate-700/60">
                        {BOOKING_STATUS_LABELS[b.status] ?? b.status}
                      </span>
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

export default UserDetailPage;
