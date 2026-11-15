package io.github.spellmaster.shell.server.db;

/** Порушено обмеження унікальності: такий логін або назва закладки вже є. */
public class DuplicateKeyException extends DataAccessException {

    public DuplicateKeyException(String message, Throwable cause) {
        super(message, cause);
    }
}
