package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;

/**
 * Видалення файлів і каталогів разом із вмістом (ФВ-09). Підтвердження запитує клієнт;
 * об'єкти, які видалити не вдалося (файл зайнятий, немає доступу), пропускаються,
 * а після завершення наводиться їхній перелік (сценарій 3 підрозділу 1.4).
 */
public final class DeleteOperation extends FileOperation {

    private final List<Path> paths;

    public DeleteOperation(List<Path> paths, OperationContext context) {
        super(context);
        this.paths = paths;
    }

    @Override
    protected OperationType type() {
        return OperationType.DELETE;
    }

    @Override
    protected void validate() throws OperationException {
        if (paths.isEmpty()) {
            throw new OperationException(ErrorCode.INVALID_ARGUMENT, "Не вказано, що видалити");
        }
        for (Path p : paths) {
            if (p.getParent() == null) {
                throw new OperationException(ErrorCode.INVALID_ARGUMENT, "Не можна видалити весь диск " + p);
            }
            if (!Files.exists(p, LinkOption.NOFOLLOW_LINKS)) {
                throw new OperationException(ErrorCode.NOT_FOUND, "«" + p + "» не знайдено");
            }
        }
    }

    @Override
    protected List<Path> prepare() {
        long items = 0;
        long bytes = 0;
        for (Path p : paths) {
            long[] m = measure(p);
            items += m[0];
            bytes += m[1];
        }
        setTotals(items, bytes);
        return paths;
    }

    @Override
    protected void process(Path item) {
        deleteTree(item, true);
    }

    @Override
    protected String summary(OperationState state) {
        return "Видалено " + objects(processedItems()) + " (" + size(processedBytes()) + ")" + tail(state);
    }

    @Override
    protected String logSource() {
        return join(paths);
    }

    @Override
    protected String logTarget() {
        return null;
    }
}
