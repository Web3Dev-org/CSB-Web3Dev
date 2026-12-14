package com.usv.app.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ro.usv.sport.dto.AdminCalendarDay;
import ro.usv.sport.dto.AdminCalendarSlot;
import ro.usv.sport.dto.BookingStatus;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * KAN-96 — calendarul admin: grilă orară pe zile pentru o facilitate,
 * bazată pe {@code v_occupied_slots} + {@code bookings}/{@code users} + {@code facility_blocks}.
 */
@Service
@RequiredArgsConstructor
public class AdminCalendarService {

    private static final ZoneId BUCHAREST_ZONE = ZoneId.of("Europe/Bucharest");
    private static final int HOURS_PER_DAY = 24;

    private final JdbcTemplate jdbcTemplate;

    @Transactional(readOnly = true)
    public List<AdminCalendarDay> getCalendar(Long facilityId, LocalDate from, LocalDate to) {
        if (facilityId == null || from == null || to == null || to.isBefore(from) || from.isBefore(to.minusDays(62))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Parametri invalizi: facilityId obligatoriu, from/to date valide (interval maxim 62 de zile).");
        }
        Integer exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM facilities WHERE id = ?", Integer.class, facilityId);
        if (exists == null || exists == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Facilitatea nu a fost găsită.");
        }

        Timestamp fromTs = Timestamp.valueOf(from.atStartOfDay());
        Timestamp toTs = Timestamp.valueOf(to.plusDays(1).atStartOfDay());

        // programul săptămânal
        Map<Integer, int[]> hoursByWeekday = new HashMap<>();
        List<Map<String, Object>> hoursRows = jdbcTemplate.queryForList(
                "SELECT weekday, open_hour, close_hour FROM facility_hours WHERE facility_id = ?",
                facilityId);
        for (Map<String, Object> h : hoursRows) {
            hoursByWeekday.put(((Number) h.get("weekday")).intValue(),
                    new int[]{((Number) h.get("open_hour")).intValue(), ((Number) h.get("close_hour")).intValue()});
        }

        // sloturi ocupate + detalii rezervare/blocare
        List<Map<String, Object>> occupied = jdbcTemplate.queryForList(
                "SELECT v.slot_start, v.source, b.id AS booking_id, u.full_name AS client_name, " +
                        "b.status AS booking_status, fb.reason AS block_reason " +
                        "FROM v_occupied_slots v " +
                        "LEFT JOIN booking_slots bs ON bs.facility_id = v.facility_id AND bs.slot_start = v.slot_start " +
                        "  AND bs.is_active = TRUE AND v.source = 'rezervare' " +
                        "LEFT JOIN bookings b ON b.id = bs.booking_id " +
                        "LEFT JOIN users u ON u.id = b.user_id " +
                        "LEFT JOIN facility_blocks fb ON fb.facility_id = v.facility_id AND v.source = 'blocat' " +
                        "  AND fb.starts_at <= v.slot_start AND v.slot_start < fb.ends_at " +
                        "WHERE v.facility_id = ? AND v.slot_start >= ? AND v.slot_start < ?",
                facilityId, fromTs, toTs);

        record SlotInfo(AdminCalendarSlot.StatusEnum status, Long bookingId, String clientName,
                        BookingStatus bookingStatus, String reason) {
        }
        Map<LocalDate, Map<Integer, SlotInfo>> byDay = new LinkedHashMap<>();
        for (Map<String, Object> row : occupied) {
            LocalDateTime slotStart = FacilityMapper.toLocalDateTime(row.get("slot_start"));
            LocalDate day = slotStart.toLocalDate();
            int hour = slotStart.getHour();
            String source = row.get("source").toString();
            SlotInfo info = switch (source) {
                case "blocat" -> new SlotInfo(AdminCalendarSlot.StatusEnum.BLOCAT, null, null, null,
                        row.get("block_reason") != null ? row.get("block_reason").toString() : null);
                default -> new SlotInfo(AdminCalendarSlot.StatusEnum.REZERVARE,
                        row.get("booking_id") != null ? ((Number) row.get("booking_id")).longValue() : null,
                        row.get("client_name") != null ? row.get("client_name").toString() : null,
                        row.get("booking_status") != null ? BookingStatus.fromValue(row.get("booking_status").toString()) : null,
                        null);
            };
            byDay.computeIfAbsent(day, k -> new HashMap<>()).put(hour, info);
        }

        List<AdminCalendarDay> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            int[] hours = hoursByWeekday.get(d.getDayOfWeek().getValue());
            Map<Integer, SlotInfo> daySlots = byDay.getOrDefault(d, Map.of());
            List<AdminCalendarSlot> slots = new ArrayList<>();
            for (int hour = 0; hour < HOURS_PER_DAY; hour++) {
                boolean open = hours != null && hour >= hours[0] && hour < hours[1];
                SlotInfo info = daySlots.get(hour);
                AdminCalendarSlot slot;
                if (!open) {
                    slot = base(hour, AdminCalendarSlot.StatusEnum.INCHIS);
                } else if (info != null) {
                    slot = base(hour, info.status())
                            .bookingId(info.bookingId())
                            .clientName(info.clientName())
                            .reason(info.reason());
                    if (info.bookingStatus() != null) {
                        slot.bookingStatus(AdminCalendarSlot.BookingStatusEnum.fromValue(info.bookingStatus().getValue()));
                    }
                } else {
                    slot = base(hour, AdminCalendarSlot.StatusEnum.DISPONIBIL);
                }
                slots.add(slot);
            }
            days.add(new AdminCalendarDay().date(d).slots(slots));
        }
        return days;
    }

    private static AdminCalendarSlot base(int hour, AdminCalendarSlot.StatusEnum status) {
        return new AdminCalendarSlot()
                .startTime(String.format("%02d:00", hour))
                .status(status);
    }
}
