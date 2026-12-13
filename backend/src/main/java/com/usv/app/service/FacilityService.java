package com.usv.app.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ro.usv.sport.dto.Facility;
import ro.usv.sport.dto.SlotAvailability;
import ro.usv.sport.dto.SlotAvailability.StatusEnum;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class FacilityService {

    /** Intervalul suportat de tipul MySQL DATETIME ('1000-01-01' .. '9999-12-31'). */
    private static final LocalDate MIN_SUPPORTED_DATE = LocalDate.of(1000, 1, 1);
    private static final LocalDate MAX_SUPPORTED_DATE = LocalDate.of(9999, 12, 30);

    private static final ZoneId BUCHAREST = ZoneId.of("Europe/Bucharest");
    private static final int DEFAULT_HORIZON_DAYS = 7;

    private final JdbcTemplate jdbcTemplate;
    private final FacilityScheduleRepository scheduleRepository;

    /**
     * Preia din DB toate facilitățile active împreună cu programul săptămânal, activitățile
     * și tarifele lor pe statut (câte o interogare pentru fiecare, nu una per facilitate).
     */
    @Transactional(readOnly = true)
    public List<Facility> listActiveFacilities() {
        List<Map<String, Object>> facilityRows = jdbcTemplate.queryForList(
                "SELECT id, name, description, price_per_hour, game_multiplier, season " +
                "FROM facilities WHERE is_active = TRUE ORDER BY id ASC"
        );

        List<Map<String, Object>> hoursRows = jdbcTemplate.queryForList(
                "SELECT fh.facility_id, fh.weekday, fh.open_hour, fh.close_hour " +
                "FROM facility_hours fh " +
                "JOIN facilities f ON f.id = fh.facility_id " +
                "WHERE f.is_active = TRUE " +
                "ORDER BY fh.facility_id ASC, fh.weekday ASC"
        );

        List<Map<String, Object>> activityRows = jdbcTemplate.queryForList(
                "SELECT a.id, a.facility_id, a.name, a.start_hour, a.end_hour, a.persons_per_unit " +
                "FROM facility_activities a " +
                "JOIN facilities f ON f.id = a.facility_id " +
                "WHERE f.is_active = TRUE " +
                "ORDER BY a.facility_id ASC, a.sort_order ASC, a.id ASC"
        );

        // Tarifele pe statut, în ordinea student → cadru (angajat) → extern.
        List<Map<String, Object>> priceRows = jdbcTemplate.queryForList(
                "SELECT ap.activity_id, ap.status_code, ap.price_per_hour, ap.heating_per_hour " +
                "FROM activity_prices ap " +
                "JOIN facility_activities a ON a.id = ap.activity_id " +
                "JOIN facilities f ON f.id = a.facility_id " +
                "WHERE f.is_active = TRUE " +
                "ORDER BY ap.activity_id ASC, FIELD(ap.status_code, 'student', 'cadru', 'extern'), ap.status_code ASC"
        );

        List<Map<String, Object>> unitRows = jdbcTemplate.queryForList(
                "SELECT u.id, u.facility_id, u.name FROM facility_units u " +
                "JOIN facilities f ON f.id = u.facility_id WHERE f.is_active = TRUE " +
                "ORDER BY u.facility_id ASC, u.sort_order ASC, u.id ASC"
        );

        // Doar închiderile care nu s-au terminat încă
        LocalDate today = LocalDate.now(BUCHAREST);
        List<Map<String, Object>> closureRows = jdbcTemplate.queryForList(
                "SELECT c.facility_id, c.start_date, c.end_date, c.reason FROM facility_closures c " +
                "JOIN facilities f ON f.id = c.facility_id " +
                "WHERE f.is_active = TRUE AND c.end_date >= ? " +
                "ORDER BY c.facility_id ASC, c.start_date ASC",
                today
        );

        // Fereastra de rezervare: de mâine până la bookingHorizonDays (vezi BookingWindow).
        LocalDate from = today.plusDays(1);
        LocalDate to = today.plusDays(getHorizonDays());

        return FacilityMapper.toFacilities(facilityRows, hoursRows, activityRows, priceRows, unitRows, closureRows)
                .stream()
                .map(f -> f.bookableNow(FacilitySeasons.isBookableOnAnyDay(
                        f.getSeason() == null ? null : f.getSeason().getValue(),
                        FacilityMapper.toClosures(f.getClosures()), from, to)))
                .toList();
    }

    private int getHorizonDays() {
        List<String> values = jdbcTemplate.queryForList(
                "SELECT setting_value FROM app_settings WHERE setting_key = 'booking_horizon_days'",
                String.class);
        return values.isEmpty() ? DEFAULT_HORIZON_DAYS : Integer.parseInt(values.getFirst().trim());
    }

    /**
     * Returnează starea celor 24 de sloturi orare pentru o facilitate activă într-o zi
     * (fus orar Europe/Bucharest), corelând sezonul, închiderile, programul, rezervările și blocările.
     * La facilitățile cu unități (ex. culoarele bazinului) disponibilitatea e pe unitatea {@code unitId}.
     */
    @Transactional(readOnly = true)
    public List<SlotAvailability> getAvailability(Long facilityId, LocalDate date, Long unitId) {
        if (date.isBefore(MIN_SUPPORTED_DATE) || date.isAfter(MAX_SUPPORTED_DATE)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Data solicitată este în afara intervalului permis.");
        }
        String season = getActiveFacilitySeason(facilityId);
        List<BookingUnits.Unit> units = scheduleRepository.units(facilityId);
        Integer personsPerUnit = units.isEmpty() ? null : scheduleRepository.personsPerUnit(facilityId);
        // Fără culoar, la o facilitate cu culoare și bilete pe persoană: disponibilitatea biletelor.
        boolean ticketView = !units.isEmpty() && unitId == null && personsPerUnit != null;
        BookingUnits.Unit unit;
        try {
            unit = ticketView ? null : BookingUnits.resolve(units, unitId);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        if (!FacilitySeasons.isBookableOn(season, scheduleRepository.closures(facilityId), date)) {
            // în afara sezonului sau într-o perioadă de închidere: toată ziua apare închisă
            return FacilityMapper.buildDaySlots(List.of(), Map.of());
        }

        List<OpeningHours.Interval> intervals =
                scheduleRepository.intervals(facilityId, date.getDayOfWeek().getValue());
        FacilityScheduleRepository.SharedUsage usage =
                units.isEmpty() ? null : scheduleRepository.sharedUsage(facilityId, date);
        if (ticketView) {
            return FacilityMapper.buildTicketDaySlots(intervals, scheduleRepository.blockedHours(facilityId, date),
                    usage.rentedByHour(), usage.ticketsByHour(), units.size(), personsPerUnit);
        }

        // Blocările (unit_id NULL) se aplică tuturor unităților; rezervările doar unității lor.
        List<Map<String, Object>> occupiedRows = jdbcTemplate.queryForList(
                "SELECT slot_start, source FROM v_occupied_slots " +
                "WHERE facility_id = ? AND slot_start >= ? AND slot_start < ? " +
                "AND (unit_id IS NULL OR unit_id = ?)",
                facilityId,
                // LocalDateTime (nu Timestamp) => fără conversie dependentă de fusul orar al JVM
                date.atStartOfDay(),
                date.plusDays(1).atStartOfDay(),
                unit == null ? null : unit.id()
        );
        Map<Integer, StatusEnum> occupiedByHour = FacilityMapper.toOccupiedByHour(occupiedRows);

        List<SlotAvailability> slots = FacilityMapper.buildDaySlots(intervals, occupiedByHour);
        // culoarul liber nu se poate închiria dacă biletele pe persoană ocupă restul bazinului
        return usage == null ? slots : FacilityMapper.applySharedCapacity(
                slots, usage.rentedByHour(), usage.ticketsByHour(), units.size(), personsPerUnit);
    }

    /** Sezonul facilității active ({@code null} = tot anul); 404 dacă nu există / e inactivă. */
    private String getActiveFacilitySeason(Long facilityId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT season FROM facilities WHERE id = ? AND is_active = TRUE",
                facilityId
        );
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Facilitatea nu a fost găsită.");
        }
        Object season = rows.getFirst().get("season");
        return season == null ? null : season.toString();
    }
}
