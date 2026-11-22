package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.server.fs.FsException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.stream.Stream;

/**
 * Переміщення файлів і каталогів (ФВ-08). У межах одного диска об'єкт просто перейменовується
 * (миттєво, незалежно від розміру); між дисками — копіюється, а потім видаляється з джерела.
 */
public final class MoveOperation extends TransferOperation {

    public MoveOperation(List<Path> sources, Path target, OperationContext context) {
        super(sources, target, context);
    }

    @Override
    protected OperationType type() {
        return OperationType.MOVE;
    }

    @Override
    protected String verb() {
        return "перемістити";
    }

    @Override
    protected void process(Path source) {
        moveOne(source, target.resolve(source.getFileName().toString()));
    }

    /**
     * Переміщує один об'єкт. Однойменні каталоги об'єднуються поелементно, тому після скасування
     * кожен об'єкт є або в джерелі, або в призначенні, а не в обох місцях (ФВ-16).
     */
    private void moveOne(Path source, Path dest) {
        if (cancelled()) {
            return;
        }
        BasicFileAttributes attrs;
        try {
            attrs = Files.readAttributes(source, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException e) {
            fail(source, e);
            return;
        }
        boolean link = isLink(source, attrs);
        boolean tree = attrs.isDirectory() && !link;
        if (tree && Files.isDirectory(dest)) {
            moveContent(source, dest);
            return;
        }
        Destination to = destination(source, dest, attrs.isDirectory());
        if (to == null || cancelled()) {
            return;
        }
        if (sameStore(source.getParent(), to.path().getParent()) && renamed(source, to)) {
            return;
        }
        // інший диск: копія, а після неї — видалення джерела
        if (tree) {
            try {
                Files.createDirectory(to.path());
            } catch (IOException e) {
                fail(source, to.path(), e);
                return;
            }
            moveContent(source, to.path());
        } else if (link && Files.isDirectory(source)) {
            fail(source, LINK_NOT_COPIED);
        } else {
            long copied = copyContent(source, to);
            if (copied < 0) {
                return;
            }
            try {
                deleteOne(source);
                processed(source, copied);
            } catch (IOException e) {
                fail(source, "Скопійовано, але не видалено з джерела: " + FsException.from(e, source).getMessage());
            }
        }
    }

    /** @return {@code false}, якщо перейменувати не можна і треба копіювати */
    private boolean renamed(Path source, Destination to) {
        long[] m = measure(source);
        if (cancelled()) {
            return true;
        }
        try {
            Files.move(source, to.path(), replaceOptions(to.replace()));
            processed(source, m[0], m[1]);
        } catch (AtomicMoveNotSupportedException e) {
            return false;
        } catch (AccessDeniedException e) {
            // система не повідомляє, якому з двох шляхів бракує прав
            fail(source, "Немає доступу до «" + source + "» або «" + to.path() + "»");
        } catch (FileAlreadyExistsException e) {
            fail(source, to.path(), e);
        } catch (IOException e) {
            fail(source, e);
        }
        return true;
    }

    /** Переміщує вміст каталогу в наявний каталог і прибирає джерело, якщо воно спорожніло. */
    private void moveContent(Path source, Path dest) {
        FileTime time;
        List<Path> children;
        try {
            if (within(dest, source)) {
                fail(source, intoItself(source));  // до відкриття каталогу: пауза не має його тримати
                return;
            }
        } catch (IOException e) {
            fail(source, e);
            return;
        }
        try (Stream<Path> entries = Files.list(source)) {
            time = Files.getLastModifiedTime(source);  // після вилучення вмісту час джерела зміниться
            children = entries.toList();
        } catch (IOException e) {
            fail(source, e);
            return;
        } catch (UncheckedIOException e) {
            fail(source, e.getCause());
            return;
        }
        processed(source, 0);
        for (Path child : children) {
            if (cancelled()) {
                return;
            }
            moveOne(child, dest.resolve(child.getFileName().toString()));
        }
        if (cancelled()) {
            return;
        }
        try {
            Files.setLastModifiedTime(dest, time);
        } catch (IOException ignored) {
            // час зміни каталогу не є критичним
        }
        try {
            deleteOne(source);
        } catch (DirectoryNotEmptyException ignored) {
            // у джерелі лишилися пропущені або необроблені об'єкти
        } catch (IOException e) {
            fail(source, e);
        }
    }

    @Override
    protected String summary(OperationState state) {
        return "Переміщено " + objects(processedItems() - skippedItems()) + " (" + size(doneBytes()) + ")"
                + " у «" + target + "»" + tail(state);
    }
}
