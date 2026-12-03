package com.paperstation.pos.service;

import com.paperstation.pos.db.DataAccessException;
import com.paperstation.pos.db.StationDao;
import com.paperstation.pos.model.Station;
import com.paperstation.pos.model.StationSession;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Administra los equipos de cómputo del cibercafé: asignación de clientes y cobro por tiempo.
 *
 * <p><strong>Política de cobro</strong> (ajústala en las constantes): el tiempo se cobra por bloques
 * de {@value #BLOCK_MINUTES} minutos, redondeando hacia arriba, con un mínimo de
 * {@value #MINIMUM_BLOCKS} bloque. La tarifa es por hora y no incluye IVA (el carrito lo agrega).</p>
 *
 * <p><strong>Persistencia:</strong> con un {@link StationDao} cada sesión se guarda en
 * {@code sesiones_ciber} y las que quedaron abiertas al cerrar la app se retoman al arrancar.
 * Sin DAO (o si la BD falla) el servicio sigue funcionando en memoria.</p>
 */
public final class StationService {

    private static final Logger logger = LoggerFactory.getLogger(StationService.class);

    /** Tarifa por hora de uso, antes de IVA (igual al producto «Renta PC / Internet (1 Hora)»). */
    public static final BigDecimal HOURLY_RATE = new BigDecimal("20.00");

    /** Tamaño del bloque de cobro, en minutos. */
    public static final int BLOCK_MINUTES = 15;

    /** Bloques mínimos que se cobran aunque el uso sea menor. */
    public static final int MINIMUM_BLOCKS = 1;

    /** Cantidad de equipos disponibles por defecto. */
    public static final int DEFAULT_STATION_COUNT = 6;

    private final Clock clock;
    private final StationDao stationDao;
    private final ObservableList<Station> stations = FXCollections.observableArrayList();
    private final ObservableList<Station> readOnlyStations = FXCollections.unmodifiableObservableList(stations);
    private final Map<Station, Long> sessionIds = new HashMap<>();
    private final Set<Station> chargedStations = new HashSet<>();
    private Consumer<String> persistenceErrorHandler = message -> { };
    private int clientSequence = 0;

    public StationService() {
        this(Clock.systemDefaultZone(), DEFAULT_STATION_COUNT, null);
    }

    /** Servicio respaldado por la base de datos ({@code null} = solo memoria). */
    public StationService(StationDao stationDao) {
        this(Clock.systemDefaultZone(), DEFAULT_STATION_COUNT, stationDao);
    }

    public StationService(Clock clock, int stationCount) {
        this(clock, stationCount, null);
    }

    public StationService(Clock clock, int stationCount, StationDao stationDao) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.stationDao = stationDao;
        if (stationCount < 1) {
            throw new IllegalArgumentException("Debe haber al menos un equipo");
        }
        for (int i = 1; i <= stationCount; i++) {
            stations.add(new Station(String.format("PC %02d", i)));
        }
        restoreActiveSessions();
    }

    public ObservableList<Station> getStations() {
        return readOnlyStations;
    }

    public LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    public long occupiedCount() {
        return stations.stream().filter(Station::isOccupied).count();
    }

    /** Recibe los avisos de fallos de la base de datos (p. ej. para mostrarlos en la barra de estado). */
    public void setPersistenceErrorHandler(Consumer<String> handler) {
        this.persistenceErrorHandler = handler != null ? handler : message -> { };
    }

    /**
     * Asigna el equipo a un cliente y empieza a contar el tiempo.
     *
     * @param clientName nombre del cliente; si está vacío se usa «Cliente N»
     * @throws IllegalStateException si el equipo ya está ocupado
     */
    public void assign(Station station, String clientName) {
        requireKnown(station);
        if (station.isOccupied()) {
            throw new IllegalStateException(station.getName() + " ya está ocupado");
        }
        clientSequence++;
        String name = clientName == null || clientName.isBlank() ? "Cliente " + clientSequence : clientName;
        StationSession session = new StationSession(name, now());
        station.setSession(session);

        if (stationDao != null) {
            try {
                long id = stationDao.openSession(station.getName(), session.clientName(), session.startedAt());
                sessionIds.put(station, id);
            } catch (DataAccessException ex) {
                reportPersistenceError("No se pudo guardar la sesión de " + station.getName(), ex);
            }
        }
    }

    /** Cobro acumulado hasta este momento, sin cerrar la sesión. */
    public StationCharge currentCharge(Station station) {
        requireKnown(station);
        StationSession session = station.getSession();
        if (session == null) {
            throw new IllegalStateException(station.getName() + " está libre");
        }
        LocalDateTime end = now();
        Duration elapsed = Duration.between(session.startedAt(), end);
        if (elapsed.isNegative()) {
            elapsed = Duration.ZERO;
        }
        int blocks = billedBlocks(elapsed);
        return new StationCharge(station.getName(), session.clientName(), session.startedAt(), end,
                elapsed, blocks, amountFor(blocks));
    }

    /**
     * Id (en {@code sesiones_ciber}) de la sesión en curso del equipo con ese nombre,
     * o {@code 0} si no hay sesión o no se pudo guardar.
     */
    public long sessionIdFor(String stationName) {
        Station station = findByName(stationName);
        return station == null ? 0L : sessionIds.getOrDefault(station, 0L);
    }

    /** Avisa que el tiempo de este equipo ya se agregó al ticket; el siguiente {@link #release} lo registra como cobrado. */
    public void markCharged(String stationName) {
        Station station = findByName(stationName);
        if (station != null) {
            chargedStations.add(station);
        }
    }

    /**
     * Libera el equipo (cierra la sesión). Si antes se llamó a {@link #markCharged} se guarda lo cobrado;
     * si no (sesión cancelada) se guarda como finalizada con cobro 0.
     */
    public void release(Station station) {
        requireKnown(station);
        StationSession session = station.getSession();
        boolean charged = chargedStations.remove(station);
        Long sessionId = sessionIds.remove(station);

        if (session != null && sessionId != null && stationDao != null) {
            LocalDateTime end = now();
            Duration elapsed = Duration.between(session.startedAt(), end);
            if (elapsed.isNegative()) {
                elapsed = Duration.ZERO;
            }
            int blocks = charged ? billedBlocks(elapsed) : 0;
            BigDecimal amount = charged ? amountFor(blocks) : BigDecimal.ZERO.setScale(2);
            try {
                stationDao.closeSession(sessionId, end, (int) elapsed.toMinutes(), blocks, amount);
            } catch (DataAccessException ex) {
                reportPersistenceError("No se pudo cerrar la sesión de " + station.getName(), ex);
            }
        }
        station.setSession(null);
    }

    /** Bloques a cobrar para un tiempo de uso: hacia arriba y con el mínimo configurado. */
    public static int billedBlocks(Duration elapsed) {
        long blockSeconds = BLOCK_MINUTES * 60L;
        long blocks = (Math.max(0L, elapsed.getSeconds()) + blockSeconds - 1) / blockSeconds;
        return (int) Math.max(MINIMUM_BLOCKS, blocks);
    }

    /** Importe (antes de IVA) de {@code blocks} bloques a la tarifa por hora. */
    public static BigDecimal amountFor(int blocks) {
        return HOURLY_RATE
                .multiply(BigDecimal.valueOf((long) BLOCK_MINUTES * blocks))
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    /** Formato {@code HH:MM:SS} para el cronómetro. */
    public static String formatClock(Duration elapsed) {
        long total = Math.max(0L, elapsed.getSeconds());
        return String.format("%02d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60);
    }

    /** Formato corto para el ticket: «37 min» o «1h05». */
    public static String formatShort(Duration elapsed) {
        long minutes = Math.max(0L, elapsed.toMinutes());
        return minutes < 60 ? minutes + " min" : String.format("%dh%02d", minutes / 60, minutes % 60);
    }

    // ------------------------------------------------------------------ internos

    /** Retoma las sesiones que seguían «Activa» en la BD cuando se cerró la app. */
    private void restoreActiveSessions() {
        if (stationDao == null) {
            return;
        }
        try {
            for (StationDao.ActiveSession active : stationDao.findActive()) {
                Station station = findByName(active.stationName());
                if (station != null && !station.isOccupied()) {
                    station.setSession(new StationSession(active.clientName(), active.startedAt()));
                    sessionIds.put(station, active.id());
                }
            }
        } catch (DataAccessException ex) {
            reportPersistenceError("No se pudieron recuperar las sesiones abiertas", ex);
        }
    }

    private Station findByName(String name) {
        for (Station station : stations) {
            if (station.getName().equals(name)) {
                return station;
            }
        }
        return null;
    }

    private void reportPersistenceError(String message, DataAccessException ex) {
        logger.error("{}: {}", message, ex.getMessage(), ex);
        persistenceErrorHandler.accept(message + " en la base de datos (se sigue en memoria).");
    }

    private void requireKnown(Station station) {
        if (station == null || !stations.contains(station)) {
            throw new IllegalArgumentException("Equipo desconocido");
        }
    }
}