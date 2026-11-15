package io.github.spellmaster.shell.common.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Запис журналу операцій.
 *
 * @param id        ідентифікатор у базі даних
 * @param time      час завершення операції
 * @param login     користувач, який виконав операцію
 * @param operation тип операції
 * @param source    шлях джерела; {@code null}, якщо операція його не має (створення каталогу)
 * @param target    шлях призначення; {@code null}, якщо операція його не має (видалення)
 * @param result    кінцевий стан операції
 * @param details   пояснення: кількість оброблених об'єктів, текст помилки тощо; може бути {@code null}
 */
public record LogEntry(long id, Instant time, String login, OperationType operation,
                       String source, String target, OperationState result, String details) {

    public LogEntry {
        Objects.requireNonNull(time, "time");
        Objects.requireNonNull(login, "login");
        Objects.requireNonNull(operation, "operation");
        Objects.requireNonNull(result, "result");
        if (!result.isFinished()) {
            throw new IllegalArgumentException("У журнал записується лише кінцевий стан, а не " + result);
        }
    }
}
