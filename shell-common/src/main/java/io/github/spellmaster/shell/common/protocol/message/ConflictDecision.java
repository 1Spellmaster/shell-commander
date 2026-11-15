package io.github.spellmaster.shell.common.protocol.message;

import java.util.Objects;

/**
 * Відповідь користувача на конфлікт імен ({@link ConflictResponse}).
 *
 * @param id         номер цього запиту
 * @param targetId   номер запиту, яким було запущено операцію
 * @param action     обрана дія
 * @param applyToAll застосувати ту саму дію до всіх наступних конфліктів цієї операції
 */
public record ConflictDecision(long id, long targetId, ConflictAction action, boolean applyToAll)
        implements ClientMessage {

    public ConflictDecision {
        Objects.requireNonNull(action, "action");
    }
}
