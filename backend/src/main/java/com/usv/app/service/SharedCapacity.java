package com.usv.app.service;

/**
 * Capacitatea comună a unei facilități cu unități (ex. bazinul cu 6 culoare), calcul pur:
 * culoarele închiriate sunt exclusive, iar biletele pe persoană (ex. înot de agrement)
 * folosesc culoarele rămase, câte {@code personsPerUnit} persoane pe culoar.
 */
final class SharedCapacity {

    private SharedCapacity() {
    }

    /** Locurile libere pe persoană într-o oră. */
    static int freeSpots(int units, int personsPerUnit, int rentedUnits, int tickets) {
        return Math.max(0, (units - rentedUnits) * personsPerUnit - tickets);
    }

    /**
     * {@code true} dacă mai rămâne un culoar neocupat de închirieri sau de biletele vândute
     * (biletele ocupă ⌈bilete / persoane pe culoar⌉ culoare).
     *
     * @param personsPerUnit {@code null} = facilitatea nu are bilete pe persoană
     */
    static boolean canRentUnit(int units, Integer personsPerUnit, int rentedUnits, int tickets) {
        int unitsUsedByTickets = personsPerUnit == null || tickets == 0
                ? 0
                : Math.ceilDiv(tickets, personsPerUnit);
        return rentedUnits + unitsUsedByTickets < units;
    }
}
