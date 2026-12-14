import React, { useCallback, useEffect, useState } from "react";
import { Trash2 } from "lucide-react";
import { apiClient, unwrap, ApiProblemError } from "../../api";
import type { components } from "../../api/schema";

type Facility = components["schemas"]["Facility"];
type FacilityBlock = components["schemas"]["FacilityBlock"];

function toIsoLocal(datetimeLocal: string): string {
  // datetime-local din input este ora locală; îl convertim în ISO UTC.
  // Blocările sunt permise doar la oră fixă — aliniem la :00:00 (backend validează oricum).
  const d = new Date(datetimeLocal);
  d.setMinutes(0, 0, 0);
  return d.toISOString();
}

function formatInterval(startIso: string, endIso: string): string {
  const opts: Intl.DateTimeFormatOptions = {
    day: "2-digit",
    month: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
  };
  return `${new Date(startIso).toLocaleString("ro-RO", opts)} → ${new Date(
    endIso,
  ).toLocaleString("ro-RO", opts)}`;
}

export const BlocksPage: React.FC = () => {
  const [facilities, setFacilities] = useState<Facility[]>([]);
  const [blocks, setBlocks] = useState<FacilityBlock[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const [facilityId, setFacilityId] = useState<number>(0);
  const [startsAt, setStartsAt] = useState("");
  const [endsAt, setEndsAt] = useState("");
  const [reason, setReason] = useState("");

  const load = useCallback(async () => {
    const [facilitiesData, blocksData] = await Promise.all([
      unwrap(apiClient.GET("/facilities")),
      unwrap(apiClient.GET("/admin/facility-blocks")),
    ]);
    setFacilities(facilitiesData);
    setBlocks(blocksData);
  }, []);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const [facilitiesData, blocksData] = await Promise.all([
          unwrap(apiClient.GET("/facilities")),
          unwrap(apiClient.GET("/admin/facility-blocks")),
        ]);
        if (!cancelled) {
          setFacilities(facilitiesData);
          setBlocks(blocksData);
        }
      } catch (err) {
        if (!cancelled) {
          setError(
            err instanceof Error
              ? err.message
              : "Nu s-au putut încărca blocările.",
          );
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  const selectedFacilityId =
    facilityId || (facilities.length > 0 ? facilities[0].id : 0);

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      await unwrap(
        apiClient.POST("/admin/facility-blocks", {
          body: {
            facilityId: selectedFacilityId,
            startsAt: toIsoLocal(startsAt),
            endsAt: toIsoLocal(endsAt),
            reason: reason.trim() || null,
          },
        }),
      );
      setReason("");
      try {
        await load();
      } catch {
        // eroarea de reîncărcare e afișată de load
      }
    } catch (err) {
      setError(
        err instanceof ApiProblemError
          ? err.detail ?? err.message
          : "Eroare la crearea blocării.",
      );
    } finally {
      setSubmitting(false);
    }
  };

  const handleDelete = async (id: number) => {
    setError(null);
    try {
      await unwrap(
        apiClient.DELETE("/admin/facility-blocks/{id}", {
          params: { path: { id } },
        }),
      );
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Eroare la anularea blocării.",
      );
      return;
    }
    try {
      await load();
    } catch {
      // lista rămâne; eroarea apare la următoarea reîncărcare
    }
  };

  const facilityName = (id: number): string =>
    facilities.find((f) => f.id === id)?.name ?? `#${id}`;

  return (
    <div className="space-y-6">
      {error && (
        <div className="rounded-xl border border-rose-700/60 bg-rose-950/50 px-4 py-3 text-sm text-rose-300">
          {error}
        </div>
      )}

      {/* Formular blocare nouă */}
      <section className="rounded-2xl border border-[#2480e8]/80 bg-[#162235] p-5 shadow-lg">
        <h2 className="mb-4 text-base font-bold text-white">
          Blochează o facilitate
        </h2>
        <form onSubmit={handleCreate} className="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <label className="text-xs font-semibold text-slate-400">
            Facilitate
            <select
              value={selectedFacilityId}
              onChange={(e) => setFacilityId(Number(e.target.value))}
              className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
              required
            >
              {facilities.map((f) => (
                <option key={f.id} value={f.id}>
                  {f.name}
                </option>
              ))}
            </select>
          </label>
          <label className="text-xs font-semibold text-slate-400">
            Motiv (opțional)
            <input
              type="text"
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              maxLength={255}
              placeholder="Mentenanță / campionat"
              className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
            />
          </label>
          <label className="text-xs font-semibold text-slate-400">
            Început (doar la oră fixă)
            <input
              type="datetime-local"
              value={startsAt}
              onChange={(e) => setStartsAt(e.target.value)}
              step={3600}
              className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
              required
            />
          </label>
          <label className="text-xs font-semibold text-slate-400">
            Sfârșit (doar la oră fixă)
            <input
              type="datetime-local"
              value={endsAt}
              onChange={(e) => setEndsAt(e.target.value)}
              step={3600}
              className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
              required
            />
          </label>
          <div className="sm:col-span-2">
            <button
              type="submit"
              disabled={submitting}
              className="rounded-xl border border-[#4a80bd] bg-transparent px-5 py-2 text-sm font-semibold text-[#79b4f5] transition hover:bg-[#64a3e8] hover:text-[#0c1624] disabled:opacity-50"
            >
              {submitting ? "Se salvează..." : "Blochează intervalul"}
            </button>
          </div>
        </form>
      </section>

      {/* Listă blocări */}
      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-5 shadow-sm">
        <h2 className="mb-3 text-base font-bold text-white">
          Blocări active și viitoare
        </h2>
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-slate-700/60 text-xs font-semibold text-slate-400">
                <th className="py-3 pl-2">Facilitate</th>
                <th className="py-3">Interval</th>
                <th className="py-3">Motiv</th>
                <th className="py-3 pr-2 text-right">
                  <span className="sr-only">Acțiuni</span>
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/80 text-sm">
              {loading ? (
                <tr>
                  <td colSpan={4} className="py-8 text-center text-slate-400">
                    Se încarcă blocările...
                  </td>
                </tr>
              ) : blocks.length === 0 ? (
                <tr>
                  <td colSpan={4} className="py-8 text-center text-slate-400">
                    Nu există blocări înregistrate.
                  </td>
                </tr>
              ) : (
                blocks.map((block) => (
                  <tr key={block.id} className="transition hover:bg-slate-800/30">
                    <td className="py-3 pl-2 font-medium text-slate-100">
                      {facilityName(block.facilityId)}
                    </td>
                    <td className="py-3 text-slate-300">
                      {formatInterval(block.startsAt, block.endsAt)}
                    </td>
                    <td className="py-3 text-slate-400">
                      {block.reason ?? "—"}
                    </td>
                    <td className="py-3 pr-2 text-right">
                      <button
                        type="button"
                        title="Anulează blocarea"
                        onClick={() => void handleDelete(block.id)}
                        className="rounded-xl border border-rose-700/70 bg-transparent px-3 py-1.5 text-xs font-semibold text-rose-400 transition hover:bg-rose-600 hover:text-white"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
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

export default BlocksPage;
