package io.github.spellmaster.shell.common.protocol.message;

/**
 * Повідомлення від клієнта до сервера (запит).
 * Клієнт присвоює кожному запиту унікальний у межах з'єднання номер {@link #id()};
 * сервер вказує цей номер у всіх повідомленнях, що стосуються запиту.
 */
public sealed interface ClientMessage extends Message
        permits LoginRequest, CommandRequest, CancelRequest, ConflictDecision, ContinueRequest {

    /** Номер запиту (додатне число). */
    long id();
}
