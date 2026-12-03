package com.paperstation.pos.db;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Equipos y sesiones del cibercafé ({@code catalogo_equipos} y {@code sesiones_ciber}). */
public final class StationDao {

    /** Sesión que seguía abierta cuando se cerró la app. */
    public record ActiveSession(long id, String stationName, String clientName, LocalDateTime startedAt) {
    }

    private final Database db;

    public StationDao(Database db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    /** Abre una sesión «Activa» y marca el equipo como «Ocupada». Devuelve el id de la sesión. */
    public long openSession(String stationName, String clientName, LocalDateTime startedAt) {
        return db.inTransaction(c -> {
            int stationId = ensureStation(c, stationName);
            long sessionId;
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO sesiones_ciber (id_equipo, nombre_cliente_temporal, hora_inicio, estado)
                    VALUES (?, ?, ?, 'Activa') RETURNING id_sesion
                    """)) {
                ps.setInt(1, stationId);
                ps.setString(2, clientName);
                ps.setTimestamp(3, Timestamp.valueOf(startedAt));
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    sessionId = rs.getLong(1);
                }
            }
            setStationState(c, stationId, "Ocupada");
            return sessionId;
        });
    }

    /** Cierra la sesión («Finalizada») con lo cobrado y libera el equipo. */
    public void closeSession(long sessionId, LocalDateTime endedAt, int minutes, int blocks, BigDecimal amount) {
        db.inTransaction(c -> {
            int stationId;
            try (PreparedStatement ps = c.prepareStatement("""
                    UPDATE sesiones_ciber
                       SET estado = 'Finalizada', hora_fin = ?, minutos_consumidos = ?,
                           bloques_cobrados = ?, total_pagar = ?
                     WHERE id_sesion = ?
                    RETURNING id_equipo
                    """)) {
                ps.setTimestamp(1, Timestamp.valueOf(endedAt));
                ps.setInt(2, minutes);
                ps.setInt(3, blocks);
                ps.setBigDecimal(4, amount);
                ps.setLong(5, sessionId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return null;   // la sesión ya no existe: nada que liberar
                    stationId = rs.getInt(1);
                }
            }
            setStationState(c, stationId, "Disponible");
            return null;
        });
    }

    /** Sesiones que quedaron abiertas (para retomar el cronómetro al reiniciar la app). */
    public List<ActiveSession> findActive() {
        return db.execute(c -> {
            List<ActiveSession> list = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT s.id_sesion, e.nombre_equipo,
                           COALESCE(s.nombre_cliente_temporal, 'Cliente') AS cliente, s.hora_inicio
                      FROM sesiones_ciber s JOIN catalogo_equipos e ON e.id_equipo = s.id_equipo
                     WHERE s.estado = 'Activa'
                     ORDER BY s.hora_inicio
                    """);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new ActiveSession(rs.getLong(1), rs.getString(2), rs.getString(3),
                            rs.getTimestamp(4).toLocalDateTime()));
                }
            }
            return list;
        });
    }

    // ------------------------------------------------------------------ auxiliares

    private static int ensureStation(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO catalogo_equipos (nombre_equipo) VALUES (?) ON CONFLICT (nombre_equipo) DO NOTHING")) {
            ps.setString(1, name);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id_equipo FROM catalogo_equipos WHERE nombre_equipo = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static void setStationState(Connection c, int stationId, String state) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE catalogo_equipos SET estado_actual = ? WHERE id_equipo = ?")) {
            ps.setString(1, state);
            ps.setInt(2, stationId);
            ps.executeUpdate();
        }
    }
}