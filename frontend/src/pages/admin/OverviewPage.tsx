import React, { useEffect, useState } from "react";
import { apiClient, unwrap } from "../../api";
import type { components } from "../../api/schema";

type AdminStats = components["schemas"]["AdminStats"];

interface KpiCardProps {
  label: string;
  value: string | number;
  accent?: boolean;
}

const KpiCard: React.FC<KpiCardProps> = ({ label, value, accent }) => (
  <div className="flex flex-col items-center justify-center rounded-2xl border border-slate-700/60 bg-[#162235] py-5 shadow-sm">
    <span
      className={`text-3xl font-extrabold ${accent ? "text-amber-400" : "text-white"}`}
    >
      {value}
    </span>
    <span className="mt-1 text-xs font-medium text-slate-400">{label}</span>
  </div>
);

export const OverviewPage: React.FC = () => {
  const [stats, setStats] = useState<AdminStats | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    unwrap(apiClient.GET("/admin/stats"))
      .then((data) => {
        if (!cancelled) {
          setStats(data);
          setError(null);
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(
            err instanceof Error ? err.message : "Nu s-au putut încărca statisticile.",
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

  if (loading) {
    return <p className="py-8 text-center text-slate-400">Se încarcă statisticile...</p>;
  }

  if (error || !stats) {
    return (
      <div className="rounded-xl border border-rose-700/60 bg-rose-950/50 px-4 py-3 text-sm text-rose-300">
        {error ?? "Statistici indisponibile."}
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <section className="grid grid-cols-2 gap-4 sm:grid-cols-3 lg:grid-cols-5">
        <KpiCard label="Utilizatori" value={stats.totalUsers} />
        <KpiCard label="Verificați" value={stats.verifiedUsers} />
        <KpiCard
          label="Studenți neverificați"
          value={stats.unverifiedStudents}
          accent
        />
        <KpiCard label="Cereri în așteptare" value={stats.pendingRequests} accent />
        <KpiCard label="Rezervări azi" value={stats.bookingsToday} />
      </section>

      <section className="grid grid-cols-2 gap-4 sm:grid-cols-3 lg:grid-cols-5">
        <KpiCard label="Rezervări active viitoare" value={stats.activeFutureBookings} />
        <KpiCard label="Încasări azi (RON)" value={stats.revenueToday} />
        <KpiCard label="Încasări luna curentă (RON)" value={stats.revenueMonth} />
        <KpiCard label="Neplătite (RON)" value={stats.unpaidAmount} accent />
      </section>

      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-5 shadow-sm">
        <h2 className="mb-1 text-base font-bold text-white">
          Ocupare per facilitate
        </h2>
        <p className="mb-4 text-xs text-slate-400">
          Ore ocupate vs ore program în următoarele 7 zile
        </p>
        <div className="space-y-3">
          {stats.occupancy.length === 0 && (
            <p className="text-sm text-slate-400">Nu există facilități active.</p>
          )}
          {stats.occupancy.map((o) => (
            <div key={o.facilityId}>
              <div className="mb-1 flex items-center justify-between text-xs">
                <span className="font-medium text-slate-200">{o.facilityName}</span>
                <span className="text-slate-400">
                  {o.occupiedHours}h / {o.programHours}h · {o.occupancyPercent}%
                </span>
              </div>
              <div className="h-2.5 w-full overflow-hidden rounded-full bg-slate-800">
                <div
                  className={`h-full rounded-full ${
                    Number(o.occupancyPercent) >= 80
                      ? "bg-rose-500"
                      : Number(o.occupancyPercent) >= 50
                        ? "bg-amber-400"
                        : "bg-emerald-500"
                  }`}
                  style={{
                    width: `${Math.min(100, Number(o.occupancyPercent))}%`,
                  }}
                />
              </div>
            </div>
          ))}
        </div>
      </section>
    </div>
  );
};

export default OverviewPage;
