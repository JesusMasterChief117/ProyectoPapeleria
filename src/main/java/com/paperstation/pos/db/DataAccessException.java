package com.paperstation.pos.db;

/** Error al hablar con la base de datos (envuelve {@link java.sql.SQLException}). */
public class DataAccessException extends RuntimeException {

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}