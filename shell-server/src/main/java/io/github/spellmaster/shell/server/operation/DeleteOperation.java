package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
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

    /**
     * Видаляє файл або каталог разом із вмістом. Посилання видаляється саме, без вмісту цілі.
     * Недоступні об'єкти потрапляють до переліку необроблених, решта видаляється (НФВ-02).
     */
    @Override
    protected void process(Path item) {
        try {
            Files.walkFileTree(item, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (cancelled()) {
                        return FileVisitResult.TERMINATE;
                    }
                    if (refusedAlias(dir)) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    if (isLink(dir, attrs)) {
                        delete(dir, 0);
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (cancelled()) {
                        return FileVisitResult.TERMINATE;
                    }
                    if (!refusedAlias(file)) {
                        delete(file, attrs.size());
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    if (cancelled()) {
                        return FileVisitResult.TERMINATE;
                    }
                    if (refusedAlias(file)) {
                        return FileVisitResult.CONTINUE;
                    }
                    try {
                        // посилання на зниклий або недоступний каталог: його вміст не відкрити, а саме воно видаляється
                        if (isLink(file, Files.readAttributes(file, BasicFileAttributes.class,
                                LinkOption.NOFOLLOW_LINKS))) {
                            delete(file, 0);
                            return FileVisitResult.CONTINUE;
                        }
                    } catch (IOException ignored) {
                        // атрибути недоступні — повідомляється початкова помилка
                    }
                    fail(file, e);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException e) {
                    if (cancelled()) {
                        return FileVisitResult.TERMINATE;
                    }
                    try {
                        deleteOne(dir);
                        processed(dir, 0);
                    } catch (IOException ex) {
                        if (!failedInside(dir)) {  // каталог не порожній через уже названі об'єкти
                            fail(dir, ex);
                        }
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            fail(item, e);
        }
    }

    private void delete(Path path, long bytes) {
        try {
            deleteOne(path);
            processed(path, bytes);
        } catch (IOException e) {
            fail(path, e);
        }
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
