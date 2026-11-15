package io.github.spellmaster.shell.common.protocol.message;

import io.github.spellmaster.shell.common.model.FileInfo;

import java.util.List;

/**
 * Чергова частина результатів пошуку (ФВ-11). Сервер надсилає результати частинами,
 * а про завершення пошуку повідомляє через {@link OperationResponse}.
 *
 * @param requestId номер запиту, яким запущено пошук
 * @param found     знайдені об'єкти
 */
public record SearchResponse(long requestId, List<FileInfo> found) implements ServerMessage {

    public SearchResponse {
        found = found == null ? List.of() : List.copyOf(found);
    }
}
