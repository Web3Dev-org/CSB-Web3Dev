package com.usv.app.service;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Programul unei zile, eventual cu mai multe intervale (ex. bazinul: 06–08 și 20–21).
 * Calcul pur, fără DB.
 */
final class OpeningHours {

    private OpeningHours() {
    }

    /** Interval orar [open, close), ore întregi. */
    record Interval(int open, int close) {
    }

    /** {@code true} dacă ora {@code hour} se află într-unul dintre intervale. */
    static boolean isOpenAt(List<Interval> intervals, int hour) {
        return intervals.stream().anyMatch(i -> hour >= i.open() && hour < i.close());
    }

    /** {@code true} dacă [startHour, startHour + hours) încape în întregime într-un singur interval. */
    static boolean fits(List<Interval> intervals, int startHour, int hours) {
        int endHour = startHour + hours;
        return intervals.stream().anyMatch(i -> startHour >= i.open() && endHour <= i.close());
    }

    /** Ex. „06:00 - 08:00, 20:00 - 21:00”. */
    static String describe(List<Interval> intervals) {
        return intervals.stream()
                .sorted(Comparator.comparingInt(Interval::open))
                .map(i -> String.format("%02d:00 - %02d:00", i.open(), i.close()))
                .collect(Collectors.joining(", "));
    }
}
