import React, { useEffect, useState } from "react";
import { useNavigate } from "react-router";
import { useAuth } from "../context/useAuth";
import {
  activityHoursLabel,
  formatHourlyPrice,
  heatingForStatus,
  priceForStatus,
} from "../utils/pricing";
import {
  closureLabel,
  isActivityOpenToStatus,
  isFacilityOpenToStatus,
  scheduleSummary,
  upcomingClosure,
} from "../utils/schedule";
import { Loader2 } from "lucide-react";
import {
  apiClient,
  ApiProblemError,
  unwrap,
  type AppSettings,
  type Facility,
  type FacilityActivity,
} from "../api";

interface FacilityWithTodayStatus extends Facility {
  availableTodayCount: number;
}

function getTodayIsoBucharest(): string {
  return new Intl.DateTimeFormat("en-CA", {
    timeZone: "Europe/Bucharest",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(new Date());
}

/** Perioada în care se poate rezerva o facilitate sezonieră (`null` = tot anul). */
function seasonLabel(season: Facility["season"]): string | null {
  if (season === "iarna") return "Disponibil doar iarna (1 noiembrie – 31 martie)";
  if (season === "vara") return "Disponibil doar vara (1 aprilie – 31 octombrie)";
  return null;
}

/** Detaliile de sub tarif: fereastra orară și suplimentul de încălzire, ex. „doar 18:00–22:00 · încălzire +5 RON/oră”. */
function activityDetails(
  activity: FacilityActivity,
  statusCode: string | undefined,
  currency: string,
): string {
  const parts: string[] = [];
  const hours = activityHoursLabel(activity);
  if (hours) parts.push(hours);
  const heating = heatingForStatus(activity, statusCode);
  if (heating !== null) {
    parts.push(heating === 0 ? "încălzire inclusă" : `încălzire +${heating} ${currency}/oră`);
  }
  return parts.join(" · ");
}

/** Tariful pe activitate pentru statutul utilizatorului (o linie per activitate). */
function ActivityPrices({
  facility,
  statusCode,
  currency,
}: {
  facility: Facility;
  statusCode: string | undefined;
  currency: string;
}) {
  const single = facility.activities.length === 1;
  return (
    <div className="space-y-1.5">
      <span className="text-xs text-slate-500 block">
        {single ? "Tariful tău" : "Tarifele tale"}
      </span>
      {facility.activities.map((activity) => {
        const details = activityDetails(activity, statusCode, currency);
        const price = isActivityOpenToStatus(activity, statusCode)
          ? formatHourlyPrice(
              priceForStatus(activity, statusCode, facility.pricePerHour),
              currency,
            )
          : "indisponibil pentru statutul tău";
        return (
          <div key={activity.id}>
            <span className="text-sm font-semibold text-slate-200">
              {single ? price : `${activity.name}: ${price}`}
            </span>
            {details && (
              <span className="text-xs text-slate-500 block">{details}</span>
            )}
          </div>
        );
      })}
    </div>
  );
}

export const FacilitiesPage: React.FC = () => {
  const navigate = useNavigate();

  const [facilities, setFacilities] = useState<FacilityWithTodayStatus[]>([]);
  const [settings, setSettings] = useState<AppSettings | null>(null);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string>("");

  useEffect(() => {
    let cancelled = false;

    const loadFacilities = async () => {
      setLoading(true);
      setError("");

      try {
        const [facilitiesList, appSettings] = await Promise.all([
          unwrap(apiClient.GET("/facilities")),
          unwrap(apiClient.GET("/app/settings")),
        ]);

        const todayIso = getTodayIsoBucharest();

        const enriched = await Promise.all(
          facilitiesList.map(async (facility) => {
            try {
              // la facilitățile cu culoare se adună orele libere de pe toate culoarele
              const unitIds: (number | undefined)[] =
                facility.units.length > 0
                  ? facility.units.map((u) => u.id)
                  : [undefined];
              const perUnit = await Promise.all(
                unitIds.map((unitId) =>
                  unwrap(
                    apiClient.GET("/facilities/{id}/availability", {
                      params: {
                        path: { id: facility.id },
                        query: { date: todayIso, unitId },
                      },
                    }),
                  ),
                ),
              );
              const availableTodayCount = perUnit
                .flat()
                .filter((s) => s.status === "disponibil").length;
              return { ...facility, availableTodayCount };
            } catch {
              return { ...facility, availableTodayCount: 0 };
            }
          }),
        );

        if (!cancelled) {
          setFacilities(enriched);
          setSettings(appSettings);
        }
      } catch (err) {
        if (!cancelled) {
          setError(ApiProblemError.fromUnknown(err).message);
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    };

    void loadFacilities();
    return () => {
      cancelled = true;
    };
  }, []);

  const currency = settings?.currency ?? "RON";
  const { user } = useAuth();
  const todayIso = getTodayIsoBucharest();
  const totalFacilities = facilities.length;
  const unavailableToday = facilities.filter(
    (f) => f.availableTodayCount === 0,
  ).length;

  return (
    <div className="min-h-screen bg-slate-950 text-white p-6 md:p-10 space-y-8">
      <div className="bg-sky-500/10 border border-sky-500/20 rounded-2xl p-6 md:p-8 flex flex-col md:flex-row justify-between items-start md:items-center gap-4">
        <div>
          <span className="text-xs font-semibold uppercase tracking-wider text-sky-400">
            Interfața de închirieri · status în timp real
          </span>

          <h1 className="text-2xl md:text-3xl font-bold text-white mt-1">
            Interfața de închirieri
          </h1>

          <p className="text-slate-400 text-sm mt-1">
            Alege o sală, verifică disponibilitatea și rezervă rapid.
          </p>
        </div>

        <div className="bg-slate-900 border border-slate-800 rounded-xl px-6 py-4 text-center min-w-40">
          <span className="text-xs text-slate-400 block font-medium">
            Astăzi
          </span>

          <span className="text-2xl font-bold text-white block">
            {totalFacilities} facilități
          </span>

          <span className="text-xs text-amber-400 block font-medium mt-0.5">
            {unavailableToday}{" "}
            {unavailableToday === 1 ? "indisponibilă" : "indisponibile"} azi
          </span>
        </div>
      </div>

      <div className="space-y-4">
        <h2 className="text-xl font-bold text-white">
          Facilități disponibile
        </h2>

        {loading ? (
          <div className="bg-slate-900 border border-slate-800 rounded-xl p-10 flex items-center justify-center gap-2 text-sm text-slate-400">
            <Loader2 className="w-5 h-5 animate-spin text-sky-400" />
            Se încarcă facilitățile sportive...
          </div>
        ) : error ? (
          <div className="bg-rose-950/30 border border-rose-500/30 rounded-xl p-6 text-center text-rose-400 text-sm">
            {error}
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
            {facilities.map((item) => {
              const hasSlotsToday = item.availableTodayCount > 0;
              const seasonText = seasonLabel(item.season);
              const openToUser = isFacilityOpenToStatus(item, user?.statusCode);
              const canBook = item.bookableNow && openToUser;
              const closure = upcomingClosure(item, todayIso);
              const schedule = scheduleSummary(item);

              return (
                <div
                  key={item.id}
                  className="bg-slate-900 border border-slate-800 rounded-xl p-6 flex flex-col justify-between space-y-6 hover:border-slate-700 transition-colors"
                >
                  <div className="space-y-3">
                    <div className="flex justify-between items-center gap-2">
                      <h3 className="text-lg font-bold text-white">
                        {item.name}
                      </h3>

                      {!openToUser ? (
                        <span className="text-xs px-2.5 py-1 rounded-full font-medium shrink-0 bg-slate-800 text-slate-400 border border-slate-700">
                          Doar pentru studenți
                        </span>
                      ) : !item.bookableNow ? (
                        <span className="text-xs px-2.5 py-1 rounded-full font-medium shrink-0 bg-slate-800 text-slate-400 border border-slate-700">
                          {seasonText ? "În afara sezonului" : "Închis"}
                        </span>
                      ) : (
                        <span
                          className={`text-xs px-2.5 py-1 rounded-full font-medium shrink-0 ${
                            hasSlotsToday
                              ? "bg-emerald-500/10 text-emerald-400 border border-emerald-500/20"
                              : "bg-amber-500/10 text-amber-400 border border-amber-500/20"
                          }`}
                        >
                          {hasSlotsToday
                            ? `${item.availableTodayCount} locuri azi`
                            : "Ocupat azi"}
                        </span>
                      )}
                    </div>

                    <p className="text-sm text-slate-400 leading-relaxed">
                      {item.description ??
                        "Facilitate sportivă disponibilă pentru rezervare online."}
                    </p>

                    {schedule && (
                      <p className="text-xs text-slate-500">
                        Program: {schedule}
                      </p>
                    )}

                    {item.units.length > 0 && (
                      <p className="text-xs text-slate-500">
                        {item.units.length} culoare · la închiriere alegi culoarul
                      </p>
                    )}

                    {closure && (
                      <p className="text-xs font-medium text-amber-400">
                        {closureLabel(closure)}
                      </p>
                    )}

                    {seasonText && (
                      <p
                        className={`text-xs font-medium ${
                          item.bookableNow ? "text-sky-400" : "text-amber-400"
                        }`}
                      >
                        {seasonText}
                      </p>
                    )}
                  </div>

                  <div className="flex items-end justify-between gap-4 pt-4 border-t border-slate-800/60">
                    <ActivityPrices
                      facility={item}
                      statusCode={user?.statusCode}
                      currency={currency}
                    />

                    <button
                      type="button"
                      disabled={!canBook}
                      onClick={() => navigate(`/rezervare/${item.id}`)}
                      className={`font-medium text-sm px-4 py-2 rounded-lg transition-colors ${
                        canBook
                          ? "bg-sky-500 hover:bg-sky-600 text-white cursor-pointer"
                          : "bg-slate-800 text-slate-500 border border-slate-700 cursor-not-allowed"
                      }`}
                    >
                      Rezervă
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
};