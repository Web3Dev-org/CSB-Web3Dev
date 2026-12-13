package com.usv.app.service;

import java.util.List;

/**
 * Reguli pure (fără DB) pentru unitatea aleasă la rezervare (ex. culoarul bazinului).
 * Fiecare unitate are calendarul ei.
 */
final class BookingUnits {

    private BookingUnits() {
    }

    record Unit(long id, String name) {
    }

    /**
     * Unitatea aleasă, sau {@code null} pentru facilitățile care se rezervă întregi.
     *
     * @throws IllegalArgumentException dacă unitatea lipsește, nu aparține facilității
     *                                  sau facilitatea nu are unități
     */
    static Unit resolve(List<Unit> units, Long requestedId) {
        if (units.isEmpty()) {
            if (requestedId != null) {
                throw new IllegalArgumentException("Facilitatea selectată nu are culoare sau unități de ales.");
            }
            return null;
        }
        if (requestedId == null) {
            throw new IllegalArgumentException("Alege culoarul pe care vrei să îl rezervi.");
        }
        return units.stream()
                .filter(u -> u.id() == requestedId)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Culoarul selectat nu aparține facilității."));
    }
}
