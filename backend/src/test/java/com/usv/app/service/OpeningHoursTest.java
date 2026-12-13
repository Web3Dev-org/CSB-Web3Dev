package com.usv.app.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OpeningHoursTest {

    // Bazinul, luni–vineri: 06–08 și 20–21
    private static final List<OpeningHours.Interval> WEEKDAY_POOL = List.of(
            new OpeningHours.Interval(6, 8), new OpeningHours.Interval(20, 21));

    @Test
    void fitsInsideOneInterval() {
        assertThat(OpeningHours.fits(WEEKDAY_POOL, 6, 2)).isTrue();
        assertThat(OpeningHours.fits(WEEKDAY_POOL, 7, 1)).isTrue();
        assertThat(OpeningHours.fits(WEEKDAY_POOL, 20, 1)).isTrue();
    }

    @Test
    void rejectsRangeSpanningTheGapBetweenIntervals() {
        assertThat(OpeningHours.fits(WEEKDAY_POOL, 7, 2)).isFalse();
    }

    @Test
    void rejectsRangeOutsideEveryInterval() {
        assertThat(OpeningHours.fits(WEEKDAY_POOL, 12, 1)).isFalse();
        assertThat(OpeningHours.fits(WEEKDAY_POOL, 20, 2)).isFalse();
    }

    @Test
    void closedDayFitsNothing() {
        assertThat(OpeningHours.fits(List.of(), 8, 1)).isFalse();
    }

    @Test
    void describesIntervalsInOrder() {
        List<OpeningHours.Interval> unordered = List.of(
                new OpeningHours.Interval(20, 21), new OpeningHours.Interval(6, 8));

        assertThat(OpeningHours.describe(unordered)).isEqualTo("06:00 - 08:00, 20:00 - 21:00");
    }

    @Test
    void isOpenAtChecksEveryInterval() {
        assertThat(OpeningHours.isOpenAt(WEEKDAY_POOL, 6)).isTrue();
        assertThat(OpeningHours.isOpenAt(WEEKDAY_POOL, 8)).isFalse();
        assertThat(OpeningHours.isOpenAt(WEEKDAY_POOL, 20)).isTrue();
        assertThat(OpeningHours.isOpenAt(WEEKDAY_POOL, 21)).isFalse();
    }
}
