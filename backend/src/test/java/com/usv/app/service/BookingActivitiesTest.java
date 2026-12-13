package com.usv.app.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingActivitiesTest {

    private static final BookingActivities.Activity TENIS =
            new BookingActivities.Activity(5L, "Tenis", 18, 22);
    private static final BookingActivities.Activity SPORT_GENERAL =
            new BookingActivities.Activity(6L, "Sport general", null, null);

    @Test
    void resolvesRequestedActivityOfTheFacility() {
        BookingActivities.Activity result =
                BookingActivities.resolve(List.of(TENIS, SPORT_GENERAL), 6L);

        assertThat(result).isEqualTo(SPORT_GENERAL);
    }

    @Test
    void usesTheOnlyActivityWhenNoneRequested() {
        BookingActivities.Activity result = BookingActivities.resolve(List.of(SPORT_GENERAL), null);

        assertThat(result).isEqualTo(SPORT_GENERAL);
    }

    @Test
    void requiresChoiceWhenFacilityHasSeveralActivities() {
        assertThatThrownBy(() -> BookingActivities.resolve(List.of(TENIS, SPORT_GENERAL), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Alege activitatea");
    }

    @Test
    void rejectsActivityOfAnotherFacility() {
        assertThatThrownBy(() -> BookingActivities.resolve(List.of(TENIS, SPORT_GENERAL), 99L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsFacilityWithoutActivities() {
        assertThatThrownBy(() -> BookingActivities.resolve(List.of(), null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void acceptsHoursInsideActivityWindow() {
        // 18:00–22:00 (4 ore) este exact fereastra tenisului
        BookingActivities.validateHours(TENIS, 18, 4);
        BookingActivities.validateHours(TENIS, 21, 1);
    }

    @Test
    void rejectsHoursStartingBeforeWindow() {
        assertThatThrownBy(() -> BookingActivities.validateHours(TENIS, 17, 2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("18:00")
                .hasMessageContaining("22:00");
    }

    @Test
    void rejectsHoursEndingAfterWindow() {
        assertThatThrownBy(() -> BookingActivities.validateHours(TENIS, 21, 2))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void activityWithoutWindowAcceptsAnyHours() {
        BookingActivities.validateHours(SPORT_GENERAL, 8, 4);
    }
}
