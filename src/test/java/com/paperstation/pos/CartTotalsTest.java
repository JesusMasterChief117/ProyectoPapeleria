
package com.paperstation.pos;

import com.paperstation.pos.service.CartTotals;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class CartTotalsTest {

    @Test
    void calcularBaseGravable() {

        CartTotals totales = new CartTotals(
                new BigDecimal("100.00"),
                new BigDecimal("10.00"),
                new BigDecimal("14.40"),
                new BigDecimal("104.40")
        );

        assertEquals(
                0,
                new BigDecimal("90.00").compareTo(
                        totales.taxableBase()
                )
        );
    }

    @Test
    void verificarTotalesEnCero() {

        CartTotals totales = CartTotals.ZERO;

        assertEquals(0, BigDecimal.ZERO.compareTo(totales.subtotal()));

        assertEquals(0, BigDecimal.ZERO.compareTo(totales.discount()));

        assertEquals(0, BigDecimal.ZERO.compareTo(totales.tax()));

        assertEquals(0, BigDecimal.ZERO.compareTo(totales.total()));
    }

    @Test
    void rechazarSubtotalNulo() {

        assertThrows(NullPointerException.class, () ->
                new CartTotals(
                        null,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO
                )
        );
    }
}
