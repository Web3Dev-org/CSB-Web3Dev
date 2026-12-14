import React, { useCallback, useEffect, useState } from "react";
import { apiClient, unwrap } from "../../api";
import type { components } from "../../api/schema";

type AuditLogPage = components["schemas"]["AuditLogPage"];
type AuditLogEntry = components["schemas"]["AuditLogEntry"];

const ENTITIES = [
  "user",
  "facility",
  "facility_block",
  "booking",
  "equipment",
  "terms_version",
  "app_settings",
];

function formatDateTime(iso: string): string {
  return new Date(iso).toLocaleString("ro-RO", {
    dateStyle: "short",
    timeStyle: "short",
  });
}

export const AuditPage: React.FC = () => {
  const [pageData, setPageData] = useState<AuditLogPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [entity, setEntity] = useState("");
  const [actorIdInput, setActorIdInput] = useState("");
  const [page, setPage] = useState(0);

  const fetchAudit = useCallback(
    (currentPage: number) =>
      unwrap(
        apiClient.GET("/admin/audit-log", {
          params: {
            query: {
              ...(entity ? { entity } : {}),
              ...(actorIdInput.trim()
                ? { actorId: Number(actorIdInput.trim()) }
                : {}),
              page: currentPage,
              size: 20,
            },
          },
        }),
      ),
    [entity, actorIdInput],
  );

  useEffect(() => {
    let cancelled = false;
    fetchAudit(page)
      .then((data) => {
        if (!cancelled) {
          setPageData(data);
          setError(null);
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(
            err instanceof Error ? err.message : "Nu s-a putut încărca auditul.",
          );
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [fetchAudit, page]);

  const entries: AuditLogEntry[] = pageData?.content ?? [];

  return (
    <div className="space-y-4">
      {error && (
        <div className="rounded-xl border border-rose-700/60 bg-rose-950/50 px-4 py-3 text-sm text-rose-300">
          {error}
        </div>
      )}

      <section className="flex flex-wrap items-center gap-2 rounded-2xl border border-slate-700/60 bg-[#162235] p-4 shadow-sm">
        <select
          value={entity}
          onChange={(e) => {
            setEntity(e.target.value);
            setPage(0);
          }}
          className="rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-xs text-slate-200"
        >
          <option value="">Toate entitățile</option>
          {ENTITIES.map((e) => (
            <option key={e} value={e}>
              {e}
            </option>
          ))}
        </select>
        <input
          type="number"
          min={1}
          value={actorIdInput}
          onChange={(e) => {
            setActorIdInput(e.target.value);
            setPage(0);
          }}
          placeholder="ID actor (admin)"
          className="w-40 rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-xs text-slate-100"
        />
      </section>

      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-5 shadow-sm">
        <h2 className="mb-3 text-base font-bold text-white">Jurnal audit</h2>
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-slate-700/60 text-xs font-semibold text-slate-400">
                <th className="py-3 pl-2">Moment</th>
                <th className="py-3">Actor</th>
                <th className="py-3">Acțiune</th>
                <th className="py-3">Entitate</th>
                <th className="py-3">Detalii</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/80 text-sm">
              {loading ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    Se încarcă jurnalul...
                  </td>
                </tr>
              ) : entries.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    Nicio intrare pentru filtrele selectate.
                  </td>
                </tr>
              ) : (
                entries.map((entry) => (
                  <tr key={entry.id} className="transition hover:bg-slate-800/30">
                    <td className="py-3 pl-2 text-xs text-slate-400">
                      {formatDateTime(entry.createdAt)}
                    </td>
                    <td className="py-3 text-slate-300">
                      {entry.actorEmail ?? (entry.actorId != null ? `#${entry.actorId}` : "—")}
                    </td>
                    <td className="py-3">
                      <span className="inline-flex items-center rounded-full bg-sky-950/90 px-2.5 py-0.5 text-xs font-semibold text-sky-400 border border-sky-700/40">
                        {entry.action}
                      </span>
                    </td>
                    <td className="py-3 text-xs text-slate-300">
                      {entry.entity}
                      {entry.entityId != null ? ` #${entry.entityId}` : ""}
                    </td>
                    <td className="py-3 max-w-72 truncate text-xs text-slate-500">
                      {entry.details ?? "—"}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        {pageData && pageData.totalPages > 1 && (
          <div className="mt-4 flex items-center justify-between text-xs text-slate-400">
            <span>
              Pagina {pageData.page + 1} din {pageData.totalPages} (
              {pageData.totalElements} intrări)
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

export default AuditPage;
