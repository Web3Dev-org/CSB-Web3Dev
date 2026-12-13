package com.usv.app.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FacilitySeasonsTest {

    private static LocalDate d(int year, int month, int day) {
        return LocalDate.of(year, month, day);
    }

    @Test
    void facilityWithoutSeasonIsOpenAllYear() {
        assertThat(FacilitySeasons.isOpenOn(null, d(2026, 1, 15))).isTrue();
        assertThat(FacilitySeasons.isOpenOn(null, d(2026, 7, 15))).isTrue();
    }

    @Test
    void winterFacilityIsOpenFromNovemberFirstToMarchThirtyFirst() {
        assertThat(FacilitySeasons.isOpenOn("iarna", d(2026, 11, 1))).isTrue();
        assertThat(FacilitySeasons.isOpenOn("iarna", d(2026, 12, 31))).isTrue();
        assertThat(FacilitySeasons.isOpenOn("iarna", d(2027, 1, 1))).isTrue();
        assertThat(FacilitySeasons.isOpenOn("iarna", d(2027, 3, 31))).isTrue();
    }

    @Test
    void winterFacilityIsClosedFromAprilFirstToOctoberThirtyFirst() {
        assertThat(FacilitySeasons.isOpenOn("iarna", d(2026, 4, 1))).isFalse();
        assertThat(FacilitySeasons.isOpenOn("iarna", d(2026, 7, 15))).isFalse();
        assertThat(FacilitySeasons.isOpenOn("iarna", d(2026, 10, 31))).isFalse();
    }

    @Test
    void summerFacilityIsTheExactOppositeOfWinter() {
        assertThat(FacilitySeasons.isOpenOn("vara", d(2026, 4, 1))).isTrue();
        assertThat(FacilitySeasons.isOpenOn("vara", d(2026, 10, 31))).isTrue();
        assertThat(FacilitySeasons.isOpenOn("vara", d(2026, 11, 1))).isFalse();
        assertThat(FacilitySeasons.isOpenOn("vara", d(2027, 3, 31))).isFalse();
    }

    @Test
    void isOpenOnAnyDayWhenWindowCrossesIntoSeason() {
        // 28 oct – 4 nov: terenul cu balon se deschide pe 1 nov
        assertThat(FacilitySeasons.isOpenOnAnyDay("iarna", d(2026, 10, 28), d(2026, 11, 4))).isTrue();
        assertThat(FacilitySeasons.isOpenOnAnyDay("vara", d(2026, 10, 28), d(2026, 11, 4))).isTrue();
    }

    @Test
    void isClosedOnEveryDayWhenWindowIsFullyOutOfSeason() {
        assertThat(FacilitySeasons.isOpenOnAnyDay("vara", d(2026, 12, 14), d(2026, 12, 20))).isFalse();
        assertThat(FacilitySeasons.isOpenOnAnyDay("iarna", d(2026, 6, 1), d(2026, 6, 7))).isFalse();
    }

    @Test
    void rejectsUnknownSeason() {
        assertThatThrownBy(() -> FacilitySeasons.isOpenOn("primavara", d(2026, 5, 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void outOfSeasonMessageNamesThePeriod() {
        assertThat(FacilitySeasons.outOfSeasonMessage("iarna"))
                .contains("iarna").contains("1 noiembrie").contains("31 martie");
        assertThat(FacilitySeasons.outOfSeasonMessage("vara"))
                .contains("vara").contains("1 aprilie").contains("31 octombrie");
    }

    private static final List<FacilitySeasons.Closure> WINTER_BREAK = List.of(
            new FacilitySeasons.Closure(d(2026, 12, 21), d(2027, 1, 4), "Vacanța de iarnă"));

    @Test
    void closedDuringClosureIncludingBothEnds() {
        assertThat(FacilitySeasons.isBookableOn(null, WINTER_BREAK, d(2026, 12, 21))).isFalse();
        assertThat(FacilitySeasons.isBookableOn(null, WINTER_BREAK, d(2027, 1, 4))).isFalse();
        assertThat(FacilitySeasons.isBookableOn(null, WINTER_BREAK, d(2026, 12, 20))).isTrue();
        assertThat(FacilitySeasons.isBookableOn(null, WINTER_BREAK, d(2027, 1, 5))).isTrue();
    }

    @Test
    void closureAndSeasonMustBothAllowTheDay() {
        // vara + închidere: 15 dec e în afara sezonului chiar dacă nu e în închidere
        assertThat(FacilitySeasons.isBookableOn("vara", WINTER_BREAK, d(2026, 12, 15))).isFalse();
    }

    @Test
    void bookableOnAnyDayWhenWindowEndsBeforeClosure() {
        assertThat(FacilitySeasons.isBookableOnAnyDay(null, WINTER_BREAK, d(2026, 12, 14), d(2026, 12, 20))).isTrue();
        assertThat(FacilitySeasons.isBookableOnAnyDay(null, WINTER_BREAK, d(2026, 12, 22), d(2026, 12, 28))).isFalse();
    }

    @Test
    void findsClosureCoveringDate() {
        assertThat(FacilitySeasons.closureOn(WINTER_BREAK, d(2026, 12, 25)))
                .hasValueSatisfying(c -> assertThat(c.reason()).isEqualTo("Vacanța de iarnă"));
        assertThat(FacilitySeasons.closureOn(WINTER_BREAK, d(2026, 12, 15))).isEmpty();
    }
}
