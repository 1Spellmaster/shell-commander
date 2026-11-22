package io.github.spellmaster.shell.common.protocol.message;

import java.util.Objects;

/**
 * Під час копіювання чи переміщення об'єкт не вдалося обробити, наприклад бракує прав або місця
 * (сценарій 2, НФВ-02). Операція чекає: {@link ContinueRequest} — продовжити з наступного об'єкта,
 * {@link CancelRequest} — скасувати.
 *
 * @param requestId номер запиту, яким запущено операцію
 * @param failure   об'єкт і причина
 */
public record FailureResponse(long requestId, Failure failure) implements ServerMessage {

    public FailureResponse {
        Objects.requireNonNull(failure, "failure");
    }
}
