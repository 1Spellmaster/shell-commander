package io.github.spellmaster.shell.common.protocol.message;

import io.github.spellmaster.shell.common.model.FileInfo;

import java.util.Objects;

/**
 * Конфлікт імен під час копіювання чи переміщення: у каталозі призначення вже є об'єкт із таким іменем.
 * Операція чекає, доки клієнт надішле {@link ConflictDecision}.
 *
 * @param requestId номер запиту, яким запущено операцію
 * @param source    об'єкт, що копіюється (переміщується)
 * @param existing  об'єкт, який уже є в каталозі призначення
 */
public record ConflictResponse(long requestId, FileInfo source, FileInfo existing) implements ServerMessage {

    public ConflictResponse {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(existing, "existing");
    }
}
