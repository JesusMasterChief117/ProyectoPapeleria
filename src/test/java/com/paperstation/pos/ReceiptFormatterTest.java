
package com.paperstation.pos;

import com.paperstation.pos.model.*;
import com.paperstation.pos.service.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReceiptFormatterTest {

    @Test
    void generarTicketConProducto() {

        Product producto = new Product(
                "P001",
                "Cuaderno",
                "Cuaderno profesional",
                new BigDecimal("45.00"),
                Category.ESCOLAR,
                "book"
        );

        CartItem item = CartItem.of(producto, 2);

        CartTotals totales = new CartTotals(
                new BigDecimal("90.00"),
                BigDecimal.ZERO,
                new BigDecimal("14.40"),
                new BigDecimal("104.40")
        );

        ReceiptFormatter formatter = new ReceiptFormatter();

        String ticket = formatter.formatPreTicket(
                "Caja 01",
                "VENTA-001",
                LocalDateTime.of(2026, 12, 3, 10, 30),
                List.of(item),
                totales
        );

        assertNotNull(ticket);
        assertTrue(ticket.contains("Cuaderno"));
        assertTrue(ticket.contains("VENTA-001"));
        assertTrue(ticket.contains("TOTAL"));
    }

    @Test
    void formatearMoneda() {
        String resultado =
                ReceiptFormatter.formatCurrency(
                        new BigDecimal("100.00")
                );

        assertNotNull(resultado);
        assertFalse(resultado.isEmpty());
        assertTrue(resultado.contains("100"));
    }
}
