import React, { useState } from "react";
import { Link, useNavigate } from "react-router";
import { Copy } from "lucide-react";
import { apiClient, unwrap, ApiProblemError } from "../../api";

type StatusCode = "student" | "cadru" | "extern";

export const CreateUserPage: React.FC = () => {
  const navigate = useNavigate();
  const [email, setEmail] = useState("");
  const [fullName, setFullName] = useState("");
  const [phone, setPhone] = useState("");
  const [password, setPassword] = useState("");
  const [statusCode, setStatusCode] = useState<StatusCode>("student");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [created, setCreated] = useState<{
    id: number;
    temporaryPassword: string | null;
  } | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setBusy(true);
    try {
      const result = await unwrap(
        apiClient.POST("/admin/users", {
          body: {
            email: email.trim(),
            fullName: fullName.trim(),
            phone: phone.trim() || null,
            password: password || null,
            statusCode,
          },
        }),
      );
      setCreated({
        id: result.id,
        temporaryPassword: result.temporaryPassword ?? null,
      });
    } catch (err) {
      setError(
        err instanceof ApiProblemError
          ? err.detail ?? err.message
          : err instanceof Error
            ? err.message
            : "Eroare la crearea contului.",
      );
    } finally {
      setBusy(false);
    }
  };

  if (created) {
    return (
      <div className="mx-auto max-w-lg space-y-4">
        <div className="rounded-2xl border border-emerald-700/60 bg-[#162235] p-6 shadow-sm">
          <h2 className="mb-2 text-lg font-bold text-emerald-400">
            Cont creat cu succes
          </h2>
          {created.temporaryPassword ? (
            <>
              <p className="mb-3 text-xs text-amber-300">
                Parolă temporară generată — afișată o singură dată, transmiteți-o
                studentului acum.
              </p>
              <div className="mb-4 flex items-center justify-between rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2.5 font-mono text-sm text-emerald-300">
                <span>{created.temporaryPassword}</span>
                <button
                  type="button"
                  title="Copiază"
                  onClick={() =>
                    void navigator.clipboard.writeText(created.temporaryPassword ?? "")
                  }
                  className="text-slate-400 hover:text-white"
                >
                  <Copy className="w-4 h-4" />
                </button>
              </div>
            </>
          ) : (
            <p className="mb-4 text-sm text-slate-300">
              Contul a fost creat cu parola furnizată în formular.
            </p>
          )}
          <div className="flex gap-2">
            <button
              type="button"
              onClick={() => navigate(`/admin/users/${created.id}`)}
              className="rounded-xl bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500"
            >
              Vezi contul
            </button>
            <button
              type="button"
              onClick={() => navigate("/admin/users")}
              className="rounded-xl border border-slate-600 px-4 py-2 text-sm text-slate-300 hover:bg-slate-700"
            >
              Înapoi la listă
            </button>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-lg space-y-4">
      <Link to="/admin/users" className="text-sm text-sky-400 hover:text-sky-300">
        ← Înapoi la utilizatori
      </Link>

      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-6 shadow-sm">
        <h2 className="mb-4 text-lg font-bold text-white">Adaugă student</h2>

        {error && (
          <div className="mb-4 rounded-xl border border-rose-700/60 bg-rose-950/50 px-4 py-3 text-sm text-rose-300">
            {error}
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          <label className="block text-xs font-semibold text-slate-400">
            Email *
            <input
              type="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="nume@student.usv.ro"
              className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
            />
          </label>
          <label className="block text-xs font-semibold text-slate-400">
            Nume complet *
            <input
              type="text"
              required
              minLength={2}
              value={fullName}
              onChange={(e) => setFullName(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
            />
          </label>
          <label className="block text-xs font-semibold text-slate-400">
            Telefon (opțional)
            <input
              type="text"
              value={phone}
              onChange={(e) => setPhone(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
            />
          </label>
          <label className="block text-xs font-semibold text-slate-400">
            Parolă (opțional — dacă lipsește se generează una temporară)
            <input
              type="password"
              minLength={8}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
            />
          </label>
          <label className="block text-xs font-semibold text-slate-400">
            Statut inițial
            <select
              value={statusCode}
              onChange={(e) => setStatusCode(e.target.value as StatusCode)}
              className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
            >
              <option value="student">Student</option>
              <option value="cadru">Cadru didactic</option>
              <option value="extern">Extern</option>
            </select>
          </label>
          <p className="text-[11px] text-slate-500">
            Contul este creat cu rol de utilizator și statut neverificat; verificarea
            se face ulterior din panoul admin.
          </p>
          <div className="flex justify-end gap-2 pt-1">
            <button
              type="button"
              onClick={() => navigate("/admin/users")}
              className="rounded-xl border border-slate-600 px-4 py-2 text-sm text-slate-300 hover:bg-slate-700"
            >
              Anulează
            </button>
            <button
              type="submit"
              disabled={busy}
              className="rounded-xl bg-sky-600 px-5 py-2 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
            >
              {busy ? "Se creează..." : "Creează cont"}
            </button>
          </div>
        </form>
      </section>
    </div>
  );
};

export default CreateUserPage;
