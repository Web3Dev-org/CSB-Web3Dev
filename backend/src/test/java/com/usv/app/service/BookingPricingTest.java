package com.usv.app.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingPricingTest {

    private static final BigDecimal NO_DISCOUNT = BigDecimal.ZERO;

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    @Test
    void addsHeatingSurchargeForEveryHour() {
        // Arrange: fotbal sub balon, student, 2 ore, încălzire +20/oră
        // Act
        BookingPricing.Amounts amounts = BookingPricing.calculate(
                bd("60"), 2, bd("20"), true, BigDecimal.ZERO, NO_DISCOUNT);

        // Assert
        assertThat(amounts.unitPrice()).isEqualByComparingTo("60.00");
        assertThat(amounts.baseAmount()).isEqualByComparingTo("120.00");
        assertThat(amounts.heatingAmount()).isEqualByComparingTo("40.00");
        assertThat(amounts.totalAmount()).isEqualByComparingTo("160.00");
    }

    @Test
    void heatingAmountIsZeroWhenNotRequested() {
        BookingPricing.Amounts amounts = BookingPricing.calculate(
                bd("60"), 2, bd("20"), false, BigDecimal.ZERO, NO_DISCOUNT);

        assertThat(amounts.heatingAmount()).isEqualByComparingTo("0.00");
        assertThat(amounts.totalAmount()).isEqualByComparingTo("120.00");
    }

    @Test
    void freeHeatingForStatusAddsNothing() {
        // Tenis sub balon, angajat: 25 cu sau fără încălzire
        BookingPricing.Amounts amounts = BookingPricing.calculate(
                bd("25"), 1, bd("0"), true, BigDecimal.ZERO, NO_DISCOUNT);

        assertThat(amounts.heatingAmount()).isEqualByComparingTo("0.00");
        assertThat(amounts.totalAmount()).isEqualByComparingTo("25.00");
    }

    @Test
    void rejectsHeatingWhenFacilityHasNoHeatingOption() {
        assertThatThrownBy(() -> BookingPricing.calculate(
                bd("50"), 1, null, true, BigDecimal.ZERO, NO_DISCOUNT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ignoresMissingHeatingOptionWhenHeatingNotRequested() {
        BookingPricing.Amounts amounts = BookingPricing.calculate(
                bd("50"), 1, null, false, BigDecimal.ZERO, NO_DISCOUNT);

        assertThat(amounts.heatingAmount()).isEqualByComparingTo("0.00");
        assertThat(amounts.totalAmount()).isEqualByComparingTo("50.00");
    }

    @Test
    void includesEquipmentAndAppliesDiscountToGrossTotal() {
        // Tenis de masă: masă 4 + palete 2; reducere 10% (dacă ar exista)
        BookingPricing.Amounts amounts = BookingPricing.calculate(
                bd("4"), 1, null, false, bd("2"), bd("10"));

        assertThat(amounts.equipmentAmount()).isEqualByComparingTo("2.00");
        assertThat(amounts.discountAmount()).isEqualByComparingTo("0.60");
        assertThat(amounts.totalAmount()).isEqualByComparingTo("5.40");
    }

    @Test
    void freeFacilityCostsNothing() {
        // Pista de atletism pentru studenți
        BookingPricing.Amounts amounts = BookingPricing.calculate(
                bd("0"), 2, null, false, BigDecimal.ZERO, NO_DISCOUNT);

        assertThat(amounts.totalAmount()).isEqualByComparingTo("0.00");
    }
}
