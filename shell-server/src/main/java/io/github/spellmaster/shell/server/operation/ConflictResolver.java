package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;

/**
 * Вибір дії, коли в каталозі призначення вже є об'єкт із таким іменем (ФВ-07, ФВ-08).
 * Інтерактивна реалізація запитує користувача через клієнт; поки її не підключено,
 * використовується {@link #SKIP} — наявні об'єкти не змінюються.
 */
@FunctionalInterface
public interface ConflictResolver {

    /** Пропускати конфліктні об'єкти (наявні файли не перезаписуються). */
    ConflictResolver SKIP = (source, existing) -> ConflictAction.SKIP;

    /**
     * @param source   об'єкт, що копіюється або переміщується
     * @param existing об'єкт, який уже є в каталозі призначення
     * @return дія; {@code null} означає скасування всієї операції
     */
    ConflictAction resolve(FileInfo source, FileInfo existing);
}
