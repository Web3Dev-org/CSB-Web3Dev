package com.usv.app.service;

import java.time.LocalDate;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * Sezoanele în care se pot rezerva facilitățile (fără DB):
 * {@code iarna} = 1 noiembrie – 31 martie (terenul cu balon),
 * {@code vara} = 1 aprilie – 31 octombrie (fără balon),
 * {@code null} = tot anul.
 */
final class FacilitySeasons {

    static final String WINTER = "iarna";
    static final String SUMMER = "vara";

    private static final DateTimeFormatter RO_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private FacilitySeasons() {
    }

    static boolean isOpenOn(String season, LocalDate date) {
        if (season == null) {
            return true;
        }
        boolean winterDate = isWinter(date.getMonth());
        return switch (season) {
            case WINTER -> winterDate;
            case SUMMER -> !winterDate;
            default -> throw new IllegalArgumentException("Sezon necunoscut: " + season);
        };
    }

    /** {@code true} dacă facilitatea e în sezon în cel puțin o zi din intervalul [from, to]. */
    static boolean isOpenOnAnyDay(String season, LocalDate from, LocalDate to) {
        return from.datesUntil(to.plusDays(1)).anyMatch(date -> isOpenOn(season, date));
    }

    /** Perioadă de închidere (ex. sesiune, vacanță), cu ambele capete incluse. */
    record Closure(LocalDate startDate, LocalDate endDate, String reason) {
        boolean covers(LocalDate date) {
            return !date.isBefore(startDate) && !date.isAfter(endDate);
        }
    }

    /** Închiderea care acoperă data, dacă există. */
    static Optional<Closure> closureOn(List<Closure> closures, LocalDate date) {
        return closures.stream().filter(c -> c.covers(date)).findFirst();
    }

    /** {@code true} dacă facilitatea e în sezon și nu e închisă în ziua respectivă. */
    static boolean isBookableOn(String season, List<Closure> closures, LocalDate date) {
        return isOpenOn(season, date) && closureOn(closures, date).isEmpty();
    }

    /** {@code true} dacă facilitatea se poate rezerva în cel puțin o zi din intervalul [from, to]. */
    static boolean isBookableOnAnyDay(String season, List<Closure> closures, LocalDate from, LocalDate to) {
        return from.datesUntil(to.plusDays(1)).anyMatch(date -> isBookableOn(season, closures, date));
    }

    /** Ex. „Facilitatea este închisă între 21.12.2026 și 04.01.2027 (Vacanța de iarnă).” */
    static String closedMessage(Closure closure) {
        String period = "între " + closure.startDate().format(RO_DATE) + " și " + closure.endDate().format(RO_DATE);
        return closure.reason() == null
                ? "Facilitatea este închisă " + period + "."
                : "Facilitatea este închisă " + period + " (" + closure.reason() + ").";
    }

    static String outOfSeasonMessage(String season) {
        return WINTER.equals(season)
                ? "Facilitatea se poate rezerva doar iarna (1 noiembrie – 31 martie)."
                : "Facilitatea se poate rezerva doar vara (1 aprilie – 31 octombrie).";
    }

    private static boolean isWinter(Month month) {
        return month.getValue() >= Month.NOVEMBER.getValue() || month.getValue() <= Month.MARCH.getValue();
    }
}
