import React, { useCallback, useEffect, useState } from "react";
import { useNavigate } from "react-router";
import { Plus, Search } from "lucide-react";
import { apiClient, unwrap } from "../../api";
import type { components } from "../../api/schema";

type AdminUser = components["schemas"]["AdminUser"];
type AdminUserPage = components["schemas"]["AdminUserPage"];

type StatusFilter = "all" | "student" | "cadru" | "extern";
type VerifiedFilter = "all" | "verified" | "unverified";
type RoleFilter = "all" | "user" | "admin";
type ActiveFilter = "all" | "active" | "inactive";

const STATUS_LABELS: Record<string, string> = {
  student: "Student",
  cadru: "Cadru",
  extern: "Extern",
};

export const UsersPage: React.FC = () => {
  const navigate = useNavigate();
  const [pageData, setPageData] = useState<AdminUserPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [q, setQ] = useState("");
  const [qInput, setQInput] = useState("");
  const [status, setStatus] = useState<StatusFilter>("all");
  const [verified, setVerified] = useState<VerifiedFilter>("all");
  const [role, setRole] = useState<RoleFilter>("all");
  const [active, setActive] = useState<ActiveFilter>("all");
  const [page, setPage] = useState(0);

  const fetchUsers = useCallback(
    (currentPage: number) =>
      unwrap(
        apiClient.GET("/admin/users", {
          params: {
            query: {
              ...(q ? { q } : {}),
              ...(status !== "all" ? { status } : {}),
              ...(verified === "verified"
                ? { verified: true }
                : verified === "unverified"
                  ? { verified: false }
                  : {}),
              ...(role !== "all" ? { role } : {}),
              ...(active === "active"
                ? { active: true }
                : active === "inactive"
                  ? { active: false }
                  : {}),
              page: currentPage,
              size: 20,
            },
          },
        }),
      ),
    [q, status, verified, role, active],
  );

  useEffect(() => {
    let cancelled = false;
    fetchUsers(page)
      .then((data) => {
        if (!cancelled) {
          setPageData(data);
          setError(null);
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(
            err instanceof Error
              ? err.message
              : "Nu s-au putut încărca utilizatorii.",
          );
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [fetchUsers, page]);

  const applySearch = () => {
    setPage(0);
    setQ(qInput.trim());
  };

  const users: AdminUser[] = pageData?.content ?? [];

  return (
    <div className="space-y-4">
      {error && (
        <div className="rounded-xl border border-rose-700/60 bg-rose-950/50 px-4 py-3 text-sm text-rose-300">
          {error}
        </div>
      )}

      {/* Bară căutare + filtre */}
      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-4 shadow-sm">
        <div className="flex flex-wrap items-center gap-2">
          <div className="relative flex-1 min-w-56">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-500" />
            <input
              type="text"
              value={qInput}
              onChange={(e) => setQInput(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") applySearch();
              }}
              placeholder="Caută după email sau nume..."
              className="w-full rounded-xl border border-slate-700/60 bg-[#0f1826] pl-9 pr-3 py-2 text-sm text-slate-100"
            />
          </div>
          <button
            type="button"
            onClick={applySearch}
            className="rounded-xl border border-[#4a80bd] px-4 py-2 text-xs font-semibold text-[#79b4f5] transition hover:bg-[#64a3e8] hover:text-[#0c1624]"
          >
            Caută
          </button>
          <select
            value={status}
            onChange={(e) => {
              setStatus(e.target.value as StatusFilter);
              setPage(0);
            }}
            className="rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-xs text-slate-200"
            title="Statut"
          >
            <option value="all">Toți (statut)</option>
            <option value="student">Studenți</option>
            <option value="cadru">Cadru</option>
            <option value="extern">Extern</option>
          </select>
          <select
            value={verified}
            onChange={(e) => {
              setVerified(e.target.value as VerifiedFilter);
              setPage(0);
            }}
            className="rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-xs text-slate-200"
            title="Verificare"
          >
            <option value="all">Toți (verificare)</option>
            <option value="verified">Verificați</option>
            <option value="unverified">Neverificați</option>
          </select>
          <select
            value={role}
            onChange={(e) => {
              setRole(e.target.value as RoleFilter);
              setPage(0);
            }}
            className="rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-xs text-slate-200"
            title="Rol"
          >
            <option value="all">Toți (rol)</option>
            <option value="user">Utilizatori</option>
            <option value="admin">Admini</option>
          </select>
          <select
            value={active}
            onChange={(e) => {
              setActive(e.target.value as ActiveFilter);
              setPage(0);
            }}
            className="rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-xs text-slate-200"
            title="Stare cont"
          >
            <option value="all">Toți (activ/inactiv)</option>
            <option value="active">Activi</option>
            <option value="inactive">Inactivi</option>
          </select>
          <button
            type="button"
            onClick={() => navigate("/admin/users/new")}
            className="inline-flex items-center gap-1.5 rounded-xl border border-[#4a80bd] px-4 py-2 text-xs font-semibold text-[#79b4f5] transition hover:bg-[#64a3e8] hover:text-[#0c1624]"
          >
            <Plus className="w-4 h-4" /> Adaugă student
          </button>
        </div>
      </section>

      {/* Tabel utilizatori */}
      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-5 shadow-sm">
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-slate-700/60 text-xs font-semibold text-slate-400">
                <th className="py-3 pl-2">Utilizator</th>
                <th className="py-3">Rol</th>
                <th className="py-3">Statut</th>
                <th className="py-3">Verificat</th>
                <th className="py-3">Rezervări</th>
                <th className="py-3">Stare</th>
                <th className="py-3 pr-2 text-right">
                  <span className="sr-only">Detaliu</span>
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/80 text-sm">
              {loading ? (
                <tr>
                  <td colSpan={7} className="py-8 text-center text-slate-400">
                    Se încarcă utilizatorii...
                  </td>
                </tr>
              ) : users.length === 0 ? (
                <tr>
                  <td colSpan={7} className="py-8 text-center text-slate-400">
                    Niciun utilizator pentru filtrele selectate.
                  </td>
                </tr>
              ) : (
                users.map((u) => (
                  <tr
                    key={u.id}
                    onClick={() => navigate(`/admin/users/${u.id}`)}
                    className="cursor-pointer transition hover:bg-slate-800/30"
                  >
                    <td className="py-3 pl-2">
                      <div className="font-medium text-slate-100">{u.fullName}</div>
                      <div className="text-xs text-slate-400">{u.email}</div>
                    </td>
                    <td className="py-3">
                      <span
                        className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                          u.role === "admin"
                            ? "bg-sky-950/90 text-sky-400 border border-sky-700/40"
                            : "bg-slate-800/90 text-slate-300 border border-slate-700/60"
                        }`}
                      >
                        {u.role === "admin" ? "Admin" : "User"}
                      </span>
                    </td>
                    <td className="py-3 text-slate-300">
                      {STATUS_LABELS[u.statusCode] ?? u.statusCode}
                      {u.suggestedStatus &&
                        u.suggestedStatus !== u.statusCode && (
                          <span className="ml-1 text-[11px] text-slate-500">
                            (sugestie: {STATUS_LABELS[u.suggestedStatus] ?? u.suggestedStatus})
                          </span>
                        )}
                    </td>
                    <td className="py-3">
                      {u.statusVerified ? (
                        <span className="inline-flex items-center rounded-full bg-emerald-950/90 px-2.5 py-0.5 text-xs font-semibold text-emerald-400 border border-emerald-700/40">
                          Verificat
                        </span>
                      ) : (
                        <span className="inline-flex items-center rounded-full bg-amber-950/90 px-2.5 py-0.5 text-xs font-semibold text-amber-400 border border-amber-700/40">
                          Neverificat
                        </span>
                      )}
                    </td>
                    <td className="py-3 text-slate-300">{u.bookingsCount}</td>
                    <td className="py-3">
                      <span
                        className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                          u.isActive
                            ? "bg-emerald-950/90 text-emerald-400 border border-emerald-700/40"
                            : "bg-rose-950/90 text-rose-400 border border-rose-700/40"
                        }`}
                      >
                        {u.isActive ? "Activ" : "Inactiv"}
                      </span>
                    </td>
                    <td className="py-3 pr-2 text-right text-xs text-sky-400">
                      Detaliu →
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        {/* Paginare */}
        {pageData && pageData.totalPages > 1 && (
          <div className="mt-4 flex items-center justify-between text-xs text-slate-400">
            <span>
              Pagina {pageData.page + 1} din {pageData.totalPages} (
              {pageData.totalElements} utilizatori)
            </span>
            <div className="flex gap-2">
              <button
                type="button"
                disabled={page === 0}
                onClick={() => setPage((p) => Math.max(0, p - 1))}
                className="rounded-xl border border-slate-600 px-3 py-1.5 disabled:opacity-40 hover:bg-slate-700"
              >
                ← Înapoi
              </button>
              <button
                type="button"
                disabled={page >= pageData.totalPages - 1}
                onClick={() => setPage((p) => p + 1)}
                className="rounded-xl border border-slate-600 px-3 py-1.5 disabled:opacity-40 hover:bg-slate-700"
              >
                Înainte →
              </button>
            </div>
          </div>
        )}
      </section>
    </div>
  );
};

export default UsersPage;
