import React, { useEffect, useMemo, useState } from "react";
import { Loader2 } from "lucide-react";
import {
  activityHoursLabel,
  defaultActivity,
  equipmentForActivity,
  equipmentPriceLabel,
  equipmentUnitPrice,
  MAX_EQUIPMENT_PIECES,
  fitsActivityHours,
  formatHourlyPrice,
  heatingForStatus,
  priceForStatus,
} from "../../utils/pricing";
import { isActivityOpenToStatus } from "../../utils/schedule";
import {
  apiClient,
  ApiProblemError,
  unwrap,
  type AppSettings,
  type BookingEquipmentRequest,
  type BookingType,
  type Equipment,
  type Facility,
  type SlotAvailability,
  type SlotStatus,
} from "../../api";

export interface SelectedEquipmentItem {
  equipmentId: number;
  name: string;
  /** Prețul unei unități; la echipamentele „pe oră” include deja orele rezervate. */
  unitPrice: number;
  /** Lipsește în ciornele salvate înainte de unitățile de preț. */
  priceUnit?: Equipment["priceUnit"];
  quantity: number;
}

export interface BookingOptionsData {
  facilityId: number;
  facilityName: string;
  /** Activitatea aleasă (ex. Tenis); `null` cât timp utilizatorul n-a ales. */
  activityId: number | null;
  activityName: string | null;
  /** Unitatea aleasă (ex. culoarul bazinului); `null` la facilitățile rezervate întregi. */
  unitId?: number | null;
  unitName?: string | null;
  type: BookingType;
  startAt: string; // ISO 8601 Europe/Bucharest ex. 2026-11-18T18:00:00+02:00
  displayLabel: string;
  hoursCount: number;
  unitPrice: number;
  baseAmount: number;
  /** Rezervare cu încălzire (doar la facilitățile care au opțiunea). */
  heating: boolean;
  heatingAmount: number;
  equipmentAmount: number;
  equipment: SelectedEquipmentItem[];
  equipmentRequest: BookingEquipmentRequest[];
}

interface OptionsProps {
  facility: Facility;
  /** Statutul utilizatorului (student / cadru / extern): stabilește tariful pe oră. */
  userStatusCode: string;
  equipmentCatalog: Equipment[];
  settings?: AppSettings;
  initialData?: BookingOptionsData | null;
  onDraftChange?: (data: BookingOptionsData) => void;
  onNext: (data: BookingOptionsData) => void;
}

interface DayColumn {
  isoDate: string; // YYYY-MM-DD in Europe/Bucharest
  label: string; // ex: "mie., 18 nov."
}

function getBucharestDays(horizonDays: number): DayColumn[] {
  const days: DayColumn[] = [];
  const now = new Date();

  const isoFormatter = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Europe/Bucharest",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  });

  const labelFormatter = new Intl.DateTimeFormat("ro-RO", {
    timeZone: "Europe/Bucharest",
    weekday: "short",
    day: "numeric",
    month: "short",
  });

  // Ziua curentă nu se rezervă: calendarul începe de mâine (aceeași regulă ca în backend).
  for (let i = 1; i <= horizonDays; i++) {
    const target = new Date(now.getTime() + i * 24 * 60 * 60 * 1000);
    days.push({
      isoDate: isoFormatter.format(target),
      label: labelFormatter.format(target),
    });
  }

  return days;
}

/**
 * Construiește timestamp-ul ISO 8601 cu offset-ul real pentru Europe/Bucharest
 * la ora fixă selectată (ex: 2026-11-18T18:00:00+02:00).
 */
function buildBucharestIsoTimestamp(isoDate: string, startTime: string): string {
  const probeUtc = new Date(`${isoDate}T${startTime}:00Z`);
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone: "Europe/Bucharest",
    timeZoneName: "longOffset",
  }).formatToParts(probeUtc);

  const gmtOffset =
    parts.find((p) => p.type === "timeZoneName")?.value ?? "GMT+02:00";
  const offset = gmtOffset.replace("GMT", "") || "+02:00";

  return `${isoDate}T${startTime}:00${offset}`;
}

export const Options: React.FC<OptionsProps> = ({
  facility,
  userStatusCode,
  equipmentCatalog,
  settings,
  initialData,
  onDraftChange,
  onNext,
}) => {
  const horizonDays = settings?.bookingHorizonDays ?? 7;
  const currency = settings?.currency ?? "RON";

  // Rezervările se fac doar pe oră (tariful „pe joc” a fost scos).
  const bookingType: BookingType = "ora";
  const [hoursCount, setHoursCount] = useState<number>(
    initialData?.hoursCount ?? 1,
  );
  // ciornele salvate înainte de activități nu au câmpul: se folosește singura activitate, dacă există
  const [activityId, setActivityId] = useState<number | null>(
    () => initialData?.activityId ?? defaultActivity(facility)?.id ?? null,
  );
  const activity = useMemo(
    () => facility.activities.find((a) => a.id === activityId) ?? null,
    [facility.activities, activityId],
  );
  // valori primitive pentru useMemo (obiectul activity nu e o dependență stabilă)
  const selectedActivityId = activity?.id ?? null;
  const selectedActivityName = activity?.name ?? null;

  // Culoarul (la bazin): fiecare culoar are calendarul lui; implicit primul culoar.
  const [unitId, setUnitId] = useState<number | null>(() => {
    const saved = facility.units.find((u) => u.id === initialData?.unitId);
    return saved?.id ?? facility.units[0]?.id ?? null;
  });
  // Biletele pe persoană (ex. înot de agrement) nu se rezervă pe culoar.
  const isTicket = activity?.personsPerUnit != null;
  const needsUnit = facility.units.length > 0 && activity !== null && !isTicket;
  // fără culoar, la bazin se cere disponibilitatea biletelor (locuri libere pe oră)
  const queryUnitId = needsUnit && unitId !== null ? unitId : undefined;
  const chosenUnitId = needsUnit ? unitId : null;
  const selectedUnitName = needsUnit
    ? (facility.units.find((u) => u.id === unitId)?.name ?? null)
    : null;

  // ciornele salvate înainte de opțiunea de încălzire nu au câmpul
  const [heatingChecked, setHeatingChecked] = useState<boolean>(
    initialData?.heating ?? false,
  );

  const [selectedSlot, setSelectedSlot] = useState<{
    isoDate: string;
    dayLabel: string;
    startTime: string;
  } | null>(() => {
    if (!initialData?.startAt) {
      return null;
    }

    const date = new Date(initialData.startAt);

    if (Number.isNaN(date.getTime())) {
      return null;
    }

    const isoDate = date.toLocaleDateString("en-CA", {
      timeZone: "Europe/Bucharest",
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
    });

    const dayLabel = date.toLocaleDateString("ro-RO", {
      timeZone: "Europe/Bucharest",
      weekday: "short",
      day: "numeric",
      month: "short",
    });

    const startTime = date.toLocaleTimeString("ro-RO", {
      timeZone: "Europe/Bucharest",
      hour: "2-digit",
      minute: "2-digit",
      hourCycle: "h23",
    });

    return {
      isoDate,
      dayLabel,
      startTime,
    };
  });

  const [quantities, setQuantities] = useState<Record<number, number>>(() => {
    const initial: Record<number, number> = {};
    for (const item of initialData?.equipment ?? []) {
      initial[item.equipmentId] = item.quantity;
    }
    return initial;
  });

  const [availabilityByDate, setAvailabilityByDate] = useState<
    Record<string, SlotAvailability[]>
  >({});
  const [loadingAvailability, setLoadingAvailability] = useState<boolean>(true);
  const [validationError, setValidationError] = useState<string>("");

  const days = useMemo(() => getBucharestDays(horizonDays), [horizonDays]);

  useEffect(() => {
    let cancelled = false;

    const loadAvailability = async () => {
      setLoadingAvailability(true);
      try {
        const entries = await Promise.all(
          days.map(async (day) => {
            const slots = await unwrap(
              apiClient.GET("/facilities/{id}/availability", {
                params: {
                  path: { id: facility.id },
                  query: { date: day.isoDate, unitId: queryUnitId },
                },
              }),
            );
            return [day.isoDate, slots] as const;
          }),
        );

        if (!cancelled) {
          setAvailabilityByDate(Object.fromEntries(entries));
        }
      } catch (err) {
        if (!cancelled) {
          const problem = ApiProblemError.fromUnknown(err);
          setValidationError(problem.message);
        }
      } finally {
        if (!cancelled) {
          setLoadingAvailability(false);
        }
      }
    };

    void loadAvailability();
    return () => {
      cancelled = true;
    };
  }, [days, facility.id, queryUnitId]);

  // Determină intervalul orar relevant al facilității din programul săptămânal
  const visibleHours = useMemo(() => {
    if (facility.hours.length === 0) {
      return Array.from({ length: 14 }, (_, idx) => {
        const h = idx + 8;
        return `${String(h).padStart(2, "0")}:00`;
      });
    }
    const minOpen = Math.min(...facility.hours.map((h) => h.openHour));
    const maxClose = Math.max(...facility.hours.map((h) => h.closeHour));
    const list: string[] = [];
    for (let h = minOpen; h < maxClose; h++) {
      list.push(`${String(h).padStart(2, "0")}:00`);
    }
    return list;
  }, [facility.hours]);

  const pricePerHour = activity
    ? priceForStatus(activity, userStatusCode, facility.pricePerHour)
    : 0;

  // Doar echipamentele activității alese (ex. rachetă la Tenis, minge de baschet la Baschet)
  const facilityEquipment = useMemo(
    () => equipmentForActivity(equipmentCatalog, facility.id, selectedActivityId),
    [equipmentCatalog, facility.id, selectedActivityId],
  );
  const unitPrice = pricePerHour;

  const isRangeAvailable = (
    isoDate: string,
    startTime: string,
    duration: number,
  ): boolean => {
    const daySlots = availabilityByDate[isoDate];
    if (!daySlots) return false;

    const startHour = Number.parseInt(startTime.slice(0, 2), 10);
    if (activity && !fitsActivityHours(activity, startHour, duration)) {
      return false;
    }
    for (let offset = 0; offset < duration; offset++) {
      const targetTime = `${String(startHour + offset).padStart(2, "0")}:00`;
      const slot = daySlots.find((s) => s.startTime === targetTime);
      if (!slot || slot.status !== "disponibil") {
        return false;
      }
    }
    return true;
  };

  if (
    !loadingAvailability &&
    selectedSlot &&
    !isRangeAvailable(
      selectedSlot.isoDate,
      selectedSlot.startTime,
      hoursCount,
    )
  ) {
    setSelectedSlot(null);
    setValidationError(
      "Intervalul salvat nu mai este disponibil. Alege un alt interval orar.",
    );
  }

  const handleToggleEquipment = (item: Equipment): void => {
    setQuantities((prev) => {
      const current = prev[item.id] ?? 0;
      if (current > 0) {
        const next = { ...prev };
        delete next[item.id];
        return next;
      }
      return { ...prev, [item.id]: 1 };
    });
  };

  const handleQuantityChange = (item: Equipment, quantity: number): void => {
    setQuantities((prev) => ({ ...prev, [item.id]: quantity }));
  };

  const selectedEquipment: SelectedEquipmentItem[] = useMemo(() => {
    return facilityEquipment
      .filter((item) => (quantities[item.id] ?? 0) > 0)
      .map((item) => ({
        equipmentId: item.id,
        name: item.name,
        // echipamentele „pe oră” au prețul unitar înmulțit cu orele rezervate (ca pe server)
        unitPrice: equipmentUnitPrice(item, hoursCount),
        priceUnit: item.priceUnit,
        quantity: item.priceUnit === "bucata" ? quantities[item.id] : 1,
      }));
  }, [facilityEquipment, quantities, hoursCount]);

  const baseAmount = +(unitPrice * hoursCount).toFixed(2);
  const heatingPerHour = activity
    ? heatingForStatus(activity, userStatusCode)
    : null;
  const heating = heatingChecked && heatingPerHour !== null;
  const heatingAmount = heating
    ? +((heatingPerHour ?? 0) * hoursCount).toFixed(2)
    : 0;
  const equipmentAmount = +selectedEquipment
    .reduce((sum, item) => sum + item.unitPrice * item.quantity, 0)
    .toFixed(2);
  const estimatedSubtotal = selectedSlot
    ? +(baseAmount + heatingAmount + equipmentAmount).toFixed(2)
    : 0;


  const draftData = useMemo<BookingOptionsData>(
    () => ({
      facilityId: facility.id,
      facilityName: facility.name,
      activityId: selectedActivityId,
      activityName: selectedActivityName,
      unitId: chosenUnitId,
      unitName: selectedUnitName,
      type: bookingType,

      startAt: selectedSlot
        ? buildBucharestIsoTimestamp(
            selectedSlot.isoDate,
            selectedSlot.startTime,
          )
        : "",

      displayLabel: selectedSlot
        ? `${selectedSlot.dayLabel}, ${selectedSlot.startTime} (${hoursCount}h)`
        : "Interval orar neselectat",

      hoursCount,
      unitPrice,
      baseAmount,
      heating,
      heatingAmount,
      equipmentAmount,
      equipment: selectedEquipment,

      equipmentRequest: selectedEquipment.map((e) => ({
        equipmentId: e.equipmentId,
        quantity: e.quantity,
      })),
    }),
    [
      facility.id,
      facility.name,
      selectedActivityId,
      selectedActivityName,
      chosenUnitId,
      selectedUnitName,
      bookingType,
      selectedSlot,
      hoursCount,
      unitPrice,
      baseAmount,
      heating,
      heatingAmount,
      equipmentAmount,
      selectedEquipment,
    ],
  );


  const lastDraftSnapshot = React.useRef(
    JSON.stringify(draftData),
  );

  useEffect(() => {
    const snapshot = JSON.stringify(draftData);

    if (snapshot === lastDraftSnapshot.current) {
      return;
    }

    if (!onDraftChange) return;

    lastDraftSnapshot.current = snapshot;
    onDraftChange(draftData);
  }, [draftData, onDraftChange]);



  const handleSelectActivity = (id: number): void => {
    const next = facility.activities.find((a) => a.id === id);
    setActivityId(id);
    setValidationError("");
    // echipamentele activității anterioare (ex. rachetă) nu se păstrează
    const keepIds = new Set(
      equipmentForActivity(equipmentCatalog, facility.id, id).map((e) => e.id),
    );
    setQuantities((prev) =>
      Object.fromEntries(
        Object.entries(prev).filter(([eqId]) => keepIds.has(Number(eqId))),
      ),
    );
    if (!next) return;
    // la bazin, agrementul și închirierea culoarului au calendare diferite
    if (facility.units.length > 0) {
      setSelectedSlot(null);
    }
    // încălzirea și intervalul ales pot să nu mai fie valabile pentru noua activitate
    if (heatingForStatus(next, userStatusCode) === null) {
      setHeatingChecked(false);
    }
    if (
      selectedSlot &&
      !fitsActivityHours(
        next,
        Number.parseInt(selectedSlot.startTime.slice(0, 2), 10),
        hoursCount,
      )
    ) {
      setSelectedSlot(null);
    }
  };

  const handleContinue = (): void => {
    if (!activity) {
      setValidationError("Alege mai întâi activitatea pe care vrei să o rezervi.");
      return;
    }

    if (!isActivityOpenToStatus(activity, userStatusCode)) {
      setValidationError("Activitatea selectată nu este disponibilă pentru statutul tău.");
      return;
    }

    if (needsUnit && unitId === null) {
      setValidationError("Alege culoarul pe care vrei să îl rezervi.");
      return;
    }

    if (!selectedSlot) {
      setValidationError(
        "Selectează mai întâi un interval orar disponibil din calendar.",
      );
      return;
    }

    if (!isRangeAvailable(selectedSlot.isoDate, selectedSlot.startTime, hoursCount)) {
      setValidationError(
        `Nu există ${hoursCount} ore consecutive disponibile începând cu ora ${selectedSlot.startTime}.`,
      );
      return;
    }

    setValidationError("");
    const startAt = buildBucharestIsoTimestamp(
      selectedSlot.isoDate,
      selectedSlot.startTime,
    );

    onNext({
      facilityId: facility.id,
      facilityName: facility.name,
      activityId: selectedActivityId,
      activityName: selectedActivityName,
      unitId: chosenUnitId,
      unitName: selectedUnitName,
      type: bookingType,
      startAt,
      displayLabel: `${selectedSlot.dayLabel}, ${selectedSlot.startTime} (${hoursCount}h)`,
      hoursCount,
      unitPrice,
      baseAmount,
      heating,
      heatingAmount,
      equipmentAmount,
      equipment: selectedEquipment,
      equipmentRequest: selectedEquipment.map((e) => ({
        equipmentId: e.equipmentId,
        quantity: e.quantity,
      })),
    });
  };

  const renderSlotButton = (day: DayColumn, time: string) => {
    const daySlots = availabilityByDate[day.isoDate] ?? [];
    const slot = daySlots.find((s) => s.startTime === time);
    const hour = Number.parseInt(time.slice(0, 2), 10);
    // orele din afara ferestrei activității (ex. tenis doar 18–22) apar închise
    const outsideActivityHours =
      activity !== null && !fitsActivityHours(activity, hour, 1);
    const status: SlotStatus = outsideActivityHours
      ? "inchis"
      : (slot?.status ?? "inchis");

    const canSelect =
      status === "disponibil" && isRangeAvailable(day.isoDate, time, hoursCount);

    const startHour = selectedSlot
      ? Number.parseInt(selectedSlot.startTime.slice(0, 2), 10)
      : -1;
    const currentHour = Number.parseInt(time.slice(0, 2), 10);

    const isSelected =
      selectedSlot?.isoDate === day.isoDate &&
      currentHour >= startHour &&
      currentHour < startHour + hoursCount;

    if (status === "inchis") {
      return (
        <span className="block w-full py-1.5 px-2 rounded text-slate-600 bg-slate-950/60 border border-slate-800/40 select-none">
          închis
        </span>
      );
    }

    if (status === "blocat") {
      return (
        <span className="block w-full py-1.5 px-2 rounded text-rose-400/80 bg-rose-950/30 border border-rose-900/40 cursor-not-allowed">
          blocat
        </span>
      );
    }

    if (status === "rezervare") {
      return (
        <span className="block w-full py-1.5 px-2 rounded text-amber-500 bg-amber-950/40 border border-amber-900/40 cursor-not-allowed">
          ocupat
        </span>
      );
    }

    return (
      <button
        type="button"
        disabled={!canSelect}
        onClick={() => {
          setSelectedSlot({
            isoDate: day.isoDate,
            dayLabel: day.label,
            startTime: time,
          });
          setValidationError("");
        }}
        className={`w-full py-1.5 px-2 rounded font-medium transition-all ${
          isSelected
            ? "bg-sky-500 text-white font-bold ring-2 ring-sky-300 shadow-md cursor-pointer"
            : canSelect
              ? "bg-emerald-950/30 text-emerald-400 border border-emerald-900/40 hover:bg-emerald-900/40 cursor-pointer"
              : "bg-slate-900 text-slate-500 border border-slate-800 cursor-not-allowed"
        }`}
      >
        {slot?.freeSpots != null ? `${slot.freeSpots} locuri` : "liber"}
      </button>
    );
  };

  return (
    <div className="grid grid-cols-1 lg:grid-cols-4 gap-6">
      {/* Panou Stânga: Tip Rezervare, Durată & Echipament */}
      <div className="lg:col-span-1 bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-6">
        {facility.activities.length > 1 && (
          <div>
            <h3 className="text-sm font-semibold text-slate-300 mb-3">
              Ce vrei să joci?
            </h3>
            <div className="space-y-2">
              {facility.activities.map((item) => {
                const hoursLabel = activityHoursLabel(item);
                return (
                  <label
                    key={item.id}
                    className="flex items-start gap-3 cursor-pointer text-sm text-slate-200"
                  >
                    <input
                      type="radio"
                      name="activity"
                      checked={activityId === item.id}
                      disabled={!isActivityOpenToStatus(item, userStatusCode)}
                      onChange={() => handleSelectActivity(item.id)}
                      className="accent-sky-500 mt-1"
                    />
                    <span>
                      {item.name}
                      <span className="block text-xs text-slate-400">
                        {isActivityOpenToStatus(item, userStatusCode)
                          ? formatHourlyPrice(
                              priceForStatus(item, userStatusCode, facility.pricePerHour),
                              currency,
                            )
                          : "indisponibil pentru statutul tău"}
                        {item.personsPerUnit != null ? " · pe persoană" : ""}
                        {hoursLabel ? ` · ${hoursLabel}` : ""}
                      </span>
                    </span>
                  </label>
                );
              })}
            </div>
          </div>
        )}

        {needsUnit && (
          <div>
            <label
              htmlFor="unitId"
              className="block text-sm font-semibold text-slate-300 mb-2"
            >
              Culoar
            </label>
            <select
              id="unitId"
              value={unitId ?? ""}
              onChange={(e) => {
                setUnitId(Number(e.target.value));
                setValidationError("");
              }}
              className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-sm text-white focus:outline-none focus:border-sky-500"
            >
              {facility.units.map((u) => (
                <option key={u.id} value={u.id}>
                  {u.name}
                </option>
              ))}
            </select>
            <p className="text-xs text-slate-500 mt-1">
              Calendarul arată orele libere pe culoarul ales.
            </p>
          </div>
        )}

        {activity && !isActivityOpenToStatus(activity, userStatusCode) && (
          <p className="text-sm text-amber-400">
            Activitatea nu este disponibilă pentru statutul tău.
          </p>
        )}

        {activity && isActivityOpenToStatus(activity, userStatusCode) && (
          <div>
            <h3 className="text-sm font-semibold text-slate-300 mb-1">Tarif</h3>
            <p className="text-sm text-slate-200">
              {formatHourlyPrice(pricePerHour, currency)}
            </p>
          </div>
        )}

        <div>
          <label
            htmlFor="hoursCount"
            className="block text-sm font-semibold text-slate-300 mb-2"
          >
            Durată (ore consecutive)
          </label>
          <select
            id="hoursCount"
            value={hoursCount}
            onChange={(e) => {
              setHoursCount(Number(e.target.value));
              setSelectedSlot(null);
            }}
            className="w-full bg-slate-950 border border-slate-800 rounded-lg px-3 py-2 text-sm text-white focus:outline-none focus:border-sky-500"
          >
            {[1, 2, 3, 4].map((h) => (
              <option key={h} value={h}>
                {h} {h === 1 ? "oră" : "ore"}
              </option>
            ))}
          </select>
        </div>

        {heatingPerHour !== null && (
          <div>
            <h3 className="text-sm font-semibold text-slate-300 mb-3">
              Încălzire
            </h3>
            <label className="flex items-center gap-2.5 text-sm text-slate-200 cursor-pointer">
              <input
                type="checkbox"
                checked={heatingChecked}
                onChange={(e) => setHeatingChecked(e.target.checked)}
                className="accent-sky-500 rounded"
              />
              <span>
                Cu încălzire (
                {heatingPerHour === 0
                  ? "inclusă gratuit"
                  : `+${heatingPerHour} ${currency}/oră`}
                )
              </span>
            </label>
          </div>
        )}

        {facilityEquipment.length > 0 && (
          <div>
            <h3 className="text-sm font-semibold text-slate-300 mb-3">
              Echipament extra
            </h3>
            <div className="space-y-2.5">
              {facilityEquipment.map((item) => {
                const outOfStock = item.stock !== null && item.stock <= 0;
                const checked = (quantities[item.id] ?? 0) > 0;
                const maxPieces = Math.min(
                  MAX_EQUIPMENT_PIECES,
                  item.stock ?? MAX_EQUIPMENT_PIECES,
                );

                return (
                  <div
                    key={item.id}
                    className="flex items-center justify-between gap-2 text-sm"
                  >
                    <label
                      className={`flex items-center gap-2.5 ${
                        outOfStock
                          ? "text-slate-500 cursor-not-allowed"
                          : "text-slate-200 cursor-pointer"
                      }`}
                    >
                      <input
                        type="checkbox"
                        disabled={outOfStock}
                        checked={checked}
                        onChange={() => handleToggleEquipment(item)}
                        className="accent-sky-500 rounded"
                      />
                      <span>
                        {item.name} ({equipmentPriceLabel(item, currency)})
                      </span>
                    </label>
                    {outOfStock && (
                      <span className="text-[11px] text-rose-400">
                        epuizat
                      </span>
                    )}
                    {checked && item.priceUnit === "bucata" && (
                      <select
                        aria-label={`Cantitate ${item.name}`}
                        value={quantities[item.id]}
                        onChange={(e) =>
                          handleQuantityChange(item, Number(e.target.value))
                        }
                        className="bg-slate-950 border border-slate-800 rounded px-1.5 py-0.5 text-xs text-white focus:outline-none focus:border-sky-500"
                      >
                        {Array.from({ length: maxPieces }, (_, i) => i + 1).map(
                          (n) => (
                            <option key={n} value={n}>
                              {n} buc
                            </option>
                          ),
                        )}
                      </select>
                    )}
                  </div>
                );
              })}
            </div>
          </div>
        )}
      </div>

      {/* Panou Dreapta: Calendar Disponibilitate */}
      <div className="lg:col-span-3 bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-4">
        <div className="flex flex-wrap justify-between items-center gap-3">
          <h3 className="text-base font-bold text-white">
            Calendar următoarele {horizonDays} zile
          </h3>
          <div className="flex items-center gap-4 text-xs font-medium">
            <span className="flex items-center gap-1.5 text-emerald-400">
              <span className="w-2.5 h-2.5 rounded-full bg-emerald-500/20 border border-emerald-500 inline-block" />
              liber
            </span>
            <span className="flex items-center gap-1.5 text-amber-500">
              <span className="w-2.5 h-2.5 rounded-full bg-amber-500/20 border border-amber-500 inline-block" />
              ocupat
            </span>
            <span className="flex items-center gap-1.5 text-rose-400">
              <span className="w-2.5 h-2.5 rounded-full bg-rose-500/20 border border-rose-500 inline-block" />
              blocat
            </span>
          </div>
        </div>

        {validationError && (
          <div className="bg-rose-500/10 border border-rose-500/20 text-rose-400 text-xs p-3 rounded-lg font-medium">
            {validationError}
          </div>
        )}

        {loadingAvailability ? (
          <div className="py-16 flex items-center justify-center gap-2 text-sm text-slate-400">
            <Loader2 className="w-5 h-5 animate-spin text-sky-400" />
            Se încarcă disponibilitatea sloturilor...
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-xs text-center border-collapse">
              <thead>
                <tr className="text-slate-400 border-b border-slate-800">
                  <th className="p-2 text-left">Ora</th>
                  {days.map((day) => (
                    <th key={day.isoDate} className="p-2 font-medium">
                      {day.label}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {visibleHours.map((time) => (
                  <tr key={time} className="border-b border-slate-800/40">
                    <td className="p-2 text-slate-400 text-left font-mono">
                      {time}
                    </td>
                    {days.map((day) => (
                      <td key={`${day.isoDate}-${time}`} className="p-1">
                        {renderSlotButton(day, time)}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        <div className="pt-4 border-t border-slate-800 flex flex-wrap justify-between items-center gap-4">
          <div>
            <span className="text-xs text-slate-400 block">
              Selecție: {selectedSlot ? `${selectedSlot.dayLabel}, ${selectedSlot.startTime} (${hoursCount}h)` : "Nicio oră selectată"}
            </span>
            <span className="text-sm font-bold text-white">
              Subtotal înainte de reducere:{" "}
              <span className="text-sky-400 text-lg">
                {estimatedSubtotal} {currency}
              </span>
            </span>
          </div>

          <button
            type="button"
            onClick={handleContinue}
            className={`font-medium text-sm px-6 py-2.5 rounded-lg transition-colors ${
              selectedSlot
                ? "bg-sky-500 hover:bg-sky-600 text-white cursor-pointer"
                : "bg-slate-800 text-slate-500 border border-slate-700 cursor-not-allowed"
            }`}
          >
            Continuă
          </button>
        </div>
      </div>
    </div>
  );
};