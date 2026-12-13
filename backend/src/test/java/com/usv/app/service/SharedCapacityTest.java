package com.usv.app.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SharedCapacityTest {

    private static final int LANES = 6;
    private static final int PER_LANE = 6;

    @Test
    void allLanesFreeGiveFullCapacity() {
        assertThat(SharedCapacity.freeSpots(LANES, PER_LANE, 0, 0)).isEqualTo(36);
    }

    @Test
    void rentedLanesAndTicketsReduceFreeSpots() {
        assertThat(SharedCapacity.freeSpots(LANES, PER_LANE, 2, 5)).isEqualTo(19);
    }

    @Test
    void freeSpotsNeverNegative() {
        assertThat(SharedCapacity.freeSpots(LANES, PER_LANE, 6, 3)).isZero();
    }

    @Test
    void laneCanBeRentedWhileTicketsLeaveALaneFree() {
        // 7 bilete ocupă 2 culoare, 3 închiriate -> rămâne 1 culoar liber
        assertThat(SharedCapacity.canRentUnit(LANES, PER_LANE, 3, 7)).isTrue();
    }

    @Test
    void laneCannotBeRentedWhenTicketsFillTheRest() {
        // 13 bilete ocupă 3 culoare, 3 închiriate -> niciun culoar liber
        assertThat(SharedCapacity.canRentUnit(LANES, PER_LANE, 3, 13)).isFalse();
    }

    @Test
    void withoutTicketActivityOnlyRentedLanesCount() {
        assertThat(SharedCapacity.canRentUnit(LANES, null, 5, 0)).isTrue();
        assertThat(SharedCapacity.canRentUnit(LANES, null, 6, 0)).isFalse();
    }
}
