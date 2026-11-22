package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.model.SearchCriteria;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Параметри файлової операції, отримані з команди оболонки.
 *
 * @param type     тип операції
 * @param sources  об'єкти, з якими працює операція (джерела копіювання, об'єкти для видалення,
 *                 каталог, що створюється); для пошуку — порожній перелік
 * @param target   каталог призначення або {@code null}
 * @param newName  нове ім'я для перейменування або {@code null}
 * @param criteria критерії пошуку або {@code null}; зберігається їхня копія (шаблон Prototype),
 *                 бо операція виконується в іншому потоці, а критерії можна змінювати
 */
public record OperationRequest(OperationType type, List<Path> sources, Path target, String newName,
                               SearchCriteria criteria) {

    public OperationRequest {
        Objects.requireNonNull(type, "type");
        sources = List.copyOf(sources);
        criteria = criteria == null ? null : criteria.copy();
    }

    /** Параметри операції над об'єктами. */
    public OperationRequest(OperationType type, List<Path> sources, Path target, String newName) {
        this(type, sources, target, newName, null);
    }

    /** Параметри пошуку. */
    public static OperationRequest search(SearchCriteria criteria) {
        return new OperationRequest(OperationType.FIND, List.of(), null, null,
                Objects.requireNonNull(criteria, "criteria"));
    }
}
