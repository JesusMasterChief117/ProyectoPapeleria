
package com.paperstation.pos;

import com.paperstation.pos.model.Category;
import com.paperstation.pos.model.Product;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class ProductTest {

    @Test
    void crearProductoCorrectamente() {
        Product producto = new Product(
                "P001",
                "Cuaderno",
                "Cuaderno profesional",
                new BigDecimal("45.00"),
                Category.ESCOLAR,
                "book"
        );

        assertEquals("P001", producto.id());
        assertEquals("Cuaderno", producto.name());
        assertEquals(new BigDecimal("45.00"), producto.price());
    }

    @Test
    void rechazarPrecioNegativo() {
        assertThrows(IllegalArgumentException.class, () ->
                new Product(
                        "P002",
                        "Lapiz",
                        "Lapiz HB",
                        new BigDecimal("-10.00"),
                        Category.ESCOLAR,
                        "pencil"
                )
        );
    }

    @Test
    void rechazarNombreVacio() {
        assertThrows(IllegalArgumentException.class, () ->
                new Product(
                        "P003",
                        " ",
                        "Producto",
                        new BigDecimal("20.00"),
                        Category.ESCOLAR,
                        "box"
                )
        );
    }
}
