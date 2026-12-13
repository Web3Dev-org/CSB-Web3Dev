import type { Equipment, Facility, FacilityActivity } from "../api";

/**
 * Tariful pe oră al activității pentru statutul utilizatorului
 * (student / cadru = angajat USV / extern). Dacă statutul nu are tarif
 * definit, se folosește tariful de referință al facilității.
 */
export function priceForStatus(
  activity: FacilityActivity,
  statusCode: string | undefined,
  fallback: number,
): number {
  const match = activity.prices.find((p) => p.statusCode === statusCode);
  return match ? match.pricePerHour : fallback;
}

/**
 * Suplimentul de încălzire pe oră pentru statutul utilizatorului;
 * `null` = activitatea nu are opțiunea de încălzire.
 */
export function heatingForStatus(
  activity: FacilityActivity,
  statusCode: string | undefined,
): number | null {
  const match = activity.prices.find((p) => p.statusCode === statusCode);
  return match?.heatingPerHour ?? null;
}

/** Afișează „Gratuit” pentru tariful 0, altfel „30 RON/oră”. */
export function formatHourlyPrice(price: number, currency: string): string {
  return price === 0 ? "Gratuit" : `${price} ${currency}/oră`;
}

/** Fereastra orară a activității, ex. „doar 18:00–22:00” (`null` = programul facilității). */
export function activityHoursLabel(activity: FacilityActivity): string | null {
  if (activity.startHour === null && activity.endHour === null) return null;
  const from = String(activity.startHour ?? 0).padStart(2, "0");
  const to = String(activity.endHour ?? 24).padStart(2, "0");
  return `doar ${from}:00–${to}:00`;
}

/** `true` dacă intervalul [startHour, startHour + hours) se încadrează în fereastra activității. */
export function fitsActivityHours(
  activity: FacilityActivity,
  startHour: number,
  hours: number,
): boolean {
  const startsOk = activity.startHour === null || startHour >= activity.startHour;
  const endsOk = activity.endHour === null || startHour + hours <= activity.endHour;
  return startsOk && endsOk;
}

/** Activitatea implicită: singura activitate a facilității, altfel niciuna (utilizatorul alege). */
export function defaultActivity(facility: Facility): FacilityActivity | null {
  return facility.activities.length === 1 ? facility.activities[0] : null;
}

/** Cantitatea maximă selectabilă pentru echipamentele „pe bucată”. */
export const MAX_EQUIPMENT_PIECES = 10;

/** Prețul afișat lângă echipament: „+5 RON/buc”, „+50 RON/oră” sau „+10 RON”. */
export function equipmentPriceLabel(item: Equipment, currency: string): string {
  if (item.priceUnit === "bucata") return `+${item.price} ${currency}/buc`;
  if (item.priceUnit === "ora") return `+${item.price} ${currency}/oră`;
  return `+${item.price} ${currency}`;
}

/** Prețul unei unități din rezervare: echipamentele „pe oră” includ deja orele rezervate. */
export function equipmentUnitPrice(item: Equipment, hours: number): number {
  return item.priceUnit === "ora" ? +(item.price * hours).toFixed(2) : item.price;
}

/**
 * Echipamentele care se pot adăuga: cele ale activității alese, plus cele fără activitate
 * ale facilității (sau generale). Fără activitate aleasă, doar cele fără activitate.
 */
export function equipmentForActivity(
  catalog: Equipment[],
  facilityId: number,
  activityId: number | null,
): Equipment[] {
  return catalog.filter((item) =>
    item.activityId === null
      ? item.facilityId === null || item.facilityId === facilityId
      : item.activityId === activityId,
  );
}
