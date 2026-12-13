package com.usv.app.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Calculul pur (fără DB) al sumelor unei rezervări:
 * bază (tarif × ore) + încălzire (supliment × ore) + echipamente − reducere.
 */
final class BookingPricing {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private BookingPricing() {
    }

    /** Sumele calculate, toate rotunjite la 2 zecimale. */
    record Amounts(BigDecimal unitPrice,
                   BigDecimal baseAmount,
                   BigDecimal heatingAmount,
                   BigDecimal equipmentAmount,
                   BigDecimal discountAmount,
                   BigDecimal totalAmount) {
    }

    /**
     * @param hourlyPrice     tariful pe oră pentru statutul utilizatorului
     * @param hours           numărul de ore rezervate
     * @param heatingPerHour  suplimentul de încălzire pe oră; {@code null} = facilitatea nu are încălzire
     * @param heating         utilizatorul a cerut încălzire
     * @param equipmentAmount valoarea echipamentelor închiriate
     * @param discountPercent reducerea procentuală a statutului (aplicată pe total brut)
     * @throws IllegalArgumentException dacă se cere încălzire la o facilitate fără această opțiune
     */
    static Amounts calculate(BigDecimal hourlyPrice,
                             int hours,
                             BigDecimal heatingPerHour,
                             boolean heating,
                             BigDecimal equipmentAmount,
                             BigDecimal discountPercent) {
        if (heating && heatingPerHour == null) {
            throw new IllegalArgumentException("Facilitatea selectată nu are opțiunea de încălzire.");
        }

        BigDecimal hoursCount = BigDecimal.valueOf(hours);
        BigDecimal unitPrice = scale(hourlyPrice);
        BigDecimal baseAmount = scale(unitPrice.multiply(hoursCount));
        BigDecimal heatingAmount = heating ? scale(heatingPerHour.multiply(hoursCount)) : scale(BigDecimal.ZERO);
        BigDecimal equipment = scale(equipmentAmount);

        BigDecimal grossTotal = baseAmount.add(heatingAmount).add(equipment);
        BigDecimal discountAmount = grossTotal.multiply(discountPercent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        BigDecimal totalAmount = grossTotal.subtract(discountAmount).max(BigDecimal.ZERO);

        return new Amounts(unitPrice, baseAmount, heatingAmount, equipment, discountAmount, scale(totalAmount));
    }

    private static BigDecimal scale(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
