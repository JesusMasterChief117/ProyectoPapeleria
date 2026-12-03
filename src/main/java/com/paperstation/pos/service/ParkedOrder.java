package com.paperstation.pos.service;

import com.paperstation.pos.model.OrderItem;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * Venta puesta en espera (modelo inmutable): una cuenta guardada temporalmente para atender a otro
 * cliente y recuperarla después, o eliminarla si el cliente ya no regresa.
 *
 * @param number         consecutivo de la espera dentro de la sesión (1, 2, 3…)
 * @param parkedAt       momento en que se puso en espera
 * @param items          líneas guardadas (no vacía)
 * @param discountPolicy descuento que tenía la venta; se restaura al recuperarla
 * @param totals         importes de la venta al momento de ponerla en espera (solo informativos)
 */
public record ParkedOrder(
        int number,
        LocalDateTime parkedAt,
        List<OrderItem> items,
        DiscountPolicy discountPolicy,
        CartTotals totals
) {

    public ParkedOrder {
        Objects.requireNonNull(parkedAt, "parkedAt");
        Objects.requireNonNull(items, "items");
        Objects.requireNonNull(totals, "totals");
        if (items.isEmpty()) {
            throw new IllegalArgumentException("Una venta en espera debe contener al menos un artículo");
        }
        items = List.copyOf(items);
        discountPolicy = discountPolicy != null ? discountPolicy : DiscountPolicy.none();
    }

    /** Nombre visible de la espera, p. ej. {@code Espera #2}. */
    public String label() {
        return "Espera #" + number;
    }

    /** Total de unidades guardadas. */
    public int totalUnits() {
        return items.stream().mapToInt(OrderItem::quantity).sum();
    }
}