package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationType;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Параметри файлової операції, отримані з команди оболонки.
 *
 * @param type    тип операції
 * @param sources об'єкти, з якими працює операція (джерела копіювання, об'єкти для видалення,
 *                каталог, що створюється)
 * @param target  каталог призначення або {@code null}
 * @param newName нове ім'я для перейменування або {@code null}
 */
public record OperationRequest(OperationType type, List<Path> sources, Path target, String newName) {

    public OperationRequest {
        Objects.requireNonNull(type, "type");
        sources = List.copyOf(sources);
    }
}
