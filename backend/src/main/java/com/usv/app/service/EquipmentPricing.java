package com.usv.app.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Reguli pure (fără DB) pentru echipamentele extra ale unei rezervări.
 * Unitatea de preț ({@code equipment.price_unit}):
 * {@code rezervare} = o dată pe rezervare, {@code bucata} = pe bucată,
 * {@code ora} = pe oră (preț × numărul de ore rezervate).
 */
final class EquipmentPricing {

    static final String PER_BOOKING = "rezervare";
    static final String PER_PIECE = "bucata";
    static final String PER_HOUR = "ora";

    private EquipmentPricing() {
    }

    /**
     * Prețul unei „unități” din rezervare: pentru echipamentele pe oră include deja
     * numărul de ore, astfel încât totalul liniei rămâne {@code unitPrice × quantity}.
     */
    static BigDecimal effectiveUnitPrice(BigDecimal price, String priceUnit, int hours) {
        BigDecimal unit = switch (priceUnit) {
            case PER_BOOKING, PER_PIECE -> price;
            case PER_HOUR -> price.multiply(BigDecimal.valueOf(hours));
            default -> throw new IllegalArgumentException("Unitate de preț necunoscută: " + priceUnit);
        };
        return unit.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * @param equipmentActivityId activitatea echipamentului ({@code null} = toate activitățile)
     * @param chosenActivityId    activitatea aleasă la rezervare
     * @throws IllegalArgumentException dacă echipamentul nu e pentru activitatea aleasă sau
     *                                  dacă se cer mai multe bucăți dintr-un echipament care nu se vinde pe bucată
     */
    static void validate(String name, String priceUnit, int quantity,
                         Long equipmentActivityId, long chosenActivityId) {
        if (equipmentActivityId != null && !Objects.equals(equipmentActivityId, chosenActivityId)) {
            throw new IllegalArgumentException(
                    "Echipamentul '" + name + "' nu se poate închiria pentru activitatea selectată.");
        }
        if (!PER_PIECE.equals(priceUnit) && quantity != 1) {
            throw new IllegalArgumentException(
                    "Echipamentul '" + name + "' se poate adăuga o singură dată pe rezervare.");
        }
    }
}
