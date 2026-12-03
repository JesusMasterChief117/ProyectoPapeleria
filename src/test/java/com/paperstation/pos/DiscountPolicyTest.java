
package com.paperstation.pos;

import com.paperstation.pos.service.DiscountPolicy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DiscountPolicyTest {

    @Test
    void descuentoDelDiezPorCiento() {
        DiscountPolicy descuento =
                DiscountPolicy.percentage(new BigDecimal("10"));

        BigDecimal resultado = descuento.discountFor(
                new BigDecimal("100.00"),
                List.of()
        );

        assertEquals(new BigDecimal("10.00"), resultado);
    }

    @Test
    void descuentoFijo() {
        DiscountPolicy descuento =
                DiscountPolicy.fixedAmount(new BigDecimal("20.00"));

        BigDecimal resultado = descuento.discountFor(
                new BigDecimal("100.00"),
                List.of()
        );

        assertEquals(new BigDecimal("20.00"), resultado);
    }

    @Test
    void rechazarDescuentoMayorAlCien() {
        assertThrows(IllegalArgumentException.class, () ->
                DiscountPolicy.percentage(new BigDecimal("150"))
        );
    }

    @Test
    void descuentoCero() {
        DiscountPolicy descuento = DiscountPolicy.none();

        BigDecimal resultado = descuento.discountFor(
                new BigDecimal("100.00"),
                List.of()
        );

        assertEquals(BigDecimal.ZERO, resultado);
    }
}
