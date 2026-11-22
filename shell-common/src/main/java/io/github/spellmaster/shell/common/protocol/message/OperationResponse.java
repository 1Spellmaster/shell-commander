package io.github.spellmaster.shell.common.protocol.message;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;

import java.util.List;
import java.util.Objects;

/**
 * Результат файлової операції або пошуку — останнє повідомлення щодо запиту.
 *
 * @param requestId номер запиту, яким запущено операцію
 * @param operation тип операції
 * @param state     кінцевий стан: завершена, завершена з помилкою або скасована
 * @param processed кількість оброблених (для пошуку — знайдених) об'єктів
 * @param failures  об'єкти, які не вдалося обробити; якщо перелік довгий — лише його остання частина
 *                  (попередні надходять раніше в {@link FailuresResponse})
 * @param message   підсумок для користувача; може бути {@code null}
 */
public record OperationResponse(long requestId, OperationType operation, OperationState state, long processed,
                                List<Failure> failures, String message) implements ServerMessage {

    public OperationResponse {
        Objects.requireNonNull(operation, "operation");
        Objects.requireNonNull(state, "state");
        if (!state.isFinished()) {
            throw new IllegalArgumentException("Результат операції має кінцевий стан, а не " + state);
        }
        failures = failures == null ? List.of() : List.copyOf(failures);
    }
}
