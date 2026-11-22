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
        moveOne(source, dest, 1);
    }

    /** @param attempt котра це спроба: ім'я призначення може зайняти інший клієнт */
    private void moveOne(Path source, Path dest, int attempt) {
        if (cancelled() || refusedAlias(source)) {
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
        // спершу «чи зайнято», потім «чи каталог»: каталог, який інший клієнт створює зараз, — не конфлікт
        boolean taken = Files.exists(dest, LinkOption.NOFOLLOW_LINKS);
        if (tree && Files.isDirectory(dest)) {
            moveContent(source, dest);
            return;
        }
        Destination to = taken ? destination(source, dest, attrs.isDirectory()) : new Destination(dest, false);
        if (to == null || cancelled()) {
            return;
        }
        if (sameStore(source.getParent(), to.path().getParent()) && renamed(source, dest, to, attempt)) {
            return;
        }
        // інший диск: копія, а після неї — видалення джерела
        if (tree) {
            try {
                createOrJoin(to.path());
            } catch (IOException e) {
                fail(source, to.path(), e);
                return;
            }
            moveContent(source, to.path());
        } else if (link && Files.isDirectory(source)) {
            fail(source, LINK_NOT_COPIED);
        } else {
            copyThenDelete(source, dest, to, attempt);
        }
    }

    /**
     * Джерело видаляється, лише якщо воно те саме, що копіювалося: копіювання на інший диск триває довго,
     * і за цей час інший клієнт чи програма могли записати в нього нове.
     */
    private void copyThenDelete(Path source, Path dest, Destination to, int attempt) {
        BasicFileAttributes before;
        try {
            before = Files.readAttributes(source, BasicFileAttributes.class);
        } catch (IOException e) {
            fail(source, e);
            return;
        }
        long copied = copyContent(source, to);
        if (copied == TAKEN) {
            retry(source, dest, attempt);
            return;
        }
        if (copied < 0) {
            return;
        }
        String problem;
        try {
            BasicFileAttributes after = Files.readAttributes(source, BasicFileAttributes.class);
            if (unchanged(before, after)) {
                deleteOne(source);
                processed(source, copied);
                return;
            }
            problem = "файл змінився під час переміщення, тож копія може бути застарілою";
        } catch (IOException e) {
            problem = FsException.from(e, source).getMessage();
        }
        fail(source, "Скопійовано, але не видалено з джерела: " + problem);
    }

    private static boolean unchanged(BasicFileAttributes before, BasicFileAttributes after) {
        return before.size() == after.size()
                && before.lastModifiedTime().equals(after.lastModifiedTime())
                && before.creationTime().equals(after.creationTime());  // файл замінено іншим
    }

    /** @return {@code false}, якщо перейменувати не можна і треба копіювати */
    private boolean renamed(Path source, Path dest, Destination to, int attempt) {
        long[] m = measure(source);
        if (cancelled()) {
            return true;
        }
        try {
            putInPlace(source, to);
            processed(source, m[0], m[1]);
        } catch (AtomicMoveNotSupportedException e) {
            return false;
        } catch (AccessDeniedException e) {
            // система не повідомляє, якому з двох шляхів бракує прав
            fail(source, "Немає доступу до «" + source + "» або «" + to.path() + "»");
        } catch (FileAlreadyExistsException e) {
            retry(source, dest, attempt);
        } catch (IOException e) {
            fail(source, e);
        }
        return true;
    }

    /** Місце призначення встиг зайняти інший: тепер це конфлікт імен або каталог, з яким треба об'єднати. */
    private void retry(Path source, Path dest, int attempt) {
        if (attempt < MAX_ATTEMPTS) {
            moveOne(source, dest, attempt + 1);
        } else {
            fail(source, takenMeanwhile(dest));
        }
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
