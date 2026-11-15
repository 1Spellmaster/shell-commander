package io.github.spellmaster.shell.common.protocol.message;

import java.util.Objects;

/**
 * Текстова відповідь для командного рядка: довідка, підтвердження виконання тощо.
 *
 * @param requestId номер запиту
 * @param text      текст (може містити кілька рядків)
 */
public record TextResponse(long requestId, String text) implements ServerMessage {

    public TextResponse {
        Objects.requireNonNull(text, "text");
    }
}
