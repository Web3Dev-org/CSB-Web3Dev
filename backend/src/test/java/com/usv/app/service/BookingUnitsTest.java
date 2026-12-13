package com.usv.app.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingUnitsTest {

    private static final BookingUnits.Unit LANE_1 = new BookingUnits.Unit(11L, "Culoar 1");
    private static final BookingUnits.Unit LANE_2 = new BookingUnits.Unit(12L, "Culoar 2");

    @Test
    void facilityWithoutUnitsNeedsNoUnit() {
        assertThat(BookingUnits.resolve(List.of(), null)).isNull();
    }

    @Test
    void rejectsUnitForFacilityWithoutUnits() {
        assertThatThrownBy(() -> BookingUnits.resolve(List.of(), 11L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void resolvesChosenUnit() {
        assertThat(BookingUnits.resolve(List.of(LANE_1, LANE_2), 12L)).isEqualTo(LANE_2);
    }

    @Test
    void requiresUnitWhenFacilityHasUnits() {
        assertThatThrownBy(() -> BookingUnits.resolve(List.of(LANE_1, LANE_2), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Alege");
    }

    @Test
    void rejectsUnitOfAnotherFacility() {
        assertThatThrownBy(() -> BookingUnits.resolve(List.of(LANE_1, LANE_2), 99L))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
