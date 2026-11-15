package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;

/**
 * Спільна частина копіювання й переміщення: перевірка джерел і каталогу призначення,
 * підрахунок обсягу, копіювання файлів і дерев каталогів із розв'язанням конфліктів імен.
 */
abstract class TransferOperation extends FileOperation {

    private static final int BUFFER = 1 << 20;

    protected final List<Path> sources;
    protected final Path target;

    TransferOperation(List<Path> sources, Path target, OperationContext context) {
        super(context);
        this.sources = sources;
        this.target = target;
    }

    @Override
    protected void validate() throws OperationException {
        if (sources.isEmpty()) {
            throw new OperationException(ErrorCode.INVALID_ARGUMENT, "Не вказано, що " + verb());
        }
        if (!Files.isDirectory(target)) {
            throw new OperationException(Files.exists(target) ? ErrorCode.INVALID_ARGUMENT : ErrorCode.NOT_FOUND,
                    "Каталог призначення «" + target + "» " + (Files.exists(target) ? "не є каталогом" : "не знайдено"));
        }
        for (Path s : sources) {
            if (!Files.exists(s, LinkOption.NOFOLLOW_LINKS)) {
                throw new OperationException(ErrorCode.NOT_FOUND, "«" + s + "» не знайдено");
            }
            if (s.getParent() == null) {
                throw new OperationException(ErrorCode.INVALID_ARGUMENT, "Не можна " + verb() + " весь диск " + s);
            }
            if (s.getParent().equals(target)) {
                throw new OperationException(ErrorCode.INVALID_ARGUMENT,
                        "«" + s.getFileName() + "» уже знаходиться в каталозі «" + target + "»");
            }
            if (Files.isDirectory(s) && target.startsWith(s)) {
                throw new OperationException(ErrorCode.INVALID_ARGUMENT,
                        "Не можна " + verb() + " каталог «" + s + "» у самого себе");
            }
        }
    }

    @Override
    protected List<Path> prepare() {
        long items = 0;
        long bytes = 0;
        for (Path s : sources) {
            long[] m = measure(s);
            items += m[0];
            bytes += m[1];
        }
        setTotals(items, bytes);
        return sources;
    }

    @Override
    protected String logSource() {
        return join(sources);
    }

    @Override
    protected String logTarget() {
        return target.toString();
    }

    /** Дієслово для повідомлень: «копіювати», «перемістити». */
    protected abstract String verb();

    /**
     * Копіює файл або дерево каталогу {@code source} у {@code dest} (повний шлях нового об'єкта).
     * Каталоги з однаковими іменами об'єднуються, конфлікти файлів розв'язуються через контекст.
     */
    protected final void copyTree(Path source, Path dest) {
        if (!Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
            copyFile(source, dest);
            return;
        }
        try {
            Files.walkFileTree(source, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (cancelled()) {
                        return FileVisitResult.TERMINATE;
                    }
                    Path d = dest.resolve(source.relativize(dir).toString());
                    try {
                        if (Files.isDirectory(d)) {
                            processed(dir, 0);  // однойменний каталог: об'єднання вмісту
                        } else if (Files.exists(d, LinkOption.NOFOLLOW_LINKS)) {
                            fail(dir, "У каталозі призначення вже є файл «" + d.getFileName() + "»");
                            return FileVisitResult.SKIP_SUBTREE;
                        } else {
                            Files.createDirectory(d);
                            processed(dir, 0);
                        }
                    } catch (IOException e) {
                        fail(dir, e);
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (cancelled()) {
                        return FileVisitResult.TERMINATE;
                    }
                    copyFile(file, dest.resolve(source.relativize(file).toString()));
                    return cancelled() ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    fail(file, e);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException e) {
                    try {
                        Path d = dest.resolve(source.relativize(dir).toString());
                        if (Files.isDirectory(d)) {
                            Files.setLastModifiedTime(d, Files.getLastModifiedTime(dir));
                        }
                    } catch (IOException ignored) {
                        // час зміни каталогу не є критичним
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            fail(source, e);
        }
    }

    /** Копіює один файл частинами по 1 МБ: хід виконання видно й усередині великого файлу, скасування — теж. */
    protected final void copyFile(Path source, Path dest) {
        long size;
        try {
            size = Files.size(source);
        } catch (IOException e) {
            fail(source, e);
            return;
        }
        Path to = dest;
        boolean replace = false;
        if (Files.exists(to, LinkOption.NOFOLLOW_LINKS)) {
            ConflictAction action = resolveConflict(source, to);
            if (action == null) {
                context.cancel();
                return;
            }
            switch (action) {
                case SKIP -> {
                    skipped(source, 1, size);
                    return;
                }
                case RENAME -> to = uniqueName(to);
                case REPLACE -> {
                    if (Files.isDirectory(to)) {
                        fail(source, "У каталозі призначення вже є каталог «" + to.getFileName() + "»");
                        return;
                    }
                    replace = true;
                }
            }
        }
        long done = 0;
        try (InputStream in = Files.newInputStream(source);
             OutputStream out = replace
                     ? Files.newOutputStream(to, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                     StandardOpenOption.WRITE)
                     : Files.newOutputStream(to, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            byte[] buffer = new byte[BUFFER];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
                done += n;
                if (cancelled()) {
                    break;
                }
                if (size > BUFFER) {
                    processedBytes(source, n);
                }
            }
        } catch (IOException e) {
            fail(source, e);
            deleteQuietly(to, replace);
            return;
        }
        if (cancelled() && done < size) {
            deleteQuietly(to, false);  // недокопійований файл не лишаємо
            return;
        }
        try {
            Files.setLastModifiedTime(to, Files.getLastModifiedTime(source));
        } catch (IOException ignored) {
            // вміст скопійовано; час зміни не є критичним
        }
        processed(source, size > BUFFER ? 0 : size);
    }

    private static void deleteQuietly(Path path, boolean keep) {
        if (keep) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // залишок недокопійованого файлу
        }
    }

    /** Перевіряє, чи джерело й каталог призначення на одному диску (тоді переміщення — просте перейменування). */
    protected static boolean sameStore(Path a, Path b) {
        try {
            return Files.getFileStore(a).equals(Files.getFileStore(b));
        } catch (IOException e) {
            return false;
        }
    }

    /** Варіант із застосуванням опції заміни (для переміщення файлу поверх наявного). */
    protected static StandardCopyOption[] replaceOptions(boolean replace) {
        return replace ? new StandardCopyOption[]{StandardCopyOption.REPLACE_EXISTING} : new StandardCopyOption[0];
    }
}
