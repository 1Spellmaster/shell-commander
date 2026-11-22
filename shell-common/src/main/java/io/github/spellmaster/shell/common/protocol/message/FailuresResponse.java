package io.github.spellmaster.shell.common.protocol.message;

import java.util.List;

/**
 * Частина переліку необроблених об'єктів, який не вміщується в одне повідомлення (сценарій 3).
 * Такі частини надходять перед {@link OperationResponse}, а останню частину містить він сам,
 * тож повний перелік — це всі частини поспіль і {@link OperationResponse#failures()}.
 *
 * @param requestId номер запиту, яким запущено операцію
 * @param failures  необроблені об'єкти
 */
public record FailuresResponse(long requestId, List<Failure> failures) implements ServerMessage {

    public FailuresResponse {
        failures = failures == null ? List.of() : List.copyOf(failures);
    }
}
