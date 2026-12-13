import React, { useEffect, useState } from "react";
import { Ban, CheckCircle2, Pencil, Plus } from "lucide-react";
import { apiClient, unwrap, ApiProblemError } from "../../api";
import type { components } from "../../api/schema";

type Equipment = components["schemas"]["Equipment"];

interface FormState {
  name: string;
  price: string;
  stock: string; // gol = nelimitat
}

const emptyForm = (): FormState => ({ name: "", price: "0", stock: "" });

export const EquipmentPage: React.FC = () => {
  const [items, setItems] = useState<Equipment[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<Equipment | null>(null);
  const [form, setForm] = useState<FormState>(emptyForm());
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let cancelled = false;
    unwrap(
      apiClient.GET("/admin/equipment", {
        params: { query: { includeInactive: true } },
      }),
    )
      .then((data) => {
        if (!cancelled) {
          setItems(data);
          setError(null);
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(
            err instanceof Error ? err.message : "Nu s-a putut încărca lista.",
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

  const reload = async () => {
    const data = await unwrap(
      apiClient.GET("/admin/equipment", {
        params: { query: { includeInactive: true } },
      }),
    );
    setItems(data);
  };

  const openCreate = () => {
    setEditing(null);
    setForm(emptyForm());
    setModalOpen(true);
  };

  const openEdit = (item: Equipment) => {
    setEditing(item);
    setForm({
      name: item.name,
      price: String(item.price),
      stock: item.stock != null ? String(item.stock) : "",
    });
    setModalOpen(true);
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setSaving(true);
    const stockValue = form.stock.trim() === "" ? null : Number(form.stock);
    try {
      if (editing) {
        await unwrap(
          apiClient.PATCH("/admin/equipment/{id}", {
            params: { path: { id: editing.id } },
            body: { name: form.name.trim(), price: Number(form.price), stock: stockValue },
          }),
        );
      } else {
        await unwrap(
          apiClient.POST("/admin/equipment", {
            body: { name: form.name.trim(), price: Number(form.price), stock: stockValue },
          }),
        );
      }
      setModalOpen(false);
      await reload();
    } catch (err) {
      setError(
        err instanceof ApiProblemError
          ? err.detail ?? err.message
          : "Eroare la salvarea echipamentului.",
      );
    } finally {
      setSaving(false);
    }
  };

  const handleToggleActive = async (item: Equipment) => {
    setError(null);
    try {
      if (item.isActive === false) {
        await unwrap(
          apiClient.PATCH("/admin/equipment/{id}", {
            params: { path: { id: item.id } },
            body: { isActive: true },
          }),
        );
      } else {
        await unwrap(
          apiClient.DELETE("/admin/equipment/{id}", {
            params: { path: { id: item.id } },
          }),
        );
      }
      await reload();
    } catch (err) {
      setError(
        err instanceof ApiProblemError
          ? err.detail ?? err.message
          : "Eroare la schimbarea stării.",
      );
    }
  };

  return (
    <div className="space-y-4">
      {error && (
        <div className="rounded-xl border border-rose-700/60 bg-rose-950/50 px-4 py-3 text-sm text-rose-300">
          {error}
        </div>
      )}

      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-5 shadow-sm">
        <div className="mb-3 flex items-center justify-between">
          <h2 className="text-base font-bold text-white">Echipamente</h2>
          <button
            type="button"
            onClick={openCreate}
            className="inline-flex items-center gap-1.5 rounded-xl border border-[#4a80bd] px-4 py-1.5 text-xs font-semibold text-[#79b4f5] transition hover:bg-[#64a3e8] hover:text-[#0c1624]"
          >
            <Plus className="w-4 h-4" /> Adaugă echipament
          </button>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-slate-700/60 text-xs font-semibold text-slate-400">
                <th className="py-3 pl-2">Nume</th>
                <th className="py-3">Preț</th>
                <th className="py-3">Stoc</th>
                <th className="py-3">Stare</th>
                <th className="py-3 pr-2 text-right">
                  <span className="sr-only">Acțiuni</span>
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/80 text-sm">
              {loading ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    Se încarcă...
                  </td>
                </tr>
              ) : items.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    Nu există echipamente.
                  </td>
                </tr>
              ) : (
                items.map((item) => (
                  <tr key={item.id} className="transition hover:bg-slate-800/30">
                    <td className="py-3 pl-2 font-medium text-slate-100">
                      {item.name}
                    </td>
                    <td className="py-3 text-slate-300">{item.price} RON</td>
                    <td className="py-3 text-slate-300">
                      {item.stock == null ? "nelimitat" : item.stock}
                    </td>
                    <td className="py-3">
                      <span
                        className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                          item.isActive === false
                            ? "bg-rose-950/90 text-rose-400 border border-rose-700/40"
                            : "bg-emerald-950/90 text-emerald-400 border border-emerald-700/40"
                        }`}
                      >
                        {item.isActive === false ? "Inactiv" : "Activ"}
                      </span>
                    </td>
                    <td className="py-3 pr-2">
                      <div className="flex items-center justify-end gap-2">
                        <button
                          type="button"
                          title="Editează"
                          onClick={() => openEdit(item)}
                          className="rounded-xl border border-slate-600 bg-transparent p-1.5 text-slate-300 transition hover:bg-slate-700"
                        >
                          <Pencil className="w-4 h-4" />
                        </button>
                        <button
                          type="button"
                          title={item.isActive === false ? "Activează" : "Dezactivează"}
                          onClick={() => void handleToggleActive(item)}
                          className={`rounded-xl border bg-transparent p-1.5 transition ${
                            item.isActive === false
                              ? "border-emerald-700/70 text-emerald-400 hover:bg-emerald-600 hover:text-white"
                              : "border-rose-700/70 text-rose-400 hover:bg-rose-600 hover:text-white"
                          }`}
                        >
                          {item.isActive === false ? (
                            <CheckCircle2 className="w-4 h-4" />
                          ) : (
                            <Ban className="w-4 h-4" />
                          )}
                        </button>
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </section>

      {modalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4">
          <div className="w-full max-w-md rounded-2xl border border-slate-700/60 bg-[#162235] p-6 shadow-2xl">
            <h2 className="mb-4 text-lg font-bold text-white">
              {editing ? `Editează: ${editing.name}` : "Echipament nou"}
            </h2>
            <form onSubmit={handleSave} className="space-y-4">
              <label className="block text-xs font-semibold text-slate-400">
                Nume
                <input
                  type="text"
                  required
                  minLength={2}
                  maxLength={100}
                  value={form.name}
                  onChange={(e) => setForm({ ...form, name: e.target.value })}
                  className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
                />
              </label>
              <label className="block text-xs font-semibold text-slate-400">
                Preț unitar (RON)
                <input
                  type="number"
                  min={0}
                  step="0.01"
                  required
                  value={form.price}
                  onChange={(e) => setForm({ ...form, price: e.target.value })}
                  className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
                />
              </label>
              <label className="block text-xs font-semibold text-slate-400">
                Stoc (gol = nelimitat)
                <input
                  type="number"
                  min={0}
                  value={form.stock}
                  onChange={(e) => setForm({ ...form, stock: e.target.value })}
                  className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
                />
              </label>
              <div className="flex justify-end gap-2 pt-1">
                <button
                  type="button"
                  onClick={() => setModalOpen(false)}
                  className="rounded-xl border border-slate-600 px-4 py-2 text-sm text-slate-300 hover:bg-slate-700"
                >
                  Anulează
                </button>
                <button
                  type="submit"
                  disabled={saving}
                  className="rounded-xl bg-sky-600 px-5 py-2 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
                >
                  {saving ? "Se salvează..." : "Salvează"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

export default EquipmentPage;
