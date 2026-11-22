package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.server.fs.FsException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.UUID;

/**
 * Спільна частина копіювання й переміщення: перевірка джерел і каталогу призначення,
 * підрахунок обсягу, копіювання файлів і дерев каталогів із розв'язанням конфліктів імен.
 * Після помилки об'єкта обидві операції чекають на рішення користувача: продовжити чи скасувати
 * (сценарій 2 підрозділу 1.4).
 */
abstract class TransferOperation extends FileOperation {

    private static final int BUFFER = 1 << 20;
    private static final String TEMP_PREFIX = "~shell-";
    private static final String TEMP_SUFFIX = ".part";

    /** Значення {@link #copyContent}: місце призначення встиг зайняти хтось інший. */
    protected static final long TAKEN = -2;
    /** Скільки разів поспіль місце призначення можуть зайняти інші, перш ніж це стане помилкою. */
    protected static final int MAX_ATTEMPTS = 20;
    /** Паузи між спробами заміни, мс (разом близько третини секунди). */
    private static final int[] REPLACE_RETRY_MS = {5, 10, 20, 40, 80, 160};

    /** Посилання на каталог не копіюється: його вміст належить іншому каталогу, а обхід міг би зациклитися. */
    protected static final String LINK_NOT_COPIED = "Посилання на каталог не копіюється";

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
            try {
                if (Files.isSameFile(s.getParent(), target)) {
                    throw new OperationException(ErrorCode.INVALID_ARGUMENT,
                            "«" + s.getFileName() + "» уже знаходиться в каталозі «" + target + "»");
                }
                if (Files.isDirectory(s) && (target.startsWith(s) || within(target, s))) {
                    throw new OperationException(ErrorCode.INVALID_ARGUMENT, intoItself(s));
                }
            } catch (IOException e) {
                FsException explained = FsException.from(e, s);
                throw new OperationException(explained.code(), explained.getMessage());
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
    protected final boolean pausesOnFailure() {
        return true;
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
     * Каталоги з однаковими іменами об'єднуються, решта збігів імен — конфлікти.
     */
    protected final void copyTree(Path source, Path dest) {
        if (refusedAlias(source)) {
            return;
        }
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
                    if (refusedAlias(dir)) {
                        return cancelled() ? FileVisitResult.TERMINATE : FileVisitResult.SKIP_SUBTREE;
                    }
                    if (isLink(dir, attrs)) {
                        fail(dir, LINK_NOT_COPIED);
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    Path d = dest.resolve(source.relativize(dir).toString());
                    try {
                        if (Files.isDirectory(d)) {
                            if (within(d, source)) {
                                fail(dir, intoItself(dir));
                                return FileVisitResult.SKIP_SUBTREE;
                            }
                            processed(dir, 0);  // однойменний каталог: об'єднання вмісту
                        } else if (Files.exists(d, LinkOption.NOFOLLOW_LINKS)) {
                            Destination to = destination(dir, d, true);
                            if (to != null) {
                                copyTree(dir, to.path());  // каталог дістав інше ім'я
                            }
                            return cancelled() ? FileVisitResult.TERMINATE : FileVisitResult.SKIP_SUBTREE;
                        } else {
                            createOrJoin(d);
                            processed(dir, 0);
                        }
                    } catch (IOException e) {
                        fail(dir, d, e);
                        return cancelled() ? FileVisitResult.TERMINATE : FileVisitResult.SKIP_SUBTREE;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (cancelled()) {
                        return FileVisitResult.TERMINATE;
                    }
                    if (!refusedAlias(file)) {
                        copyFile(file, dest.resolve(source.relativize(file).toString()));
                    }
                    return cancelled() ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    if (cancelled()) {
                        return FileVisitResult.TERMINATE;
                    }
                    if (!refusedAlias(file)) {
                        fail(file, e);
                    }
                    return cancelled() ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException e) {
                    if (e != null && !cancelled()) {
                        fail(dir, e);
                    }
                    if (cancelled()) {
                        return FileVisitResult.TERMINATE;
                    }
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

    /**
     * Створює каталог призначення. Якщо його тим часом створив інший клієнт, вміст об'єднується,
     * як з каталогом, що вже був: інакше все піддерево лишилося б нескопійованим.
     */
    protected static void createOrJoin(Path dir) throws IOException {
        try {
            Files.createDirectory(dir);
        } catch (FileAlreadyExistsException e) {
            if (!Files.isDirectory(dir)) {
                throw e;
            }
        }
    }

    /** Ім'я, яке зайняв інший клієнт, поки файл копіювався, — звичайний конфлікт імен: про нього запитують. */
    private void copyFile(Path source, Path dest) {
        for (int attempt = 0; attempt < MAX_ATTEMPTS && !cancelled(); attempt++) {
            Destination to = destination(source, dest, false);
            if (to == null) {
                return;
            }
            long copied = copyContent(source, to);
            if (copied != TAKEN) {
                if (copied >= 0) {
                    processed(source, copied);
                }
                return;
            }
        }
        if (!cancelled()) {
            fail(source, takenMeanwhile(dest));
        }
    }

    /** Пояснення, якщо місце призначення раз по раз займають інші. */
    protected static String takenMeanwhile(Path dest) {
        return "«" + dest + "» щоразу з’являється, поки файл копіюється; його не замінено";
    }

    /**
     * Копіює вміст файлу частинами по 1 МБ у тимчасовий файл поруч із призначенням і лише потім
     * дає йому остаточне ім'я. Тому після скасування чи помилки не лишається обрізаного файлу,
     * а файл, який мали замінити, лишається цілим.
     *
     * @return скопійовані байти; {@link #TAKEN}, якщо місце призначення тим часом зайняли (нічого не записано);
     *         -1, якщо файл не записано через скасування чи помилку
     */
    protected final long copyContent(Path source, Destination to) {
        Path temp = to.path().resolveSibling(TEMP_PREFIX + UUID.randomUUID() + TEMP_SUFFIX);
        boolean written = false;
        Path at = source;  // де може статися помилка: користувач має побачити, чого саме бракує
        String problem;
        try {
            long size = Files.size(source);
            long done = 0;
            try (InputStream in = Files.newInputStream(source)) {
                at = to.path();
                try (OutputStream out = Files.newOutputStream(temp, StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE)) {
                    byte[] buffer = new byte[BUFFER];
                    while (true) {
                        at = source;
                        int n = in.read(buffer);
                        at = to.path();
                        if (n <= 0) {
                            break;
                        }
                        out.write(buffer, 0, n);
                        done += n;
                        copiedPart(source, n);
                        if (cancelled() && done < size) {
                            discardPart();
                            return -1;
                        }
                    }
                }
            }
            try {
                Files.setLastModifiedTime(temp, Files.getLastModifiedTime(source));
            } catch (IOException ignored) {
                // вміст скопійовано; час зміни не є критичним
            }
            putInPlace(temp, to);
            written = true;
            return done;
        } catch (FileAlreadyExistsException e) {
            discardPart();
            return TAKEN;
        } catch (IOException e) {
            problem = FsException.from(e, at).getMessage();
        } finally {
            if (!written) {
                deleteQuietly(temp);
            }
        }
        fail(source, problem);  // після прибирання: пауза не має тримати файли й місце на диску
        return -1;
    }

    /**
     * Дає об'єкту остаточне місце. Поки той самий файл замінює інший клієнт, Windows на мить відмовляє
     * в доступі, тому заміну повторюють; файл «лише для читання» — відмова справжня, і її не повторюють.
     */
    protected final void putInPlace(Path from, Destination to) throws IOException {
        for (int attempt = 0; ; attempt++) {
            try {
                Files.move(from, to.path(), replaceOptions(to.replace()));
                return;
            } catch (AccessDeniedException e) {
                if (!to.replace() || attempt == REPLACE_RETRY_MS.length || cancelled() || readOnly(to.path())) {
                    throw e;
                }
                try {
                    Thread.sleep(REPLACE_RETRY_MS[attempt]);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    private static boolean readOnly(Path path) {
        try {
            return path.getFileSystem().supportedFileAttributeViews().contains("dos")
                    && Boolean.TRUE.equals(Files.getAttribute(path, "dos:readonly"));
        } catch (IOException e) {
            return false;  // саме зараз його замінюють
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // залишок недокопійованого файлу
        }
    }

    /** Чи лежить {@code path} у {@code root} або збігається з ним (з урахуванням посилань). */
    protected static boolean within(Path path, Path root) throws IOException {
        return path.toRealPath().startsWith(root.toRealPath());
    }

    /** Пояснення для каталогу, який довелося б записати всередину нього самого. */
    protected final String intoItself(Path dir) {
        return "Не можна " + verb() + " каталог «" + dir + "» у самого себе";
    }

    /** Перевіряє, чи джерело й каталог призначення на одному диску (тоді переміщення — просте перейменування). */
    protected static boolean sameStore(Path a, Path b) {
        try {
            return Files.getFileStore(a).equals(Files.getFileStore(b));
        } catch (IOException e) {
            return false;
        }
    }
}
