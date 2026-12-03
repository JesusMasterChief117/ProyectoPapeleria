package com.paperstation.pos.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Cálculo del cobro por tiempo de uso de un equipo (importe antes de IVA).
 *
 * @param stationName nombre del equipo
 * @param clientName  cliente que lo usó
 * @param startedAt   inicio de la sesión
 * @param endedAt     momento del cálculo / cierre
 * @param elapsed     tiempo real de uso
 * @param blocks      bloques de tiempo cobrados (redondeados hacia arriba, con mínimo)
 * @param amount      importe a cobrar antes de IVA
 */
public record StationCharge(
        String stationName,
        String clientName,
        LocalDateTime startedAt,
        LocalDateTime endedAt,
        Duration elapsed,
        int blocks,
        BigDecimal amount
) {
}