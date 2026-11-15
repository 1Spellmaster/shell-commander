package io.github.spellmaster.shell.server.dao;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;

import java.time.Instant;
import java.util.Objects;

/**
 * Дані для нового запису журналу операцій.
 *
 * @param time      час завершення операції
 * @param operation тип операції
 * @param source    шлях джерела або {@code null}
 * @param target    шлях призначення або {@code null}
 * @param result    кінцевий стан операції
 * @param details   пояснення або {@code null}
 */
public record LogRecord(Instant time, OperationType operation, String source, String target,
                        OperationState result, String details) {

    public LogRecord {
        Objects.requireNonNull(time, "time");
        Objects.requireNonNull(operation, "operation");
        Objects.requireNonNull(result, "result");
        if (!result.isFinished()) {
            throw new IllegalArgumentException("У журнал записується лише кінцевий стан, а не " + result);
        }
    }
}
