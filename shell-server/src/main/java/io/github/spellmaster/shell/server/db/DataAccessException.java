package io.github.spellmaster.shell.server.db;

/** Помилка під час роботи з базою даних (обгортка для {@link java.sql.SQLException}). */
public class DataAccessException extends RuntimeException {

    public DataAccessException(String message) {
        super(message);
    }

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
