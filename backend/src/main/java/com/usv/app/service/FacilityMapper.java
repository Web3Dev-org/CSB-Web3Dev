package com.usv.app.service;

import ro.usv.sport.dto.Facility;
import ro.usv.sport.dto.FacilityActivity;
import ro.usv.sport.dto.FacilityClosure;
import ro.usv.sport.dto.FacilityHours;
import ro.usv.sport.dto.FacilityPrice;
import ro.usv.sport.dto.FacilityUnit;
import ro.usv.sport.dto.SlotAvailability;
import ro.usv.sport.dto.SlotAvailability.StatusEnum;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Transformări pure (fără acces la DB) între rândurile SQL și DTO-urile OpenAPI
 * pentru facilități și disponibilitatea lor.
 */
final class FacilityMapper {

    static final int HOURS_PER_DAY = 24;

    private FacilityMapper() {
    }

    static List<Facility> toFacilities(List<Map<String, Object>> facilityRows,
                                       List<Map<String, Object>> hoursRows) {
        return toFacilities(facilityRows, hoursRows, List.of(), List.of());
    }

    static List<Facility> toFacilities(List<Map<String, Object>> facilityRows,
                                       List<Map<String, Object>> hoursRows,
                                       List<Map<String, Object>> activityRows,
                                       List<Map<String, Object>> priceRows) {
        return toFacilities(facilityRows, hoursRows, activityRows, priceRows, List.of(), List.of());
    }

    static List<Facility> toFacilities(List<Map<String, Object>> facilityRows,
                                       List<Map<String, Object>> hoursRows,
                                       List<Map<String, Object>> activityRows,
                                       List<Map<String, Object>> priceRows,
                                       List<Map<String, Object>> unitRows,
                                       List<Map<String, Object>> closureRows) {
        Map<Long, List<FacilityUnit>> unitsByFacility = groupByFacility(unitRows, FacilityMapper::toFacilityUnit);
        Map<Long, List<FacilityClosure>> closuresByFacility =
                groupByFacility(closureRows, FacilityMapper::toFacilityClosure);
        Map<Long, List<FacilityHours>> hoursByFacility = hoursRows.stream()
                .collect(Collectors.groupingBy(
                        row -> toLong(row.get("facility_id")),
                        LinkedHashMap::new,
                        Collectors.mapping(FacilityMapper::toFacilityHours, Collectors.toList())
                ));
        // Ordinea statutelor din rândurile SQL (student, cadru, extern) se păstrează.
        Map<Long, List<FacilityPrice>> pricesByActivity = priceRows.stream()
                .collect(Collectors.groupingBy(
                        row -> toLong(row.get("activity_id")),
                        LinkedHashMap::new,
                        Collectors.mapping(FacilityMapper::toFacilityPrice, Collectors.toList())
                ));
        Map<Long, List<FacilityActivity>> activitiesByFacility = activityRows.stream()
                .collect(Collectors.groupingBy(
                        row -> toLong(row.get("facility_id")),
                        LinkedHashMap::new,
                        Collectors.mapping(row -> toFacilityActivity(row, pricesByActivity), Collectors.toList())
                ));

        return facilityRows.stream()
                .map(row -> {
                    long id = toLong(row.get("id"));
                    return new Facility()
                            .id(id)
                            .name(row.get("name").toString())
                            .description(row.get("description") != null ? row.get("description").toString() : null)
                            .pricePerHour(toBigDecimal(row.get("price_per_hour")))
                            .gameMultiplier(toBigDecimal(row.get("game_multiplier")))
                            .activities(activitiesByFacility.getOrDefault(id, List.of()))
                            .units(unitsByFacility.getOrDefault(id, List.of()))
                            .closures(closuresByFacility.getOrDefault(id, List.of()))
                            .hours(hoursByFacility.getOrDefault(id, List.of()))
                            // null = se poate rezerva tot anul
                            .season(row.get("season") == null ? null
                                    : Facility.SeasonEnum.fromValue(row.get("season").toString()))
                            .isActive(row.get("is_active") == null || Boolean.TRUE.equals(row.get("is_active")));
                })
                .toList();
    }

    private static <T> Map<Long, List<T>> groupByFacility(List<Map<String, Object>> rows,
                                                         java.util.function.Function<Map<String, Object>, T> mapper) {
        return rows.stream().collect(Collectors.groupingBy(
                row -> toLong(row.get("facility_id")),
                LinkedHashMap::new,
                Collectors.mapping(mapper, Collectors.toList())));
    }

    private static FacilityUnit toFacilityUnit(Map<String, Object> row) {
        return new FacilityUnit().id(toLong(row.get("id"))).name(row.get("name").toString());
    }

    private static FacilityClosure toFacilityClosure(Map<String, Object> row) {
        return new FacilityClosure()
                .startDate(toLocalDate(row.get("start_date")))
                .endDate(toLocalDate(row.get("end_date")))
                .reason(row.get("reason") == null ? null : row.get("reason").toString());
    }

    /** Închiderile ca valori pentru regulile de sezon ({@link FacilitySeasons}). */
    static List<FacilitySeasons.Closure> toClosures(List<FacilityClosure> closures) {
        return closures.stream()
                .map(c -> new FacilitySeasons.Closure(c.getStartDate(), c.getEndDate(), c.getReason()))
                .toList();
    }

    static LocalDate toLocalDate(Object rawValue) {
        if (rawValue instanceof LocalDate localDate) {
            return localDate;
        }
        if (rawValue instanceof Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        return LocalDate.parse(rawValue.toString());
    }

    private static FacilityActivity toFacilityActivity(Map<String, Object> row,
                                                       Map<Long, List<FacilityPrice>> pricesByActivity) {
        long id = toLong(row.get("id"));
        return new FacilityActivity()
                .id(id)
                .name(row.get("name").toString())
                // null = activitatea urmează programul facilității
                .startHour(row.get("start_hour") == null ? null : toInt(row.get("start_hour")))
                .endHour(row.get("end_hour") == null ? null : toInt(row.get("end_hour")))
                // doar la biletele pe persoană (ex. înot de agrement)
                .personsPerUnit(row.get("persons_per_unit") == null ? null : toInt(row.get("persons_per_unit")))
                .prices(pricesByActivity.getOrDefault(id, List.of()));
    }

    private static FacilityPrice toFacilityPrice(Map<String, Object> row) {
        Object heating = row.get("heating_per_hour");
        return new FacilityPrice()
                .statusCode(row.get("status_code").toString())
                .pricePerHour(toBigDecimal(row.get("price_per_hour")))
                // null = facilitatea nu are opțiunea de încălzire
                .heatingPerHour(heating == null ? null : toBigDecimal(heating));
    }

    /**
     * Construiește cele 24 de sloturi orare ale unei zile.
     * Orele din afara intervalului [openHour, closeHour) sunt mereu `inchis`;
     * o zi fără program (openHour/closeHour null) este complet închisă.
     */
    static List<SlotAvailability> buildDaySlots(Integer openHour, Integer closeHour,
                                                Map<Integer, StatusEnum> occupiedByHour) {
        List<OpeningHours.Interval> intervals = openHour == null || closeHour == null
                ? List.of()
                : List.of(new OpeningHours.Interval(openHour, closeHour));
        return buildDaySlots(intervals, occupiedByHour);
    }

    /** Variantă pentru zilele cu mai multe intervale de program (ex. bazinul: 06–08 și 20–21). */
    static List<SlotAvailability> buildDaySlots(List<OpeningHours.Interval> intervals,
                                                Map<Integer, StatusEnum> occupiedByHour) {
        return IntStream.range(0, HOURS_PER_DAY)
                .mapToObj(hour -> new SlotAvailability()
                        .startTime(String.format("%02d:00", hour))
                        .status(OpeningHours.isOpenAt(intervals, hour)
                                ? occupiedByHour.getOrDefault(hour, StatusEnum.DISPONIBIL)
                                : StatusEnum.INCHIS))
                .toList();
    }

    /**
     * Sloturile pentru biletele pe persoană (ex. înot de agrement): fiecare oră din program are
     * {@code freeSpots} = locurile rămase după culoarele închiriate și biletele vândute.
     */
    static List<SlotAvailability> buildTicketDaySlots(List<OpeningHours.Interval> intervals,
                                                      Set<Integer> blockedHours,
                                                      Map<Integer, Integer> rentedByHour,
                                                      Map<Integer, Integer> ticketsByHour,
                                                      int units, int personsPerUnit) {
        return IntStream.range(0, HOURS_PER_DAY)
                .mapToObj(hour -> {
                    SlotAvailability slot = new SlotAvailability().startTime(String.format("%02d:00", hour));
                    if (!OpeningHours.isOpenAt(intervals, hour)) {
                        return slot.status(StatusEnum.INCHIS);
                    }
                    if (blockedHours.contains(hour)) {
                        return slot.status(StatusEnum.BLOCAT);
                    }
                    int free = SharedCapacity.freeSpots(units, personsPerUnit,
                            rentedByHour.getOrDefault(hour, 0), ticketsByHour.getOrDefault(hour, 0));
                    return slot.freeSpots(free).status(free > 0 ? StatusEnum.DISPONIBIL : StatusEnum.REZERVARE);
                })
                .toList();
    }

    /**
     * Sloturile unui culoar: orele încă libere pe culoar devin ocupate dacă biletele pe persoană
     * folosesc deja toate culoarele neînchiriate.
     */
    static List<SlotAvailability> applySharedCapacity(List<SlotAvailability> unitSlots,
                                                      Map<Integer, Integer> rentedByHour,
                                                      Map<Integer, Integer> ticketsByHour,
                                                      int units, Integer personsPerUnit) {
        return IntStream.range(0, unitSlots.size())
                .mapToObj(hour -> {
                    SlotAvailability slot = unitSlots.get(hour);
                    boolean full = slot.getStatus() == StatusEnum.DISPONIBIL
                            && !SharedCapacity.canRentUnit(units, personsPerUnit,
                            rentedByHour.getOrDefault(hour, 0), ticketsByHour.getOrDefault(hour, 0));
                    return full
                            ? new SlotAvailability().startTime(slot.getStartTime()).status(StatusEnum.REZERVARE)
                            : slot;
                })
                .toList();
    }

    /**
     * Grupează rândurile din `v_occupied_slots` pe oră. Dacă o oră apare atât ca
     * rezervare cât și ca blocare administrativă, blocarea are prioritate.
     */
    static Map<Integer, StatusEnum> toOccupiedByHour(List<Map<String, Object>> occupiedRows) {
        Map<Integer, StatusEnum> result = new HashMap<>();
        for (Map<String, Object> row : occupiedRows) {
            int hour = toLocalDateTime(row.get("slot_start")).getHour();
            StatusEnum status = StatusEnum.fromValue(row.get("source").toString());
            result.merge(hour, status, (existing, incoming) ->
                    existing == StatusEnum.BLOCAT ? existing : incoming);
        }
        return Collections.unmodifiableMap(result);
    }

    private static FacilityHours toFacilityHours(Map<String, Object> row) {
        return new FacilityHours()
                .weekday(toInt(row.get("weekday")))
                .openHour(toInt(row.get("open_hour")))
                .closeHour(toInt(row.get("close_hour")));
    }

    static LocalDateTime toLocalDateTime(Object rawValue) {
        return switch (rawValue) {
            case LocalDateTime ldt -> ldt;
            case Timestamp ts -> ts.toLocalDateTime();
            case null -> throw new IllegalArgumentException("Valoare temporală lipsă.");
            default -> LocalDateTime.parse(rawValue.toString().replace(" ", "T"));
        };
    }

    static long toLong(Object value) {
        return ((Number) value).longValue();
    }

    static int toInt(Object value) {
        return ((Number) value).intValue();
    }

    private static BigDecimal toBigDecimal(Object value) {
        return value instanceof BigDecimal bd ? bd : new BigDecimal(value.toString());
    }
}
