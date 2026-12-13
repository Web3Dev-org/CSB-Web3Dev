import type { Facility, FacilityActivity } from "../api";

type FacilityClosure = Facility["closures"][number];

const WEEKDAY_SHORT = ["", "L", "Ma", "Mi", "J", "V", "S", "D"];

const pad = (hour: number): string => String(hour).padStart(2, "0");

/** Intervalele unei zile, ex. „06–08, 20–21”; zilele fără program nu apar. */
function dayIntervals(facility: Facility, weekday: number): string {
  return facility.hours
    .filter((h) => h.weekday === weekday)
    .sort((a, b) => a.openHour - b.openHour)
    .map((h) => `${pad(h.openHour)}–${pad(h.closeHour)}`)
    .join(", ");
}

/**
 * Programul săptămânal compact, cu zilele consecutive grupate,
 * ex. „L–V 06–08, 20–21 · S 07–09, 17–19 · D 16–18”.
 */
export function scheduleSummary(facility: Facility): string {
  const groups: { from: number; to: number; text: string }[] = [];
  for (let weekday = 1; weekday <= 7; weekday++) {
    const text = dayIntervals(facility, weekday);
    const last = groups.at(-1);
    if (last && last.text === text && last.to === weekday - 1) {
      last.to = weekday;
    } else {
      groups.push({ from: weekday, to: weekday, text });
    }
  }
  return groups
    .filter((g) => g.text !== "")
    .map((g) => {
      const days =
        g.from === g.to
          ? WEEKDAY_SHORT[g.from]
          : `${WEEKDAY_SHORT[g.from]}–${WEEKDAY_SHORT[g.to]}`;
      return `${days} ${g.text}`;
    })
    .join(" · ");
}

/** `true` dacă statutul are tarif pentru activitate (fără tarife definite = oricine). */
export function isActivityOpenToStatus(
  activity: FacilityActivity,
  statusCode: string | undefined,
): boolean {
  return (
    activity.prices.length === 0 ||
    activity.prices.some((p) => p.statusCode === statusCode)
  );
}

/** `true` dacă utilizatorul poate rezerva cel puțin o activitate a facilității. */
export function isFacilityOpenToStatus(
  facility: Facility,
  statusCode: string | undefined,
): boolean {
  return facility.activities.some((a) => isActivityOpenToStatus(a, statusCode));
}

/** Închiderea în curs sau următoarea (după data `todayIso`, YYYY-MM-DD). */
export function upcomingClosure(
  facility: Facility,
  todayIso: string,
): FacilityClosure | null {
  return (
    [...facility.closures]
      .filter((c) => c.endDate >= todayIso)
      .sort((a, b) => a.startDate.localeCompare(b.startDate))[0] ?? null
  );
}

/** `true` dacă ziua `isoDate` (YYYY-MM-DD) cade într-o perioadă de închidere. */
export function isClosedOn(facility: Facility, isoDate: string): boolean {
  return facility.closures.some(
    (c) => isoDate >= c.startDate && isoDate <= c.endDate,
  );
}

/** Ex. „21.12.2026”. */
export function formatRoDate(isoDate: string): string {
  const [year, month, day] = isoDate.split("-");
  return `${day}.${month}.${year}`;
}

/** Ex. „Închis 21.12.2026 – 04.01.2027 (Vacanța de iarnă)”. */
export function closureLabel(closure: FacilityClosure): string {
  const period = `${formatRoDate(closure.startDate)} – ${formatRoDate(closure.endDate)}`;
  return closure.reason
    ? `Închis ${period} (${closure.reason})`
    : `Închis ${period}`;
}
