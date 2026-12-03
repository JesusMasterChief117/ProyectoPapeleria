package com.paperstation.pos.model;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Uso en curso de un equipo de cómputo: quién lo ocupa y desde cuándo.
 *
 * @param clientName nombre (o alias) del cliente; nunca vacío
 * @param startedAt  momento en que se asignó el equipo
 */
public record StationSession(String clientName, LocalDateTime startedAt) {

    public StationSession {
        Objects.requireNonNull(clientName, "clientName");
        Objects.requireNonNull(startedAt, "startedAt");
        if (clientName.isBlank()) {
            throw new IllegalArgumentException("El nombre del cliente no puede estar vacío");
        }
        clientName = clientName.strip();
    }
}