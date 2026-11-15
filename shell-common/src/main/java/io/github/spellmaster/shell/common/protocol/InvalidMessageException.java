package io.github.spellmaster.shell.common.protocol;

import java.io.IOException;

/**
 * Отримано повідомлення, що порушує протокол: некоректний JSON, невідомий тип,
 * відсутні обов'язкові поля або занадто довгий рядок.
 */
public class InvalidMessageException extends IOException {

    public InvalidMessageException(String message) {
        super(message);
    }

    public InvalidMessageException(String message, Throwable cause) {
        super(message, cause);
    }
}
