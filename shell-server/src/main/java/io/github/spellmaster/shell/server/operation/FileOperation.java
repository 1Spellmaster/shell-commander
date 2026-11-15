package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.server.dao.LogRecord;
import io.github.spellmaster.shell.server.fs.FsException;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Файлова операція — шаблон Template Method.
 *
 * <p>Метод {@link #execute()} визначає незмінний для всіх операцій алгоритм:
 * <ol>
 *   <li>{@link #validate()} — перевірка параметрів (наявність джерел, каталогу призначення тощо);</li>
 *   <li>{@link #prepare()} — підготовка: перелік об'єктів і підрахунок загального обсягу роботи;</li>
 *   <li>{@link #process(Path)} — обробка кожного об'єкта з повідомленнями про хід виконання;</li>
 *   <li>{@link #finish()} — завершальні дії;</li>
 *   <li>запис результату в журнал операцій і повідомлення клієнту.</li>
 * </ol>
 * Кроки 1–4 перевизначають підкласи (копіювання, переміщення, перейменування, видалення,
 * створення каталогу); послідовність кроків, облік оброблених об'єктів і помилок, перевірка
 * скасування, хід виконання й журнал реалізовано тут один раз. Помилка окремого об'єкта
 * не перериває операцію: об'єкт потрапляє до переліку необроблених (НФВ-02).
 */
public abstract class FileOperation {

    protected final OperationContext context;
    private final List<Failure> failures = new ArrayList<>();
    private long processedItems;
    private long processedBytes;
    private long skipped;
    private long skippedBytes;
    private long totalItems = -1;
    private long totalBytes = -1;
    private Instant lastProgress = Instant.EPOCH;

    protected FileOperation(OperationContext context) {
        this.context = context;
    }

    /** Шаблонний метод: виконує операцію за незмінним алгоритмом і повертає результат. */
    public final OperationResponse execute() {
        OperationState state;
        String message;
        try {
            validate();
            List<Path> items = prepare();
            progress(null, true);
            for (Path item : items) {
                if (context.isCancelled()) {
                    break;
                }
                process(item);
            }
            finish();
            state = context.isCancelled() ? OperationState.CANCELLED
                    : failures.isEmpty() ? OperationState.COMPLETED : OperationState.FAILED;
            message = summary(state);
        } catch (OperationException e) {
            state = OperationState.FAILED;
            message = e.getMessage();
        }
        OperationResponse result = new OperationResponse(context.requestId(), type(), state, processedItems,
                failures, message);
        context.log(new LogRecord(context.clock().instant(), type(), logSource(), logTarget(), state, message));
        return result;
    }

    // ------------------------------------------------------------------ кроки алгоритму

    /** Тип операції для журналу й результату. */
    protected abstract OperationType type();

    /** Крок 1: перевірка параметрів. */
    protected abstract void validate() throws OperationException;

    /** Крок 2: підготовка; повертає об'єкти верхнього рівня, які буде оброблено на кроці 3. */
    protected abstract List<Path> prepare() throws OperationException;

    /** Крок 3: обробка одного об'єкта (разом із вмістом, якщо це каталог). */
    protected abstract void process(Path item);

    /** Крок 4: завершальні дії; за замовчуванням нічого не роблять. */
    protected void finish() {
    }

    /** Підсумок для користувача. */
    protected abstract String summary(OperationState state);

    /** Джерело для журналу. */
    protected abstract String logSource();

    /** Призначення для журналу. */
    protected abstract String logTarget();

    // ------------------------------------------------------------------ спільні засоби для кроків

    /** Загальний обсяг роботи (для відсотка виконання). */
    protected final void setTotals(long items, long bytes) {
        this.totalItems = items;
        this.totalBytes = bytes;
    }

    /** Об'єкт оброблено. */
    protected final void processed(Path path, long bytes) {
        processedItems++;
        processedBytes += bytes;
        progress(path, false);
    }

    /** Частину файлу скопійовано (для великих файлів хід виконання показується всередині файлу). */
    protected final void processedBytes(Path path, long bytes) {
        processedBytes += bytes;
        progress(path, false);
    }

    /** Об'єкт пропущено (конфлікт імен, вибрано «Пропустити»). */
    protected final void skipped(Path path, long items, long bytes) {
        skipped += items;
        skippedBytes += bytes;
        processedItems += items;
        processedBytes += bytes;
        progress(path, false);
    }

    /** Об'єкт не вдалося обробити: запис до переліку з поясненням українською. */
    protected final void fail(Path path, IOException e) {
        failures.add(new Failure(path.toString(), FsException.from(e, path).getMessage()));
    }

    protected final void fail(Path path, String reason) {
        failures.add(new Failure(path.toString(), reason));
    }

    protected final boolean cancelled() {
        return context.isCancelled();
    }

    protected final long processedItems() {
        return processedItems;
    }

    protected final long processedBytes() {
        return processedBytes;
    }

    protected final long skippedItems() {
        return skipped;
    }

    /** Справді оброблені байти (без пропущених через конфлікт імен). */
    protected final long doneBytes() {
        return processedBytes - skippedBytes;
    }

    protected final boolean hasFailures() {
        return !failures.isEmpty();
    }

    /** Чи є серед необроблених об'єктів вкладені в каталог. */
    protected final boolean failedInside(Path dir) {
        String prefix = dir + java.io.File.separator;
        return failures.stream().anyMatch(f -> f.path().startsWith(prefix));
    }

    /** Повідомлення про хід виконання не частіше за заданий проміжок. */
    private void progress(Path current, boolean force) {
        Instant now = context.clock().instant();
        if (force || !now.isBefore(lastProgress.plus(context.progressInterval()))) {
            lastProgress = now;
            context.send(new ProgressResponse(context.requestId(), current == null ? null : current.toString(),
                    processedItems, totalItems, processedBytes, totalBytes));
        }
    }

    /** Розв'язує конфлікт імен через контекст. */
    protected final ConflictAction resolveConflict(Path source, Path existing) {
        return context.resolve(info(source), info(existing));
    }

    /**
     * Видаляє файл або каталог разом із вмістом. Файли «лише для читання» теж видаляються.
     * Недоступні об'єкти потрапляють до переліку необроблених, решта видаляється (НФВ-02).
     *
     * @param count враховувати видалені об'єкти як оброблені (для операції видалення)
     */
    protected final void deleteTree(Path root, boolean count) {
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (cancelled()) {
                        return FileVisitResult.TERMINATE;
                    }
                    try {
                        deleteOne(file);
                        if (count) {
                            processed(file, attrs.size());
                        }
                    } catch (IOException e) {
                        fail(file, e);
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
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
                        if (count) {
                            processed(dir, 0);
                        }
                    } catch (IOException ex) {
                        if (!failedInside(dir)) {  // каталог не порожній через уже названі об'єкти
                            fail(dir, ex);
                        }
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            fail(root, e);
        }
    }

    private static void deleteOne(Path path) throws IOException {
        try {
            Files.delete(path);
        } catch (java.nio.file.AccessDeniedException e) {
            // у Windows файл «лише для читання» не видаляється, доки не зняти цей атрибут
            if (path.getFileSystem().supportedFileAttributeViews().contains("dos")
                    && Boolean.TRUE.equals(Files.getAttribute(path, "dos:readonly", LinkOption.NOFOLLOW_LINKS))) {
                Files.setAttribute(path, "dos:readonly", false, LinkOption.NOFOLLOW_LINKS);
                Files.delete(path);
            } else {
                throw e;
            }
        }
    }

    // ------------------------------------------------------------------ допоміжні статичні методи

    /** Кількість об'єктів і байтів у файлі або дереві каталогу (недоступні частини пропускаються). */
    protected static long[] measure(Path path) {
        long[] total = new long[2];
        try {
            Files.walkFileTree(path, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    total[0]++;
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    total[0]++;
                    total[1] += attrs.size();
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    total[0]++;
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            // підрахунок орієнтовний
        }
        return total;
    }

    /** Відомості про об'єкт для повідомлення про конфлікт. */
    protected static FileInfo info(Path path) {
        try {
            BasicFileAttributes a = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return new FileInfo(path.getFileName().toString(), path.toString(), a.isDirectory(),
                    a.isDirectory() ? 0 : a.size(), a.lastModifiedTime().toInstant(), false);
        } catch (IOException e) {
            return new FileInfo(String.valueOf(path.getFileName()), path.toString(), false, 0, Instant.EPOCH, false);
        }
    }

    /** Вільне ім'я в тому самому каталозі: «звіт.txt» → «звіт (2).txt», «звіт (3).txt»… */
    protected static Path uniqueName(Path path) {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        boolean hasExt = dot > 0 && !Files.isDirectory(path);
        String base = hasExt ? name.substring(0, dot) : name;
        String ext = hasExt ? name.substring(dot) : "";
        for (int i = 2; ; i++) {
            Path candidate = path.resolveSibling(base + " (" + i + ")" + ext);
            if (!Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
                return candidate;
            }
        }
    }

    /** Шляхи через «; » для журналу (не довше 1000 символів). */
    protected static String join(List<Path> paths) {
        String s = paths.stream().map(Path::toString).collect(Collectors.joining("; "));
        return s.length() > 1000 ? s.substring(0, 997) + "…" : s;
    }

    /** «1 об’єкт», «3 об’єкти», «12 об’єктів». */
    protected static String objects(long n) {
        long d = n % 10;
        long dd = n % 100;
        String word = d == 1 && dd != 11 ? "об’єкт" : d >= 2 && d <= 4 && (dd < 12 || dd > 14) ? "об’єкти" : "об’єктів";
        return n + " " + word;
    }

    /** Розмір для людини: «512 Б», «3,4 МБ». */
    protected static String size(long bytes) {
        if (bytes < 1024) {
            return bytes + " Б";
        }
        String[] units = {"КБ", "МБ", "ГБ", "ТБ"};
        double v = bytes;
        int u = -1;
        while (v >= 1024 && u < units.length - 1) {
            v /= 1024;
            u++;
        }
        return String.format(java.util.Locale.forLanguageTag("uk"), "%.1f %s", v, units[u]);
    }

    /** Завершення підсумку: пропущені й необроблені об'єкти. */
    protected final String tail(OperationState state) {
        StringBuilder sb = new StringBuilder();
        if (skipped > 0) {
            sb.append("; пропущено ").append(objects(skipped)).append(" (уже існують)");
        }
        if (!failures.isEmpty()) {
            sb.append("; не вдалося обробити: ").append(failures.size());
        }
        if (state == OperationState.CANCELLED) {
            sb.append("; операцію скасовано");
        }
        return sb.toString();
    }
}
