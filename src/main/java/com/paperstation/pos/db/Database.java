package com.paperstation.pos.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Properties;

/**
 * Acceso a PostgreSQL. La configuración se toma, en este orden, de:
 * <ol>
 *   <li>variables de entorno {@code PAPER_DB_URL}, {@code PAPER_DB_USER}, {@code PAPER_DB_PASSWORD};</li>
 *   <li>el archivo {@code db.properties} de la carpeta desde donde se ejecuta la app;</li>
 *   <li>valores por defecto ({@value #DEFAULT_URL}, usuario {@value #DEFAULT_USER}).</li>
 * </ol>
 */
public final class Database {

    private static final Logger logger = LoggerFactory.getLogger(Database.class);

    public static final String DEFAULT_URL = "jdbc:postgresql://localhost:5432/papeleria";
    public static final String DEFAULT_USER = "postgres";
    public static final String CONFIG_FILE = "db.properties";

    static {
        try {
            Class.forName("org.postgresql.Driver");
        } catch (ClassNotFoundException ex) {
            logger.warn("No se encontró el driver de PostgreSQL en el classpath/módulos");
        }
    }

    /** Trabajo que se ejecuta con una conexión abierta. */
    @FunctionalInterface
    public interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    private final String url;
    private final String user;
    private final String password;

    public Database(String url, String user, String password) {
        this.url = Objects.requireNonNull(url, "url");
        this.user = Objects.requireNonNull(user, "user");
        this.password = password == null ? "" : password;
    }

    /** Crea la conexión según variables de entorno / db.properties / valores por defecto. */
    public static Database fromConfig() {
        Properties props = new Properties();
        Path file = Path.of(CONFIG_FILE);
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                props.load(reader);
            } catch (IOException ex) {
                logger.warn("No se pudo leer {}: {}", file.toAbsolutePath(), ex.getMessage());
            }
        } else {
            logger.info("No existe {} en {}; se usan valores por defecto", CONFIG_FILE, file.toAbsolutePath());
        }
        String url = pick("PAPER_DB_URL", props.getProperty("db.url"), DEFAULT_URL);
        String user = pick("PAPER_DB_USER", props.getProperty("db.user"), DEFAULT_USER);
        String password = pick("PAPER_DB_PASSWORD", props.getProperty("db.password"), "");
        return new Database(url, user, password);
    }

    private static String pick(String envName, String fromFile, String fallback) {
        String env = System.getenv(envName);
        if (env != null && !env.isBlank()) return env.trim();
        if (fromFile != null && !fromFile.isBlank()) return fromFile.trim();
        return fallback;
    }

    public String describe() {
        return url + " (usuario " + user + ")";
    }

    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    /** Verifica que se pueda conectar; lanza {@link DataAccessException} si no. */
    public void checkConnection() {
        execute(c -> {
            if (!c.isValid(3)) {
                throw new SQLException("La conexión no es válida");
            }
            return null;
        });
    }

    /** Ejecuta una consulta o actualización simple (autocommit). */
    public <T> T execute(SqlWork<T> work) {
        try (Connection c = getConnection()) {
            return work.run(c);
        } catch (SQLException ex) {
            throw new DataAccessException(ex.getMessage(), ex);
        }
    }

    /** Ejecuta varias operaciones como una sola transacción (todo o nada). */
    public <T> T inTransaction(SqlWork<T> work) {
        try (Connection c = getConnection()) {
            c.setAutoCommit(false);
            try {
                T result = work.run(c);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException ex) {
                try {
                    c.rollback();
                } catch (SQLException rollbackError) {
                    ex.addSuppressed(rollbackError);
                }
                if (ex instanceof RuntimeException re) {
                    throw re;
                }
                throw new DataAccessException(ex.getMessage(), ex);
            }
        } catch (SQLException ex) {
            throw new DataAccessException(ex.getMessage(), ex);
        }
    }
}