package com.usv.app.service;

import java.util.List;

/**
 * Reguli pure (fără DB) pentru activitatea aleasă la rezervare
 * (ex. Sala de sport: Tenis / Baschet, handbal, volei).
 */
final class BookingActivities {

    private BookingActivities() {
    }

    /**
     * O activitate a facilității; {@code startHour}/{@code endHour} = fereastra orară permisă
     * (null = programul facilității).
     */
    /**
     * @param personsPerUnit doar la biletele pe persoană (ex. înot de agrement): câte persoane
     *                       încap pe o unitate liberă; {@code null} = rezervare de facilitate / unitate
     */
    record Activity(long id, String name, Integer startHour, Integer endHour, Integer personsPerUnit) {
        Activity(long id, String name, Integer startHour, Integer endHour) {
            this(id, name, startHour, endHour, null);
        }

        boolean isTicket() {
            return personsPerUnit != null;
        }
    }

    /**
     * Activitatea cerută, sau singura activitate a facilității dacă nu s-a cerut una.
     *
     * @throws IllegalArgumentException dacă activitatea lipsește, e ambiguă sau nu aparține facilității
     */
    static Activity resolve(List<Activity> activities, Long requestedId) {
        if (activities.isEmpty()) {
            throw new IllegalArgumentException("Facilitatea nu are activități disponibile.");
        }
        if (requestedId == null) {
            if (activities.size() > 1) {
                throw new IllegalArgumentException("Alege activitatea pe care vrei să o rezervi.");
            }
            return activities.getFirst();
        }
        return activities.stream()
                .filter(a -> a.id() == requestedId)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Activitatea selectată nu aparține facilității."));
    }

    /**
     * Verifică faptul că intervalul [startHour, startHour + hours) se încadrează în fereastra activității.
     *
     * @throws IllegalArgumentException dacă intervalul iese din fereastră
     */
    static void validateHours(Activity activity, int startHour, int hours) {
        int endHour = startHour + hours;
        boolean startsTooEarly = activity.startHour() != null && startHour < activity.startHour();
        boolean endsTooLate = activity.endHour() != null && endHour > activity.endHour();
        if (startsTooEarly || endsTooLate) {
            throw new IllegalArgumentException(String.format(
                    "Activitatea „%s” se poate rezerva doar între %02d:00 și %02d:00.",
                    activity.name(),
                    activity.startHour() != null ? activity.startHour() : 0,
                    activity.endHour() != null ? activity.endHour() : 24));
        }
    }
}
