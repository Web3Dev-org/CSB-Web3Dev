package com.usv.app.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.sport.dto.AdminStats;
import ro.usv.sport.dto.FacilityOccupancy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * KAN-96 — statistici agregate pentru tab-ul „Prezentare generală”.
 * Ocuparea per facilitate se calculează pe perioada curentă (următoarele 7 zile):
 * ore ocupate din {@code v_occupied_slots} vs ore program din {@code facility_hours}.
 */
@Service
@RequiredArgsConstructor
public class AdminStatsService {

    private static final ZoneId BUCHAREST_ZONE = ZoneId.of("Europe/Bucharest");
    private static final int OCCUPANCY_WINDOW_DAYS = 7;

    private final JdbcTemplate jdbcTemplate;

    @Transactional(readOnly = true)
    public AdminStats getStats() {
        LocalDateTime now = LocalDateTime.now(BUCHAREST_ZONE);
        LocalDate today = now.toLocalDate();
        Timestamp todayStart = Timestamp.valueOf(today.atStartOfDay());
        Timestamp tomorrowStart = Timestamp.valueOf(today.plusDays(1).atStartOfDay());
        Timestamp monthStart = Timestamp.valueOf(today.withDayOfMonth(1).atStartOfDay());
        Timestamp nowTs = Timestamp.valueOf(now);

        long totalUsers = count("SELECT COUNT(*) FROM users");
        long verifiedUsers = count("SELECT COUNT(*) FROM users WHERE status_verified = TRUE");
        long unverifiedStudents = count(
                "SELECT COUNT(*) FROM users WHERE status_code = 'student' AND status_verified = FALSE");
        long pendingRequests = count("SELECT COUNT(*) FROM bookings WHERE status = 'in_asteptare'");
        long bookingsToday = count(
                "SELECT COUNT(*) FROM bookings WHERE start_at >= ? AND start_at < ?",
                todayStart, tomorrowStart);
        long activeFuture = count(
                "SELECT COUNT(*) FROM bookings WHERE status IN ('in_asteptare','aprobata') AND start_at > ?",
                nowTs);

        BigDecimal revenueToday = sumOrZero(
                "SELECT COALESCE(SUM(amount), 0) FROM payments WHERE status = 'reusita' AND paid_at >= ? AND paid_at < ?",
                todayStart, tomorrowStart);
        BigDecimal revenueMonth = sumOrZero(
                "SELECT COALESCE(SUM(amount), 0) FROM payments WHERE status = 'reusita' AND paid_at >= ?",
                monthStart);
        BigDecimal unpaid = sumOrZero(
                "SELECT COALESCE(SUM(b.total_amount), 0) FROM bookings b WHERE b.status IN ('in_asteptare','aprobata') " +
                        "AND NOT EXISTS (SELECT 1 FROM payments p WHERE p.booking_id = b.id AND p.status = 'reusita')");

        List<FacilityOccupancy> occupancy = occupancy(today, today.plusDays(OCCUPANCY_WINDOW_DAYS));

        return new AdminStats()
                .totalUsers(totalUsers)
                .verifiedUsers(verifiedUsers)
                .unverifiedStudents(unverifiedStudents)
                .pendingRequests(pendingRequests)
                .bookingsToday(bookingsToday)
                .activeFutureBookings(activeFuture)
                .revenueToday(revenueToday)
                .revenueMonth(revenueMonth)
                .unpaidAmount(unpaid)
                .occupancy(occupancy);
    }

    private List<FacilityOccupancy> occupancy(LocalDate from, LocalDate toExclusive) {
        Timestamp fromTs = Timestamp.valueOf(from.atStartOfDay());
        Timestamp toTs = Timestamp.valueOf(toExclusive.atStartOfDay());

        // ore program per facilitate în perioadă
        List<Map<String, Object>> facilities = jdbcTemplate.queryForList(
                "SELECT id, name FROM facilities WHERE is_active = TRUE ORDER BY id ASC");
        List<Map<String, Object>> hours = jdbcTemplate.queryForList(
                "SELECT facility_id, weekday, open_hour, close_hour FROM facility_hours");

        Map<Long, String> names = new HashMap<>();
        for (Map<String, Object> f : facilities) {
            names.put(((Number) f.get("id")).longValue(), f.get("name").toString());
        }

        // programul (ore) doar pe zilele din interval
        Map<Long, List<int[]>> byFacility = new HashMap<>();
        for (Map<String, Object> h : hours) {
            long fid = ((Number) h.get("facility_id")).longValue();
            byFacility.computeIfAbsent(fid, k -> new ArrayList<>())
                    .add(new int[]{((Number) h.get("weekday")).intValue(),
                            ((Number) h.get("open_hour")).intValue(),
                            ((Number) h.get("close_hour")).intValue()});
        }
        Map<Long, Long> programHours = new HashMap<>();
        for (Map.Entry<Long, List<int[]>> entry : byFacility.entrySet()) {
            long total = 0;
            for (LocalDate d = from; d.isBefore(toExclusive); d = d.plusDays(1)) {
                int wd = d.getDayOfWeek().getValue();
                for (int[] h : entry.getValue()) {
                    if (h[0] == wd) {
                        total += (h[2] - h[1]);
                    }
                }
            }
            programHours.put(entry.getKey(), total);
        }

        // ore ocupate per facilitate în perioadă
        Map<Long, Long> occupiedHours = new HashMap<>();
        List<Map<String, Object>> occupied = jdbcTemplate.queryForList(
                "SELECT facility_id, COUNT(*) AS c FROM v_occupied_slots " +
                        "WHERE slot_start >= ? AND slot_start < ? GROUP BY facility_id",
                fromTs, toTs);
        for (Map<String, Object> o : occupied) {
            occupiedHours.put(((Number) o.get("facility_id")).longValue(), ((Number) o.get("c")).longValue());
        }

        List<FacilityOccupancy> result = new ArrayList<>();
        for (Map<String, Object> f : facilities) {
            long fid = ((Number) f.get("id")).longValue();
            long program = programHours.getOrDefault(fid, 0L);
            long occ = occupiedHours.getOrDefault(fid, 0L);
            BigDecimal percent = program == 0 ? BigDecimal.ZERO
                    : BigDecimal.valueOf(occ * 100.0 / program).setScale(2, RoundingMode.HALF_UP);
            result.add(new FacilityOccupancy()
                    .facilityId(fid)
                    .facilityName(names.get(fid))
                    .occupiedHours(occ)
                    .programHours(program)
                    .occupancyPercent(percent));
        }
        return result;
    }

    private long count(String sql, Object... params) {
        Long c = jdbcTemplate.queryForObject(sql, Long.class, params);
        return c != null ? c : 0L;
    }

    private BigDecimal sumOrZero(String sql, Object... params) {
        BigDecimal v = jdbcTemplate.queryForObject(sql, BigDecimal.class, params);
        return v != null ? v : BigDecimal.ZERO;
    }
}
