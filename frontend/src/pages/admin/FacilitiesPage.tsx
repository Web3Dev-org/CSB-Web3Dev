import React, { useCallback, useEffect, useState } from "react";
import { Pencil, Plus, Ban, CheckCircle2 } from "lucide-react";
import { apiClient, unwrap, ApiProblemError } from "../../api";
import type { components } from "../../api/schema";

type Facility = components["schemas"]["Facility"];
type FacilityHours = components["schemas"]["FacilityHours"];

const WEEKDAYS = [
  "Luni",
  "Marți",
  "Miercuri",
  "Joi",
  "Vineri",
  "Sâmbătă",
  "Duminică",
];

const defaultHours = (): FacilityHours[] =>
  WEEKDAYS.map((_, idx) => ({
    weekday: idx + 1,
    openHour: 8,
    closeHour: 21,
  }));

interface FormState {
  name: string;
  description: string;
  pricePerHour: string;
  gameMultiplier: string;
  hours: FacilityHours[];
}

const emptyForm = (): FormState => ({
  name: "",
  description: "",
  pricePerHour: "0",
  gameMultiplier: "1.5",
  hours: defaultHours(),
});

export const FacilitiesPage: React.FC = () => {
  const [facilities, setFacilities] = useState<Facility[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<Facility | null>(null);
  const [form, setForm] = useState<FormState>(emptyForm());
  const [saving, setSaving] = useState(false);

  const load = useCallback(async () => {
    const data = await unwrap(
      apiClient.GET("/admin/facilities", {
        params: { query: { includeInactive: true } },
      }),
    );
    setFacilities(data);
  }, []);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const data = await unwrap(
          apiClient.GET("/admin/facilities", {
            params: { query: { includeInactive: true } },
          }),
        );
        if (!cancelled) setFacilities(data);
      } catch (err) {
        if (!cancelled) {
          setError(
            err instanceof Error
              ? err.message
              : "Nu s-au putut încărca facilitățile.",
          );
        }
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  const openCreate = () => {
    setEditing(null);
    setForm(emptyForm());
    setModalOpen(true);
  };

  const openEdit = (facility: Facility) => {
    setEditing(facility);
    const hours =
      facility.hours.length === 7
        ? [...facility.hours].sort((a, b) => a.weekday - b.weekday)
        : defaultHours();
    setForm({
      name: facility.name,
      description: facility.description ?? "",
      pricePerHour: String(facility.pricePerHour),
      gameMultiplier: String(facility.gameMultiplier),
      hours,
    });
    setModalOpen(true);
  };

  const setHour = (weekday: number, field: "openHour" | "closeHour", value: number) => {
    setForm((prev) => ({
      ...prev,
      hours: prev.hours.map((h) =>
        h.weekday === weekday ? { ...h, [field]: value } : h,
      ),
    }));
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setSaving(true);
    const body = {
      name: form.name.trim(),
      description: form.description.trim() || null,
      pricePerHour: Number(form.pricePerHour),
      gameMultiplier: Number(form.gameMultiplier),
      hours: form.hours,
    };
    try {
      if (editing) {
        await unwrap(
          apiClient.PATCH("/admin/facilities/{id}", {
            params: { path: { id: editing.id } },
            body: {
              name: body.name,
              description: body.description,
              pricePerHour: body.pricePerHour,
              gameMultiplier: body.gameMultiplier,
            },
          }),
        );
        await unwrap(
          apiClient.PUT("/admin/facilities/{id}/hours", {
            params: { path: { id: editing.id } },
            body: body.hours,
          }),
        );
      } else {
        await unwrap(apiClient.POST("/admin/facilities", { body }));
      }
      setModalOpen(false);
      await load();
    } catch (err) {
      setError(
        err instanceof ApiProblemError
          ? err.detail ?? err.message
          : "Eroare la salvarea facilității.",
      );
    } finally {
      setSaving(false);
    }
  };

  const handleToggleActive = async (facility: Facility) => {
    setError(null);
    try {
      if (facility.isActive === false) {
        await unwrap(
          apiClient.PATCH("/admin/facilities/{id}", {
            params: { path: { id: facility.id } },
            body: { isActive: true },
          }),
        );
      } else {
        await unwrap(
          apiClient.DELETE("/admin/facilities/{id}", {
            params: { path: { id: facility.id } },
          }),
        );
      }
      await load();
    } catch (err) {
      setError(
        err instanceof ApiProblemError
          ? err.detail ?? err.message
          : "Eroare la schimbarea stării facilității.",
      );
    }
  };

  return (
    <div className="space-y-6">
      {error && (
        <div className="rounded-xl border border-rose-700/60 bg-rose-950/50 px-4 py-3 text-sm text-rose-300">
          {error}
        </div>
      )}

      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-5 shadow-sm">
        <div className="mb-3 flex items-center justify-between">
          <h2 className="text-base font-bold text-white">Facilități sportive</h2>
          <button
            type="button"
            onClick={openCreate}
            className="inline-flex items-center gap-1.5 rounded-xl border border-[#4a80bd] bg-transparent px-4 py-1.5 text-xs font-semibold text-[#79b4f5] transition hover:bg-[#64a3e8] hover:text-[#0c1624]"
          >
            <Plus className="w-4 h-4" /> Adaugă sală nouă
          </button>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-slate-700/60 text-xs font-semibold text-slate-400">
                <th className="py-3 pl-2">Nume</th>
                <th className="py-3">Preț/oră</th>
                <th className="py-3">Multiplicator joc</th>
                <th className="py-3">Program</th>
                <th className="py-3">Stare</th>
                <th className="py-3 pr-2 text-right">
                  <span className="sr-only">Acțiuni</span>
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/80 text-sm">
              {loading ? (
                <tr>
                  <td colSpan={6} className="py-8 text-center text-slate-400">
                    Se încarcă facilitățile...
                  </td>
                </tr>
              ) : facilities.length === 0 ? (
                <tr>
                  <td colSpan={6} className="py-8 text-center text-slate-400">
                    Nu există facilități.
                  </td>
                </tr>
              ) : (
                facilities.map((f) => (
                  <tr key={f.id} className="transition hover:bg-slate-800/30">
                    <td className="py-3 pl-2 font-medium text-slate-100">
                      {f.name}
                      {f.isActive === false && (
                        <span className="ml-2 rounded-full border border-slate-600 bg-slate-800/70 px-2 py-0.5 text-[11px] text-slate-400">
                          inactivă
                        </span>
                      )}
                    </td>
                    <td className="py-3 text-slate-300">{f.pricePerHour} RON</td>
                    <td className="py-3 text-slate-300">×{f.gameMultiplier}</td>
                    <td className="py-3 text-slate-400">
                      {f.hours.length > 0
                        ? `${f.hours.reduce((m, h) => Math.min(m, h.openHour), 24)}:00–${f.hours.reduce((m, h) => Math.max(m, h.closeHour), 0)}:00`
                        : "—"}
                    </td>
                    <td className="py-3">
                      <span
                        className={`inline-flex items-center rounded-full px-3 py-0.5 text-xs font-semibold ${
                          f.isActive === false
                            ? "bg-slate-800/90 text-slate-400 border border-slate-600"
                            : "bg-emerald-950/90 text-emerald-400 border border-emerald-700/40"
                        }`}
                      >
                        {f.isActive === false ? "Inactivă" : "Activă"}
                      </span>
                    </td>
                    <td className="py-3 pr-2">
                      <div className="flex items-center justify-end gap-2">
                        <button
                          type="button"
                          title="Editează"
                          onClick={() => openEdit(f)}
                          className="rounded-xl border border-slate-600 bg-transparent p-1.5 text-slate-300 transition hover:bg-slate-700"
                        >
                          <Pencil className="w-4 h-4" />
                        </button>
                        <button
                          type="button"
                          title={
                            f.isActive === false ? "Reactivează" : "Dezactivează"
                          }
                          onClick={() => void handleToggleActive(f)}
                          className={`rounded-xl border bg-transparent p-1.5 transition ${
                            f.isActive === false
                              ? "border-emerald-700/70 text-emerald-400 hover:bg-emerald-600 hover:text-white"
                              : "border-rose-700/70 text-rose-400 hover:bg-rose-600 hover:text-white"
                          }`}
                        >
                          {f.isActive === false ? (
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
          <div className="max-h-[90vh] w-full max-w-lg overflow-y-auto rounded-2xl border border-slate-700/60 bg-[#162235] p-6 shadow-2xl">
            <h2 className="mb-4 text-lg font-bold text-white">
              {editing ? `Editează: ${editing.name}` : "Facilitate nouă"}
            </h2>
            <form onSubmit={handleSave} className="space-y-4">
              <label className="block text-xs font-semibold text-slate-400">
                Nume
                <input
                  type="text"
                  value={form.name}
                  onChange={(e) => setForm({ ...form, name: e.target.value })}
                  required
                  minLength={2}
                  maxLength={100}
                  className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
                />
              </label>
              <label className="block text-xs font-semibold text-slate-400">
                Descriere
                <textarea
                  value={form.description}
                  onChange={(e) =>
                    setForm({ ...form, description: e.target.value })
                  }
                  rows={2}
                  className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
                />
              </label>
              <div className="grid grid-cols-2 gap-3">
                <label className="block text-xs font-semibold text-slate-400">
                  Preț/oră (RON)
                  <input
                    type="number"
                    min={0}
                    step="0.01"
                    value={form.pricePerHour}
                    onChange={(e) =>
                      setForm({ ...form, pricePerHour: e.target.value })
                    }
                    required
                    className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
                  />
                </label>
                <label className="block text-xs font-semibold text-slate-400">
                  Multiplicator joc
                  <input
                    type="number"
                    min={0.01}
                    step="0.01"
                    value={form.gameMultiplier}
                    onChange={(e) =>
                      setForm({ ...form, gameMultiplier: e.target.value })
                    }
                    required
                    className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
                  />
                </label>
              </div>

              <div>
                <p className="mb-2 text-xs font-semibold text-slate-400">
                  Program săptămânal
                </p>
                <div className="space-y-2">
                  {form.hours.map((h) => (
                    <div
                      key={h.weekday}
                      className="grid grid-cols-[1fr_auto_auto] items-center gap-2 text-xs"
                    >
                      <span className="text-slate-300">
                        {WEEKDAYS[h.weekday - 1]}
                      </span>
                      <select
                        value={h.openHour}
                        onChange={(e) =>
                          setHour(h.weekday, "openHour", Number(e.target.value))
                        }
                        className="rounded-lg border border-slate-700/60 bg-[#0f1826] px-2 py-1 text-slate-100"
                      >
                        {Array.from({ length: 24 }, (_, i) => (
                          <option key={i} value={i}>
                            {i}:00
                          </option>
                        ))}
                      </select>
                      <select
                        value={h.closeHour}
                        onChange={(e) =>
                          setHour(h.weekday, "closeHour", Number(e.target.value))
                        }
                        className="rounded-lg border border-slate-700/60 bg-[#0f1826] px-2 py-1 text-slate-100"
                      >
                        {Array.from({ length: 24 }, (_, i) => i + 1).map((i) => (
                          <option key={i} value={i}>
                            {i}:00
                          </option>
                        ))}
                      </select>
                    </div>
                  ))}
                </div>
              </div>

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setModalOpen(false)}
                  className="rounded-xl border border-slate-600 px-4 py-2 text-sm text-slate-300 transition hover:bg-slate-700"
                >
                  Anulează
                </button>
                <button
                  type="submit"
                  disabled={saving}
                  className="rounded-xl border border-[#4a80bd] bg-transparent px-5 py-2 text-sm font-semibold text-[#79b4f5] transition hover:bg-[#64a3e8] hover:text-[#0c1624] disabled:opacity-50"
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

export default FacilitiesPage;
