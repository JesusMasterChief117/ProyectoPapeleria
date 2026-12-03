package com.paperstation.pos.model;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;

import java.util.Objects;

/**
 * Equipo de cómputo del cibercafé (p. ej. «PC 01»). Está libre o tiene una {@link StationSession}
 * en curso; la sesión es observable para que la interfaz se actualice sola.
 */
public final class Station {

    private final String name;
    private final ReadOnlyObjectWrapper<StationSession> session = new ReadOnlyObjectWrapper<>(this, "session");

    public Station(String name) {
        this.name = Objects.requireNonNull(name, "name");
    }

    public String getName() {
        return name;
    }

    /** Sesión en curso, o {@code null} si el equipo está libre. */
    public StationSession getSession() {
        return session.get();
    }

    public ReadOnlyObjectProperty<StationSession> sessionProperty() {
        return session.getReadOnlyProperty();
    }

    public boolean isOccupied() {
        return session.get() != null;
    }

    /** Uso interno del servicio: abre ({@code != null}) o cierra ({@code null}) la sesión. */
    public void setSession(StationSession newSession) {
        session.set(newSession);
    }

    @Override
    public String toString() {
        return name;
    }
}