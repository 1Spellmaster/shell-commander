package io.github.spellmaster.shell.common.protocol.message;

import java.util.Objects;

/**
 * Помилка виконання запиту.
 *
 * @param requestId номер запиту або {@code NO_REQUEST}, якщо запит не вдалося прочитати
 * @param code      код помилки
 * @param message   пояснення для користувача; якщо не задано — типовий опис коду
 */
public record ErrorResponse(long requestId, ErrorCode code, String message) implements ServerMessage {

    public ErrorResponse {
        Objects.requireNonNull(code, "code");
        message = message == null || message.isBlank() ? code.title() : message;
    }
}
