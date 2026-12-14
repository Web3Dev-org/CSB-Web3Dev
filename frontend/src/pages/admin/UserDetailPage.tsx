import React, { useEffect, useState } from "react";
import { Link, useParams } from "react-router";
import {
  ShieldCheck,
  ShieldOff,
  KeyRound,
  Ban,
  CheckCircle2,
  Pencil,
  Copy,
} from "lucide-react";
import { apiClient, unwrap, ApiProblemError } from "../../api";
import type { components } from "../../api/schema";

type AdminUserDetail = components["schemas"]["AdminUserDetail"];
type BookingSummary = components["schemas"]["BookingSummary"];
type StatusCode = "student" | "cadru" | "extern";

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

type ModalKind =
  | null
  | "verify"
  | "unverify"
  | "reset"
  | "resetResult"
  | "edit"
  | "deactivate"
  | "promote"
  | "demote";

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
  const [actionError, setActionError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [modal, setModal] = useState<ModalKind>(null);
  const [verifyStatus, setVerifyStatus] = useState<StatusCode>("student");
  const [tempPassword, setTempPassword] = useState<string | null>(null);
  const [editName, setEditName] = useState("");
  const [editPhone, setEditPhone] = useState("");

  const userId = Number(id);

  useEffect(() => {
    if (!id) return;
    let cancelled = false;
    unwrap(
      apiClient.GET("/admin/users/{id}", { params: { path: { id: userId } } }),
    )
      .then((data) => {
        if (!cancelled) {
          setUser(data);
          setError(null);
          setVerifyStatus(
            (data.suggestedStatus as StatusCode) ??
              (data.statusCode as StatusCode) ??
              "student",
          );
          setEditName(data.fullName);
          setEditPhone(data.phone ?? "");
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
  }, [id, userId]);

  const reload = async () => {
    const data = await unwrap(
      apiClient.GET("/admin/users/{id}", { params: { path: { id: userId } } }),
    );
    setUser(data);
  };

  const runAction = async (fn: () => Promise<unknown>) => {
    setBusy(true);
    setActionError(null);
    try {
      await fn();
      await reload();
      setModal(null);
    } catch (err) {
      setActionError(
        err instanceof ApiProblemError
          ? err.detail ?? err.message
          : err instanceof Error
            ? err.message
            : "Eroare la acțiune.",
      );
    } finally {
      setBusy(false);
    }
  };

  const handleVerify = () =>
    void runAction(async () => {
      await unwrap(
        apiClient.POST("/admin/users/{id}/verify", {
          params: { path: { id: userId } },
          body: { statusCode: verifyStatus },
        }),
      );
    });

  const handleUnverify = () =>
    void runAction(async () => {
      await unwrap(
        apiClient.POST("/admin/users/{id}/unverify", {
          params: { path: { id: userId } },
        }),
      );
    });

  const handleResetPassword = () =>
    void runAction(async () => {
      const result = await unwrap(
        apiClient.POST("/admin/users/{id}/reset-password", {
          params: { path: { id: userId } },
        }),
      );
      setTempPassword(result.temporaryPassword);
      setModal("resetResult");
    });

  const handleEdit = () =>
    void runAction(async () => {
      await unwrap(
        apiClient.PATCH("/admin/users/{id}", {
          params: { path: { id: userId } },
          body: { fullName: editName.trim(), phone: editPhone.trim() || null },
        }),
      );
    });

  const handlePromote = () =>
    void runAction(async () => {
      await unwrap(
        apiClient.POST("/admin/users/{id}/promote", {
          params: { path: { id: userId } },
        }),
      );
    });

  const handleDemote = () =>
    void runAction(async () => {
      await unwrap(
        apiClient.POST("/admin/users/{id}/demote", {
          params: { path: { id: userId } },
        }),
      );
    });

  const handleToggleActive = () =>
    void runAction(async () => {
      if (user?.isActive) {
        await unwrap(
          apiClient.POST("/admin/users/{id}/deactivate", {
            params: { path: { id: userId } },
          }),
        );
      } else {
        await unwrap(
          apiClient.POST("/admin/users/{id}/reactivate", {
            params: { path: { id: userId } },
          }),
        );
      }
    });

  if (loading) {
    return (
      <p className="py-8 text-center text-slate-400">Se încarcă detaliile...</p>
    );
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

  const btnBase =
    "inline-flex items-center gap-1.5 rounded-xl border px-3.5 py-2 text-xs font-semibold transition disabled:opacity-50";

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <Link to="/admin/users" className="text-sm text-sky-400 hover:text-sky-300">
          ← Înapoi la utilizatori
        </Link>
      </div>

      {actionError && (
        <div className="rounded-xl border border-rose-700/60 bg-rose-950/50 px-4 py-3 text-sm text-rose-300">
          {actionError}
        </div>
      )}

      {/* Date cont + acțiuni */}
      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-5 shadow-sm">
        <h2 className="mb-4 text-base font-bold text-white">
          {user.fullName}
          <span className="ml-2 text-sm font-normal text-slate-400">
            {user.email}
          </span>
        </h2>
        <dl className="mb-5 grid grid-cols-1 gap-3 text-sm sm:grid-cols-2 lg:grid-cols-3">
          <div>
            <dt className="text-xs font-semibold text-slate-500">Telefon</dt>
            <dd className="text-slate-200">{user.phone ?? "—"}</dd>
          </div>
          <div>
            <dt className="text-xs font-semibold text-slate-500">Rol</dt>
            <dd className="text-slate-200">
              {user.role === "admin" ? "Admin" : "Utilizator"}
            </dd>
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
            <dt className="text-xs font-semibold text-slate-500">
              Sugestie statut (din email)
            </dt>
            <dd className="text-slate-200">
              {user.suggestedStatus
                ? (STATUS_LABELS[user.suggestedStatus] ?? user.suggestedStatus)
                : "—"}
            </dd>
          </div>
        </dl>

        {/* Acțiuni admin (KAN-94 / KAN-95) */}
        <div className="flex flex-wrap gap-2 border-t border-slate-800 pt-4">
          {user.statusVerified ? (
            <button
              type="button"
              disabled={busy}
              onClick={() => setModal("unverify")}
              className={`${btnBase} border-amber-700/70 text-amber-400 hover:bg-amber-600 hover:text-white`}
            >
              <ShieldOff className="w-4 h-4" /> Anulează verificarea
            </button>
          ) : (
            <button
              type="button"
              disabled={busy}
              onClick={() => setModal("verify")}
              className={`${btnBase} border-emerald-700/70 text-emerald-400 hover:bg-emerald-600 hover:text-white`}
            >
              <ShieldCheck className="w-4 h-4" /> Verifică statutul
            </button>
          )}
          <button
            type="button"
            disabled={busy}
            onClick={() => setModal("reset")}
            className={`${btnBase} border-[#4a80bd] text-[#79b4f5] hover:bg-[#64a3e8] hover:text-[#0c1624]`}
          >
            <KeyRound className="w-4 h-4" /> Resetează parola
          </button>
          <button
            type="button"
            disabled={busy}
            onClick={() => setModal("edit")}
            className={`${btnBase} border-slate-600 text-slate-300 hover:bg-slate-700`}
          >
            <Pencil className="w-4 h-4" /> Editează date
          </button>
          <button
            type="button"
            disabled={busy}
            onClick={() => setModal("deactivate")}
            className={`${btnBase} ${
              user.isActive
                ? "border-rose-700/70 text-rose-400 hover:bg-rose-600 hover:text-white"
                : "border-emerald-700/70 text-emerald-400 hover:bg-emerald-600 hover:text-white"
            }`}
          >
            {user.isActive ? (
              <>
                <Ban className="w-4 h-4" /> Dezactivează cont
              </>
            ) : (
              <>
                <CheckCircle2 className="w-4 h-4" /> Reactivează cont
              </>
            )}
          </button>
          {user.role === "admin" ? (
            <button
              type="button"
              disabled={busy}
              onClick={() => setModal("demote")}
              className={`${btnBase} border-amber-700/70 text-amber-400 hover:bg-amber-600 hover:text-white`}
            >
              <ShieldOff className="w-4 h-4" /> Retrage drepturi admin
            </button>
          ) : (
            <button
              type="button"
              disabled={busy}
              onClick={() => setModal("promote")}
              className={`${btnBase} border-sky-700/70 text-sky-400 hover:bg-sky-600 hover:text-white`}
            >
              <ShieldCheck className="w-4 h-4" /> Promovează ca admin
            </button>
          )}
        </div>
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
                    <td className="py-3 pl-2 font-medium text-slate-100">
                      {b.facilityName}
                    </td>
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

      {/* Modale */}
      {modal !== null && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4">
          <div className="w-full max-w-md rounded-2xl border border-slate-700/60 bg-[#162235] p-6 shadow-2xl">
            {modal === "verify" && (
              <>
                <h3 className="mb-3 text-lg font-bold text-white">
                  Verifică statutul lui {user.fullName}
                </h3>
                <p className="mb-3 text-xs text-slate-400">
                  Confirmând, contul devine eligibil pentru reducerea asociată
                  statutului (ex. Student 50%). Rezervările noi vor primi
                  reducerea; cele existente rămân neschimbate.
                </p>
                <select
                  value={verifyStatus}
                  onChange={(e) => setVerifyStatus(e.target.value as StatusCode)}
                  className="mb-4 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
                >
                  <option value="student">Student (50%)</option>
                  <option value="cadru">Cadru didactic (25%)</option>
                  <option value="extern">Extern (0%)</option>
                </select>
                <div className="flex justify-end gap-2">
                  <button
                    type="button"
                    onClick={() => setModal(null)}
                    className="rounded-xl border border-slate-600 px-4 py-2 text-sm text-slate-300 hover:bg-slate-700"
                  >
                    Anulează
                  </button>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={handleVerify}
                    className="rounded-xl bg-emerald-600 px-4 py-2 text-sm font-semibold text-white hover:bg-emerald-500 disabled:opacity-50"
                  >
                    Confirmă verificarea
                  </button>
                </div>
              </>
            )}

            {modal === "unverify" && (
              <>
                <h3 className="mb-3 text-lg font-bold text-white">
                  Anulează verificarea?
                </h3>
                <p className="mb-4 text-xs text-slate-400">
                  Reducerea dispare la următoarea rezervare nouă a utilizatorului.
                </p>
                <div className="flex justify-end gap-2">
                  <button
                    type="button"
                    onClick={() => setModal(null)}
                    className="rounded-xl border border-slate-600 px-4 py-2 text-sm text-slate-300 hover:bg-slate-700"
                  >
                    Renunță
                  </button>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={handleUnverify}
                    className="rounded-xl bg-amber-600 px-4 py-2 text-sm font-semibold text-white hover:bg-amber-500 disabled:opacity-50"
                  >
                    Da, anulează verificarea
                  </button>
                </div>
              </>
            )}

            {modal === "reset" && (
              <>
                <h3 className="mb-3 text-lg font-bold text-white">
                  Resetează parola lui {user.fullName}?
                </h3>
                <p className="mb-4 text-xs text-slate-400">
                  Se generează o parolă temporară afișată o singură dată. Toate
                  sesiunile (token-urile JWT) existente ale utilizatorului sunt
                  invalidate imediat.
                </p>
                <div className="flex justify-end gap-2">
                  <button
                    type="button"
                    onClick={() => setModal(null)}
                    className="rounded-xl border border-slate-600 px-4 py-2 text-sm text-slate-300 hover:bg-slate-700"
                  >
                    Anulează
                  </button>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={handleResetPassword}
                    className="rounded-xl bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
                  >
                    Generează parolă temporară
                  </button>
                </div>
              </>
            )}

            {modal === "resetResult" && (
              <>
                <h3 className="mb-3 text-lg font-bold text-white">
                  Parolă temporară generată
                </h3>
                <p className="mb-3 text-xs text-amber-300">
                  Afișată o singură dată — transmiteți-o utilizatorului acum.
                </p>
                <div className="mb-4 flex items-center justify-between rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2.5 font-mono text-sm text-emerald-300">
                  <span>{tempPassword}</span>
                  <button
                    type="button"
                    title="Copiază"
                    onClick={() => void navigator.clipboard.writeText(tempPassword ?? "")}
                    className="text-slate-400 hover:text-white"
                  >
                    <Copy className="w-4 h-4" />
                  </button>
                </div>
                <div className="flex justify-end">
                  <button
                    type="button"
                    onClick={() => {
                      setModal(null);
                      setTempPassword(null);
                    }}
                    className="rounded-xl bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500"
                  >
                    Am notat parola
                  </button>
                </div>
              </>
            )}

            {modal === "edit" && (
              <>
                <h3 className="mb-3 text-lg font-bold text-white">Editează date</h3>
                <label className="mb-3 block text-xs font-semibold text-slate-400">
                  Nume complet
                  <input
                    type="text"
                    value={editName}
                    onChange={(e) => setEditName(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
                  />
                </label>
                <label className="mb-4 block text-xs font-semibold text-slate-400">
                  Telefon
                  <input
                    type="text"
                    value={editPhone}
                    onChange={(e) => setEditPhone(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
                  />
                </label>
                <div className="flex justify-end gap-2">
                  <button
                    type="button"
                    onClick={() => setModal(null)}
                    className="rounded-xl border border-slate-600 px-4 py-2 text-sm text-slate-300 hover:bg-slate-700"
                  >
                    Anulează
                  </button>
                  <button
                    type="button"
                    disabled={busy || editName.trim().length < 2}
                    onClick={handleEdit}
                    className="rounded-xl bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
                  >
                    Salvează
                  </button>
                </div>
              </>
            )}

            {modal === "promote" && (
              <>
                <h3 className="mb-3 text-lg font-bold text-white">
                  Promovezi pe {user.fullName} ca admin?
                </h3>
                <p className="mb-4 text-xs text-slate-400">
                  Efectul este imediat (rolul se re-citește din baza de date la
                  fiecare request). Adminii pot gestiona facilități, utilizatori,
                  setări și auditul.
                </p>
                <div className="flex justify-end gap-2">
                  <button
                    type="button"
                    onClick={() => setModal(null)}
                    className="rounded-xl border border-slate-600 px-4 py-2 text-sm text-slate-300 hover:bg-slate-700"
                  >
                    Anulează
                  </button>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={handlePromote}
                    className="rounded-xl bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
                  >
                    Confirmă promovarea
                  </button>
                </div>
              </>
            )}

            {modal === "demote" && (
              <>
                <h3 className="mb-3 text-lg font-bold text-white">
                  Retragi drepturile de admin lui {user.fullName}?
                </h3>
                <p className="mb-4 text-xs text-slate-400">
                  Contul devine utilizator obișnuit. Nu se poate retrograda ultimul
                  admin activ.
                </p>
                <div className="flex justify-end gap-2">
                  <button
                    type="button"
                    onClick={() => setModal(null)}
                    className="rounded-xl border border-slate-600 px-4 py-2 text-sm text-slate-300 hover:bg-slate-700"
                  >
                    Anulează
                  </button>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={handleDemote}
                    className="rounded-xl bg-amber-600 px-4 py-2 text-sm font-semibold text-white hover:bg-amber-500 disabled:opacity-50"
                  >
                    Confirmă retragerea
                  </button>
                </div>
              </>
            )}

            {modal === "deactivate" && (
              <>
                <h3 className="mb-3 text-lg font-bold text-white">
                  {user.isActive ? "Dezactivezi contul?" : " Reactivezi contul?"}
                </h3>
                <p className="mb-4 text-xs text-slate-400">
                  {user.isActive
                    ? "Contul dezactivat nu se mai poate autentifica, iar token-urile existente sunt respinse imediat."
                    : "Contul va putea din nou să se autentifice."}
                </p>
                <div className="flex justify-end gap-2">
                  <button
                    type="button"
                    onClick={() => setModal(null)}
                    className="rounded-xl border border-slate-600 px-4 py-2 text-sm text-slate-300 hover:bg-slate-700"
                  >
                    Anulează
                  </button>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={handleToggleActive}
                    className={`rounded-xl px-4 py-2 text-sm font-semibold text-white disabled:opacity-50 ${
                      user.isActive
                        ? "bg-rose-600 hover:bg-rose-500"
                        : "bg-emerald-600 hover:bg-emerald-500"
                    }`}
                  >
                    Confirmă
                  </button>
                </div>
              </>
            )}
          </div>
        </div>
      )}
    </div>
  );
};

export default UserDetailPage;
