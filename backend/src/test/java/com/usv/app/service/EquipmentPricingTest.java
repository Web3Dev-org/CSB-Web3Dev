package com.usv.app.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EquipmentPricingTest {

    private static final long TENIS = 5L;
    private static final long BASCHET = 6L;

    @Test
    void perBookingPriceIsChargedOnce() {
        BigDecimal unit = EquipmentPricing.effectiveUnitPrice(new BigDecimal("10"), "rezervare", 3);

        assertThat(unit).isEqualByComparingTo("10.00");
    }

    @Test
    void perPiecePriceIsChargedOnceForEachPiece() {
        BigDecimal unit = EquipmentPricing.effectiveUnitPrice(new BigDecimal("5"), "bucata", 3);

        assertThat(unit).isEqualByComparingTo("5.00");
    }

    @Test
    void perHourPriceIsMultipliedByBookedHours() {
        // Arbitru 50 RON/oră, rezervare de 2 ore
        BigDecimal unit = EquipmentPricing.effectiveUnitPrice(new BigDecimal("50"), "ora", 2);

        assertThat(unit).isEqualByComparingTo("100.00");
    }

    @Test
    void rejectsUnknownPriceUnit() {
        assertThatThrownBy(() -> EquipmentPricing.effectiveUnitPrice(BigDecimal.ONE, "lunar", 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void acceptsSeveralPiecesForPerPieceItem() {
        EquipmentPricing.validate("Rachetă de tenis", "bucata", 4, TENIS, TENIS);
    }

    @Test
    void rejectsQuantityAboveOneForPerBookingOrPerHourItem() {
        assertThatThrownBy(() -> EquipmentPricing.validate("Set de veste de echipă", "rezervare", 2, null, TENIS))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Set de veste de echipă");
        assertThatThrownBy(() -> EquipmentPricing.validate("Arbitru", "ora", 2, BASCHET, BASCHET))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsItemOfAnotherActivity() {
        assertThatThrownBy(() -> EquipmentPricing.validate("Rachetă de tenis", "bucata", 1, TENIS, BASCHET))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("activitatea selectată");
    }

    @Test
    void itemWithoutActivityFitsEveryActivity() {
        EquipmentPricing.validate("Vestiar cu dulap", "rezervare", 1, null, BASCHET);
    }
}
