package io.github.spellmaster.shell.server.dao;

import io.github.spellmaster.shell.common.model.OperationType;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

/**
 * Умови відбору записів журналу (ФВ-14).
 *
 * @param from       з якого моменту (включно) або {@code null}
 * @param to         до якого моменту (не включно) або {@code null}
 * @param operations типи операцій; порожня множина — усі типи
 * @param limit      найбільша кількість записів (найновіші)
 */
public record LogFilter(Instant from, Instant to, Set<OperationType> operations, int limit) {

    /** Обмеження кількості записів за замовчуванням. */
    public static final int DEFAULT_LIMIT = 1_000;

    /** Найбільше записів за один запит: більший перелік може не вміститися в повідомлення протоколу. */
    public static final int MAX_LIMIT = 5_000;

    public LogFilter {
        operations = operations == null || operations.isEmpty()
                ? Set.of() : Set.copyOf(EnumSet.copyOf(operations));
        if (limit <= 0) {
            throw new IllegalArgumentException("limit <= 0");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Початок періоду пізніший за кінець");
        }
    }

    /** Останні записи без обмежень за часом і типом. */
    public static LogFilter latest() {
        return new LogFilter(null, null, Set.of(), DEFAULT_LIMIT);
    }
}
