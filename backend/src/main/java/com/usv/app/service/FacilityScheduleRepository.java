package com.usv.app.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Citirile comune pentru disponibilitate și rezervare: programul unei zile,
 * perioadele de închidere și unitățile (culoarele) unei facilități.
 */
@Repository
@RequiredArgsConstructor
class FacilityScheduleRepository {

    private final JdbcTemplate jdbcTemplate;

    /** Intervalele de program dintr-o zi a săptămânii (1 = luni ... 7 = duminică). */
    List<OpeningHours.Interval> intervals(long facilityId, int weekday) {
        return jdbcTemplate.query(
                "SELECT open_hour, close_hour FROM facility_hours " +
                        "WHERE facility_id = ? AND weekday = ? ORDER BY open_hour ASC",
                (rs, rowNum) -> new OpeningHours.Interval(rs.getInt("open_hour"), rs.getInt("close_hour")),
                facilityId, weekday);
    }

    List<FacilitySeasons.Closure> closures(long facilityId) {
        return jdbcTemplate.query(
                "SELECT start_date, end_date, reason FROM facility_closures " +
                        "WHERE facility_id = ? ORDER BY start_date ASC",
                (rs, rowNum) -> new FacilitySeasons.Closure(
                        rs.getDate("start_date").toLocalDate(),
                        rs.getDate("end_date").toLocalDate(),
                        rs.getString("reason")),
                facilityId);
    }

    /** Ocuparea pe ore a unei zile: culoarele închiriate și biletele pe persoană vândute. */
    record SharedUsage(Map<Integer, Integer> rentedByHour, Map<Integer, Integer> ticketsByHour) {
    }

    SharedUsage sharedUsage(long facilityId, LocalDate date) {
        Map<Integer, Integer> rented = new HashMap<>();
        Map<Integer, Integer> tickets = new HashMap<>();
        jdbcTemplate.query(
                "SELECT HOUR(slot_start) AS h, " +
                        "SUM(CASE WHEN NOT is_ticket AND unit_id IS NOT NULL THEN 1 ELSE 0 END) AS rented, " +
                        "SUM(CASE WHEN is_ticket THEN 1 ELSE 0 END) AS tickets " +
                        "FROM booking_slots WHERE is_active AND facility_id = ? " +
                        "AND slot_start >= ? AND slot_start < ? GROUP BY HOUR(slot_start)",
                rs -> {
                    rented.put(rs.getInt("h"), rs.getInt("rented"));
                    tickets.put(rs.getInt("h"), rs.getInt("tickets"));
                },
                facilityId, date.atStartOfDay(), date.plusDays(1).atStartOfDay());
        return new SharedUsage(Map.copyOf(rented), Map.copyOf(tickets));
    }

    /** Orele blocate administrativ într-o zi. */
    Set<Integer> blockedHours(long facilityId, LocalDate date) {
        Set<Integer> hours = new HashSet<>(jdbcTemplate.queryForList(
                "SELECT HOUR(slot_start) FROM v_occupied_slots WHERE facility_id = ? AND source = 'blocat' " +
                        "AND slot_start >= ? AND slot_start < ?",
                Integer.class, facilityId, date.atStartOfDay(), date.plusDays(1).atStartOfDay()));
        return Set.copyOf(hours);
    }

    /** Persoanele pe unitate pentru biletele facilității ({@code null} = fără bilete pe persoană). */
    Integer personsPerUnit(long facilityId) {
        return jdbcTemplate.queryForObject(
                "SELECT MAX(persons_per_unit) FROM facility_activities WHERE facility_id = ?",
                Integer.class, facilityId);
    }

    List<BookingUnits.Unit> units(long facilityId) {
        return jdbcTemplate.query(
                "SELECT id, name FROM facility_units WHERE facility_id = ? ORDER BY sort_order ASC, id ASC",
                (rs, rowNum) -> new BookingUnits.Unit(rs.getLong("id"), rs.getString("name")),
                facilityId);
    }
}
