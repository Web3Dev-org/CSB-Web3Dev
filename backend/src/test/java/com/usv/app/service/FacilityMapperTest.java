package com.usv.app.service;

import org.junit.jupiter.api.Test;
import ro.usv.sport.dto.Facility;
import ro.usv.sport.dto.FacilityActivity;
import ro.usv.sport.dto.FacilityPrice;
import ro.usv.sport.dto.FacilityUnit;
import ro.usv.sport.dto.FacilityHours;
import ro.usv.sport.dto.SlotAvailability;
import ro.usv.sport.dto.SlotAvailability.StatusEnum;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FacilityMapperTest {

    private static Map<String, Object> facilityRow(long id, String name, String description,
                                                   String price, String multiplier) {
        Map<String, Object> row = new HashMap<>();
        row.put("id", id);
        row.put("name", name);
        row.put("description", description);
        row.put("price_per_hour", new BigDecimal(price));
        row.put("game_multiplier", new BigDecimal(multiplier));
        return row;
    }

    private static Map<String, Object> hoursRow(long facilityId, int weekday, int open, int close) {
        return Map.of(
                "facility_id", facilityId,
                "weekday", weekday,
                "open_hour", open,
                "close_hour", close
        );
    }

    private static Map<String, Object> activityRow(long id, long facilityId, String name,
                                                   Integer startHour, Integer endHour) {
        Map<String, Object> row = new HashMap<>();
        row.put("id", id);
        row.put("facility_id", facilityId);
        row.put("name", name);
        row.put("start_hour", startHour);
        row.put("end_hour", endHour);
        return row;
    }

    private static Map<String, Object> priceRow(long activityId, String statusCode, String price,
                                                String heating) {
        Map<String, Object> row = new HashMap<>();
        row.put("activity_id", activityId);
        row.put("status_code", statusCode);
        row.put("price_per_hour", new BigDecimal(price));
        row.put("heating_per_hour", heating == null ? null : new BigDecimal(heating));
        return row;
    }

    @Test
    void toFacilitiesMapsColumnsAndGroupsHoursByFacility() {
        // Arrange
        List<Map<String, Object>> facilities = List.of(
                facilityRow(1L, "Sala Polivalentă", "Descriere", "40.00", "1.50"),
                facilityRow(2L, "Teren de tenis", null, "30.00", "2.00")
        );
        List<Map<String, Object>> hours = List.of(
                hoursRow(1L, 1, 8, 21),
                hoursRow(2L, 1, 10, 18),
                hoursRow(1L, 2, 9, 20)
        );

        // Act
        List<Facility> result = FacilityMapper.toFacilities(facilities, hours, List.of(), List.of());

        // Assert
        assertThat(result).hasSize(2);

        Facility first = result.get(0);
        assertThat(first.getId()).isEqualTo(1L);
        assertThat(first.getName()).isEqualTo("Sala Polivalentă");
        assertThat(first.getDescription()).isEqualTo("Descriere");
        assertThat(first.getPricePerHour()).isEqualByComparingTo("40.00");
        assertThat(first.getGameMultiplier()).isEqualByComparingTo("1.50");
        assertThat(first.getHours())
                .extracting(FacilityHours::getWeekday, FacilityHours::getOpenHour, FacilityHours::getCloseHour)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, 8, 21),
                        org.assertj.core.groups.Tuple.tuple(2, 9, 20)
                );

        Facility second = result.get(1);
        assertThat(second.getDescription()).isNull();
        assertThat(second.getHours()).hasSize(1);
    }

    @Test
    void toFacilitiesReturnsEmptyHoursWhenFacilityHasNoSchedule() {
        List<Facility> result = FacilityMapper.toFacilities(
                List.of(facilityRow(3L, "Sala de fitness", null, "20.00", "1.50")),
                List.of(),
                List.of(),
                List.of()
        );

        assertThat(result).singleElement()
                .satisfies(f -> assertThat(f.getHours()).isEmpty());
    }

    @Test
    void toFacilitiesReturnsEmptyListWhenNoFacilities() {
        assertThat(FacilityMapper.toFacilities(List.of(), List.of(), List.of(), List.of())).isEmpty();
    }

    @Test
    void buildDaySlotsReturns24SlotsMarkingClosedOccupiedAndAvailable() {
        // Arrange: deschis 08-21, ora 10 rezervată, ora 12 blocată
        Map<Integer, StatusEnum> occupied = Map.of(
                10, StatusEnum.REZERVARE,
                12, StatusEnum.BLOCAT
        );

        // Act
        List<SlotAvailability> slots = FacilityMapper.buildDaySlots(8, 21, occupied);

        // Assert
        assertThat(slots).hasSize(24);
        assertThat(slots.get(0).getStartTime()).isEqualTo("00:00");
        assertThat(slots.get(23).getStartTime()).isEqualTo("23:00");
        assertThat(slots.get(7).getStatus()).isEqualTo(StatusEnum.INCHIS);
        assertThat(slots.get(8).getStatus()).isEqualTo(StatusEnum.DISPONIBIL);
        assertThat(slots.get(10).getStatus()).isEqualTo(StatusEnum.REZERVARE);
        assertThat(slots.get(12).getStatus()).isEqualTo(StatusEnum.BLOCAT);
        assertThat(slots.get(20).getStatus()).isEqualTo(StatusEnum.DISPONIBIL);
        assertThat(slots.get(21).getStatus()).isEqualTo(StatusEnum.INCHIS);
    }

    @Test
    void buildDaySlotsMarksAllClosedWhenNoScheduleForDay() {
        List<SlotAvailability> slots = FacilityMapper.buildDaySlots(null, null, Map.of());

        assertThat(slots).hasSize(24)
                .allSatisfy(s -> assertThat(s.getStatus()).isEqualTo(StatusEnum.INCHIS));
    }

    @Test
    void buildDaySlotsKeepsClosedStatusForOccupiedHoursOutsideSchedule() {
        List<SlotAvailability> slots = FacilityMapper.buildDaySlots(
                8, 21, Map.of(22, StatusEnum.BLOCAT));

        assertThat(slots.get(22).getStatus()).isEqualTo(StatusEnum.INCHIS);
    }

    @Test
    void toOccupiedByHourPrefersBlockOverBookingAndAcceptsBothTemporalTypes() {
        // Arrange: driver-ul MySQL poate întoarce LocalDateTime sau Timestamp
        List<Map<String, Object>> rows = List.of(
                Map.of("slot_start", LocalDateTime.of(2026, 11, 25, 10, 0), "source", "rezervare"),
                Map.of("slot_start", Timestamp.valueOf(LocalDateTime.of(2026, 11, 25, 10, 0)), "source", "blocat"),
                Map.of("slot_start", Timestamp.valueOf(LocalDateTime.of(2026, 11, 25, 14, 0)), "source", "rezervare")
        );

        // Act
        Map<Integer, StatusEnum> result = FacilityMapper.toOccupiedByHour(rows);

        // Assert
        assertThat(result).containsExactlyInAnyOrderEntriesOf(Map.of(
                10, StatusEnum.BLOCAT,
                14, StatusEnum.REZERVARE
        ));
    }

    @Test
    void toFacilitiesMapsSeasonAndNullWhenAvailableAllYear() {
        Map<String, Object> winter = facilityRow(1L, "Teren cu balon – Fotbal", null, "120.00", "1.50");
        winter.put("season", "iarna");
        Map<String, Object> allYear = facilityRow(2L, "Pistă de atletism", null, "20.00", "1.50");
        allYear.put("season", null);

        List<Facility> result = FacilityMapper.toFacilities(List.of(winter, allYear), List.of(), List.of(), List.of());

        assertThat(result.get(0).getSeason()).isEqualTo(Facility.SeasonEnum.IARNA);
        assertThat(result.get(1).getSeason()).isNull();
    }

    @Test
    void toFacilitiesGroupsActivitiesByFacilityWithPricesInStatusOrder() {
        // Arrange
        List<Map<String, Object>> facilities = List.of(
                facilityRow(1L, "Sala de sport", null, "60.00", "1.50"),
                facilityRow(2L, "Pistă de atletism", null, "20.00", "1.50"));
        List<Map<String, Object>> activities = List.of(
                activityRow(10L, 1L, "Tenis", null, null),
                activityRow(20L, 2L, "Atletism", null, null),
                activityRow(11L, 1L, "Baschet, handbal, volei", null, null));
        List<Map<String, Object>> prices = List.of(
                priceRow(10L, "student", "30.00", null),
                priceRow(20L, "student", "0.00", null),
                priceRow(10L, "cadru", "40.00", null),
                priceRow(11L, "student", "60.00", null),
                priceRow(10L, "extern", "60.00", null));

        // Act
        List<Facility> result = FacilityMapper.toFacilities(facilities, List.of(), activities, prices);

        // Assert
        assertThat(result.get(0).getActivities())
                .extracting(FacilityActivity::getId, FacilityActivity::getName)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(10L, "Tenis"),
                        org.assertj.core.groups.Tuple.tuple(11L, "Baschet, handbal, volei"));
        assertThat(result.get(0).getActivities().get(0).getPrices())
                .extracting(FacilityPrice::getStatusCode, p -> p.getPricePerHour().toPlainString())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("student", "30.00"),
                        org.assertj.core.groups.Tuple.tuple("cadru", "40.00"),
                        org.assertj.core.groups.Tuple.tuple("extern", "60.00"));
        assertThat(result.get(1).getActivities()).singleElement()
                .satisfies(a -> assertThat(a.getPrices()).hasSize(1));
    }

    @Test
    void toFacilitiesMapsActivityHourWindowAndHeating() {
        List<Map<String, Object>> facilities = List.of(
                facilityRow(1L, "Teren de sport", null, "30.00", "1.50"));
        List<Map<String, Object>> activities = List.of(
                activityRow(5L, 1L, "Tenis", 18, 22),
                activityRow(6L, 1L, "Sport general", null, null));
        List<Map<String, Object>> prices = List.of(
                priceRow(5L, "student", "15.00", "5.00"),
                priceRow(6L, "student", "50.00", null));

        List<FacilityActivity> result = FacilityMapper
                .toFacilities(facilities, List.of(), activities, prices).get(0).getActivities();

        assertThat(result.get(0).getStartHour()).isEqualTo(18);
        assertThat(result.get(0).getEndHour()).isEqualTo(22);
        assertThat(result.get(0).getPrices().get(0).getHeatingPerHour()).isEqualByComparingTo("5.00");
        assertThat(result.get(1).getStartHour()).isNull();
        assertThat(result.get(1).getEndHour()).isNull();
        assertThat(result.get(1).getPrices().get(0).getHeatingPerHour()).isNull();
    }

    @Test
    void toFacilitiesReturnsEmptyActivitiesWhenFacilityHasNone() {
        List<Facility> result = FacilityMapper.toFacilities(
                List.of(facilityRow(5L, "Tenis de masă", null, "4.00", "1.50")),
                List.of(), List.of(), List.of());

        assertThat(result).singleElement()
                .satisfies(f -> assertThat(f.getActivities()).isEmpty());
    }

    @Test
    void buildDaySlotsSupportsSeveralIntervalsPerDay() {
        List<OpeningHours.Interval> pool = List.of(
                new OpeningHours.Interval(6, 8), new OpeningHours.Interval(20, 21));

        List<SlotAvailability> slots = FacilityMapper.buildDaySlots(pool, Map.of(7, StatusEnum.REZERVARE));

        assertThat(slots.get(6).getStatus()).isEqualTo(StatusEnum.DISPONIBIL);
        assertThat(slots.get(7).getStatus()).isEqualTo(StatusEnum.REZERVARE);
        assertThat(slots.get(8).getStatus()).isEqualTo(StatusEnum.INCHIS);
        assertThat(slots.get(19).getStatus()).isEqualTo(StatusEnum.INCHIS);
        assertThat(slots.get(20).getStatus()).isEqualTo(StatusEnum.DISPONIBIL);
        assertThat(slots.get(21).getStatus()).isEqualTo(StatusEnum.INCHIS);
    }

    @Test
    void toFacilitiesMapsUnitsAndClosures() {
        Map<String, Object> unit = new HashMap<>();
        unit.put("id", 11L);
        unit.put("facility_id", 1L);
        unit.put("name", "Culoar 1");
        Map<String, Object> closure = new HashMap<>();
        closure.put("facility_id", 1L);
        closure.put("start_date", java.sql.Date.valueOf("2026-12-21"));
        closure.put("end_date", java.time.LocalDate.of(2027, 1, 4));
        closure.put("reason", "Vacanța de iarnă");

        List<Facility> result = FacilityMapper.toFacilities(
                List.of(facilityRow(1L, "Bazin de înot", null, "100.00", "1.50"),
                        facilityRow(2L, "Pistă de atletism", null, "20.00", "1.50")),
                List.of(), List.of(), List.of(), List.of(unit), List.of(closure));

        assertThat(result.get(0).getUnits()).extracting(FacilityUnit::getName).containsExactly("Culoar 1");
        assertThat(result.get(0).getClosures()).singleElement().satisfies(c -> {
            assertThat(c.getStartDate()).isEqualTo(java.time.LocalDate.of(2026, 12, 21));
            assertThat(c.getEndDate()).isEqualTo(java.time.LocalDate.of(2027, 1, 4));
            assertThat(c.getReason()).isEqualTo("Vacanța de iarnă");
        });
        assertThat(result.get(1).getUnits()).isEmpty();
        assertThat(result.get(1).getClosures()).isEmpty();
    }

    @Test
    void ticketDaySlotsShowFreeSpotsPerHour() {
        List<OpeningHours.Interval> pool = List.of(new OpeningHours.Interval(6, 8));

        List<SlotAvailability> slots = FacilityMapper.buildTicketDaySlots(
                pool, java.util.Set.of(), Map.of(6, 6), Map.of(6, 29, 7, 1), 6, 6);

        assertThat(slots.get(5).getStatus()).isEqualTo(StatusEnum.INCHIS);
        assertThat(slots.get(5).getFreeSpots()).isNull();
        // 6 culoare închiriate -> 0 locuri
        assertThat(slots.get(6).getStatus()).isEqualTo(StatusEnum.REZERVARE);
        assertThat(slots.get(6).getFreeSpots()).isZero();
        assertThat(slots.get(7).getStatus()).isEqualTo(StatusEnum.DISPONIBIL);
        assertThat(slots.get(7).getFreeSpots()).isEqualTo(35);
    }

    @Test
    void ticketDaySlotsRespectBlocks() {
        List<SlotAvailability> slots = FacilityMapper.buildTicketDaySlots(
                List.of(new OpeningHours.Interval(6, 8)), java.util.Set.of(7), Map.of(), Map.of(), 6, 6);

        assertThat(slots.get(7).getStatus()).isEqualTo(StatusEnum.BLOCAT);
        assertThat(slots.get(7).getFreeSpots()).isNull();
    }

    @Test
    void laneSlotsBecomeOccupiedWhenTicketsFillTheOtherLanes() {
        List<SlotAvailability> lane = FacilityMapper.buildDaySlots(
                List.of(new OpeningHours.Interval(6, 8)), Map.of());

        List<SlotAvailability> result = FacilityMapper.applySharedCapacity(
                lane, Map.of(6, 1), Map.of(6, 30, 7, 6), 6, 6);

        assertThat(result.get(6).getStatus()).isEqualTo(StatusEnum.REZERVARE);
        assertThat(result.get(7).getStatus()).isEqualTo(StatusEnum.DISPONIBIL);
    }

    @Test
    void toFacilitiesMapsPersonsPerUnit() {
        Map<String, Object> ticket = activityRow(5L, 1L, "Înot de agrement", null, null);
        ticket.put("persons_per_unit", 6);

        List<Facility> result = FacilityMapper.toFacilities(
                List.of(facilityRow(1L, "Bazin de înot", null, "100.00", "1.50")),
                List.of(), List.of(ticket, activityRow(4L, 1L, "Închiriere culoar", null, null)), List.of());

        assertThat(result.get(0).getActivities())
                .extracting(FacilityActivity::getPersonsPerUnit)
                .containsExactly(6, null);
    }
}
