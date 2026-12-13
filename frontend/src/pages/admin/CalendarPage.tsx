import React, { useCallback, useEffect, useMemo, useState } from "react";
import { Link } from "react-router";
import { ChevronLeft, ChevronRight, X } from "lucide-react";
import { apiClient, unwrap, ApiProblemError } from "../../api";
import type { components } from "../../api/schema";

type Facility = components["schemas"]["Facility"];
type AdminCalendarDay = components["schemas"]["AdminCalendarDay"];
type AdminCalendarSlot = components["schemas"]["AdminCalendarSlot"];
type AdminBookingDetail = components["schemas"]["AdminBookingDetail"];

const WEEKDAY_LABELS = ["Lun", "Mar", "Mie", "Joi", "Vin", "Sâm", "Dum"];
const HOURS = Array.from({ length: 24 }, (_, i) => i);

function mondayOf(date: Date): Date {
  const d = new Date(date);
  const day = (d.getDay() + 6) % 7; // 0 = luni
  d.setDate(d.getDate() - day);
  d.setHours(0, 0, 0, 0);
  return d;
}

function toDateParam(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");
  return `${y}-${m}-${day}`;
}

function formatDayLabel(isoDate: string): string {
  const d = new Date(`${isoDate}T12:00:00`);
  return d.toLocaleDateString("ro-RO", { day: "2-digit", month: "2-digit" });
}

const SLOT_STYLES: Record<string, string> = {
  disponibil: "bg-emerald-950/40 border-emerald-900/50 text-emerald-500/70",
  rezervare: "bg-sky-900/50 border-sky-700/60 text-sky-300 cursor-pointer hover:bg-sky-800/60",
  blocat: "bg-rose-950/60 border-rose-900/60 text-rose-400",
  inchis: "bg-slate-900/60 border-slate-800/60 text-slate-600",
};

const BOOKING_STATUS_LABELS: Record<string, string> = {
  in_asteptare: "În așteptare",
  aprobata: "Aprobată",
  respinsa: "Respinsă",
  anulata: "Anulată",
  finalizata: "Finalizată",
};

export const CalendarPage: React.FC = () => {
  const [facilities, setFacilities] = useState<Facility[]>([]);
  const [facilityId, setFacilityId] = useState<number>(0);
  const [weekStart, setWeekStart] = useState<Date>(() => mondayOf(new Date()));
  const [days, setDays] = useState<AdminCalendarDay[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [selected, setSelected] = useState<{
    slot: AdminCalendarSlot;
    day: AdminCalendarDay;
  } | null>(null);
  const [bookingDetail, setBookingDetail] = useState<AdminBookingDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const from = toDateParam(weekStart);
  const to = toDateParam(new Date(weekStart.getTime() + 6 * 86400000));

  // încărcăm facilitățile o singură dată
  useEffect(() => {
    let cancelled = false;
    unwrap(apiClient.GET("/admin/facilities", { params: { query: { includeInactive: false } } }))
      .then((data) => {
        if (!cancelled) {
          setFacilities(data);
          if (data.length > 0) setFacilityId((prev) => prev || data[0].id);
        }
      })
      .catch(() => {
        if (!cancelled) setError("Nu s-au putut încărca facilitățile.");
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const fetchCalendar = useCallback(
    () =>
      unwrap(
        apiClient.GET("/admin/calendar", {
          params: { query: { facilityId, from, to } },
        }),
      ),
    [facilityId, from, to],
  );

  const loadCalendar = useCallback(async () => {
    if (!facilityId) return;
    try {
      const data = await fetchCalendar();
      setDays(data);
      setError(null);
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Nu s-a putut încărca calendarul.",
      );
    }
  }, [facilityId, fetchCalendar]);

  useEffect(() => {
    if (!facilityId) return;
    let cancelled = false;
    fetchCalendar()
      .then((data) => {
        if (!cancelled) {
          setDays(data);
          setError(null);
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(
            err instanceof Error ? err.message : "Nu s-a putut încărca calendarul.",
          );
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [facilityId, fetchCalendar]);

  const openSlot = async (day: AdminCalendarDay, slot: AdminCalendarSlot) => {
    if (slot.status !== "rezervare" || !slot.bookingId) return;
    setSelected({ day, slot });
    setBookingDetail(null);
    setActionError(null);
    setDetailLoading(true);
    try {
      const detail = await unwrap(
        apiClient.GET("/admin/bookings/{id}", {
          params: { path: { id: slot.bookingId } },
        }),
      );
      setBookingDetail(detail);
    } catch (err) {
      setActionError(
        err instanceof Error ? err.message : "Nu s-a putut încărca rezervarea.",
      );
    } finally {
      setDetailLoading(false);
    }
  };

  const runBookingAction = async (fn: () => Promise<unknown>) => {
    setBusy(true);
    setActionError(null);
    try {
      await fn();
      setSelected(null);
      setBookingDetail(null);
      await loadCalendar();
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

  const handleApprove = () =>
    void runBookingAction(async () => {
      if (!selected?.slot.bookingId) return;
      await unwrap(
        apiClient.POST("/admin/bookings/{id}/approve", {
          params: { path: { id: selected.slot.bookingId } },
        }),
      );
    });

  const handleReject = () =>
    void runBookingAction(async () => {
      if (!selected?.slot.bookingId) return;
      const reason = window.prompt("Motiv respingere (opțional):") ?? undefined;
      await unwrap(
        apiClient.POST("/admin/bookings/{id}/reject", {
          params: { path: { id: selected.slot.bookingId } },
          ...(reason ? { body: { reason } } : {}),
        }),
      );
    });

  const handleCancel = () =>
    void runBookingAction(async () => {
      if (!selected?.slot.bookingId) return;
      const reason = window.prompt("Motiv anulare de către admin:") ?? undefined;
      await unwrap(
        apiClient.POST("/admin/bookings/{id}/cancel", {
          params: { path: { id: selected.slot.bookingId } },
          ...(reason ? { body: { reason } } : {}),
        }),
      );
    });

  const weekLabel = useMemo(() => {
    const end = new Date(weekStart.getTime() + 6 * 86400000);
    return `${weekStart.toLocaleDateString("ro-RO", { day: "2-digit", month: "short" })} – ${end.toLocaleDateString("ro-RO", { day: "2-digit", month: "short", year: "numeric" })}`;
  }, [weekStart]);

  return (
    <div className="space-y-4">
      {error && (
        <div className="rounded-xl border border-rose-700/60 bg-rose-950/50 px-4 py-3 text-sm text-rose-300">
          {error}
        </div>
      )}

      <section className="flex flex-wrap items-center gap-3 rounded-2xl border border-slate-700/60 bg-[#162235] p-4 shadow-sm">
        <select
          value={facilityId}
          onChange={(e) => setFacilityId(Number(e.target.value))}
          className="rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
        >
          {facilities.map((f) => (
            <option key={f.id} value={f.id}>
              {f.name}
            </option>
          ))}
        </select>

        <div className="flex items-center gap-2">
          <button
            type="button"
            title="Săptămâna anterioară"
            onClick={() =>
              setWeekStart((w) => new Date(w.getTime() - 7 * 86400000))
            }
            className="rounded-xl border border-slate-600 p-2 text-slate-300 hover:bg-slate-700"
          >
            <ChevronLeft className="w-4 h-4" />
          </button>
          <span className="min-w-44 text-center text-sm font-semibold text-slate-200">
            {weekLabel}
          </span>
          <button
            type="button"
            title="Săptămâna următoare"
            onClick={() =>
              setWeekStart((w) => new Date(w.getTime() + 7 * 86400000))
            }
            className="rounded-xl border border-slate-600 p-2 text-slate-300 hover:bg-slate-700"
          >
            <ChevronRight className="w-4 h-4" />
          </button>
        </div>

        <div className="ml-auto flex flex-wrap items-center gap-3 text-[11px] text-slate-400">
          <span className="flex items-center gap-1">
            <span className="inline-block h-2.5 w-2.5 rounded-sm bg-emerald-700/70" /> disponibil
          </span>
          <span className="flex items-center gap-1">
            <span className="inline-block h-2.5 w-2.5 rounded-sm bg-sky-600/80" /> rezervare
          </span>
          <span className="flex items-center gap-1">
            <span className="inline-block h-2.5 w-2.5 rounded-sm bg-rose-800/80" /> blocat
          </span>
          <span className="flex items-center gap-1">
            <span className="inline-block h-2.5 w-2.5 rounded-sm bg-slate-700/70" /> închis
          </span>
        </div>
      </section>

      {/* Grilă calendar */}
      <section className="overflow-x-auto rounded-2xl border border-slate-700/60 bg-[#162235] p-4 shadow-sm">
        {loading ? (
          <p className="py-8 text-center text-slate-400">Se încarcă calendarul...</p>
        ) : (
          <table className="w-full border-collapse text-center">
            <thead>
              <tr>
                <th className="w-14 py-2 text-left text-xs font-semibold text-slate-500">
                  Oră
                </th>
                {days.map((d) => (
                  <th
                    key={d.date}
                    className="py-2 text-xs font-semibold text-slate-300"
                  >
                    <div>{WEEKDAY_LABELS[new Date(`${d.date}T12:00:00`).getDay() === 0 ? 6 : new Date(`${d.date}T12:00:00`).getDay() - 1]}</div>
                    <div className="text-slate-500">{formatDayLabel(d.date)}</div>
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {HOURS.map((hour) => (
                <tr key={hour} className="border-t border-slate-800/70">
                  <td className="py-0.5 text-left text-[11px] text-slate-500">
                    {String(hour).padStart(2, "0")}:00
                  </td>
                  {days.map((day) => {
                    const slot = day.slots.find((s) => s.startTime === `${String(hour).padStart(2, "0")}:00`);
                    if (!slot) return <td key={day.date} />;
                    return (
                      <td key={day.date} className="p-0.5">
                        <button
                          type="button"
                          onClick={() => void openSlot(day, slot)}
                          title={
                            slot.status === "rezervare"
                              ? `${slot.clientName ?? ""} (${slot.bookingStatus ?? ""})`
                              : slot.status === "blocat"
                                ? slot.reason ?? "Blocat"
                                : slot.status
                          }
                          className={`h-6 w-full rounded border text-[10px] leading-4 ${SLOT_STYLES[slot.status] ?? SLOT_STYLES.inchis}`}
                        >
                          {slot.status === "rezervare"
                            ? (slot.clientName ?? "Rezervare").split(" ")[0]
                            : slot.status === "blocat"
                              ? "blocat"
                              : ""}
                        </button>
                      </td>
                    );
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>

      {/* Modal detaliu slot/rezervare */}
      {selected && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4">
          <div className="w-full max-w-lg rounded-2xl border border-slate-700/60 bg-[#162235] p-6 shadow-2xl">
            <div className="mb-4 flex items-start justify-between">
              <h3 className="text-lg font-bold text-white">
                {formatDayLabel(selected.day.date)} · {selected.slot.startTime}
              </h3>
              <button
                type="button"
                onClick={() => {
                  setSelected(null);
                  setBookingDetail(null);
                }}
                className="text-slate-400 hover:text-white"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {selected.slot.status === "blocat" && (
              <p className="text-sm text-rose-300">
                Blocat administrativ{selected.slot.reason ? `: ${selected.slot.reason}` : ""}
              </p>
            )}

            {selected.slot.status === "rezervare" && (
              <>
                <p className="mb-2 text-sm text-slate-200">
                  Rezervare #{selected.slot.bookingId} — {selected.slot.clientName}{" "}
                  <span className="text-slate-400">
                    ({BOOKING_STATUS_LABELS[selected.slot.bookingStatus ?? ""] ?? selected.slot.bookingStatus})
                  </span>
                </p>
                {actionError && (
                  <div className="mb-3 rounded-xl border border-rose-700/60 bg-rose-950/50 px-3 py-2 text-xs text-rose-300">
                    {actionError}
                  </div>
                )}
                {detailLoading ? (
                  <p className="py-4 text-center text-xs text-slate-400">
                    Se încarcă detaliile...
                  </p>
                ) : (
                  bookingDetail && (
                    <div className="mb-4 space-y-1 text-xs text-slate-300">
                      <p>
                        Client:{" "}
                        <Link
                          to={`/admin/users/${bookingDetail.userId}`}
                          className="text-sky-400 hover:text-sky-300"
                        >
                          {bookingDetail.userFullName}
                        </Link>{" "}
                        ({bookingDetail.userEmail})
                      </p>
                      <p>
                        Facilitate: {bookingDetail.facilityName} ·{" "}
                        {new Date(bookingDetail.startAt).toLocaleString("ro-RO", {
                          dateStyle: "short",
                          timeStyle: "short",
                        })}{" "}
                        · {bookingDetail.hoursCount}h
                      </p>
                      <p>
                        Total: {bookingDetail.totalAmount} RON (reducere{" "}
                        {bookingDetail.discountPercent}%)
                      </p>
                    </div>
                  )
                )}
                <div className="flex flex-wrap justify-end gap-2">
                  {selected.slot.bookingStatus === "in_asteptare" && (
                    <>
                      <button
                        type="button"
                        disabled={busy}
                        onClick={handleApprove}
                        className="rounded-xl border border-emerald-700/70 px-3.5 py-2 text-xs font-semibold text-emerald-400 transition hover:bg-emerald-600 hover:text-white disabled:opacity-50"
                      >
                        Aprobă
                      </button>
                      <button
                        type="button"
                        disabled={busy}
                        onClick={handleReject}
                        className="rounded-xl border border-rose-700/70 px-3.5 py-2 text-xs font-semibold text-rose-400 transition hover:bg-rose-600 hover:text-white disabled:opacity-50"
                      >
                        Respinge
                      </button>
                    </>
                  )}
                  {selected.slot.bookingStatus !== "anulata" &&
                    selected.slot.bookingStatus !== "respinsa" && (
                      <button
                        type="button"
                        disabled={busy}
                        onClick={handleCancel}
                        className="rounded-xl border border-rose-700/70 px-3.5 py-2 text-xs font-semibold text-rose-400 transition hover:bg-rose-600 hover:text-white disabled:opacity-50"
                      >
                        Anulează rezervarea
                      </button>
                    )}
                </div>
              </>
            )}
          </div>
        </div>
      )}
    </div>
  );
};

export default CalendarPage;
