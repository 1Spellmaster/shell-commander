package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import io.github.spellmaster.shell.common.protocol.message.FailureResponse;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.server.dao.LogRecord;
import io.github.spellmaster.shell.server.fs.FsException;
import io.github.spellmaster.shell.server.fs.PathNames;
import io.github.spellmaster.shell.server.operation.state.OperationLifecycle;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.CopyOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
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
 * створення каталогу, пошук); послідовність кроків, облік оброблених об'єктів і помилок, хід виконання
 * й журнал реалізовано тут один раз. Помилка окремого об'єкта не перериває операцію: об'єкт
 * потрапляє до переліку необроблених, а операції з {@link #pausesOnFailure()} ще й чекають, доки
 * користувач вирішить, продовжувати чи скасувати (НФВ-02). Чи продовжувати, чи повідомляти про хід, що робити
 * з конфліктом імен і який результат, вирішує стан операції ({@link OperationLifecycle}, шаблон State).
 */
public abstract class FileOperation {

    private static final Logger LOG = Logger.getLogger(FileOperation.class.getName());
    /** Паузи перед повтором заміни, мс (разом близько третини секунди). */
    private static final int[] BUSY_RETRY_MS = {5, 10, 20, 40, 80, 160};

    protected final OperationContext context;
    private final List<Failure> failures = new ArrayList<>();
    private long processedItems;
    private long processedBytes;
    /** Байти файлу, який копіюється зараз: до підсумку потрапляють, лише коли файл записано повністю. */
    private long partialBytes;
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
        OperationLifecycle lifecycle = context.lifecycle();
        String problem = null;
        lifecycle.start();
        try {
            if (lifecycle.canContinue()) {  // інакше скасовано ще до початку
                progress(null, true);
                validate();
                List<Path> items = prepare();
                progress(null, true);
                for (Path item : items) {
                    if (!lifecycle.canContinue()) {
                        break;
                    }
                    process(item);
                }
                finish();
                progress(null, true);
            }
            lifecycle.complete(!failures.isEmpty());
        } catch (OperationException e) {
            lifecycle.fail();
            problem = e.getMessage();
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Збій файлової операції " + type(), e);
            lifecycle.fail();
            problem = ErrorCode.INTERNAL_ERROR.title();
        }
        OperationState state = lifecycle.state();
        String message = problem != null ? problem : summary(state);
        OperationResponse result = new OperationResponse(context.requestId(),
                type(), state, processedItems, failures, message);
        context.log(new LogRecord(context.clock().instant(), type(), logSource(),
                logTarget(), state, message));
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

    /**
     * «Гачок»: чи зупинятися на помилці об'єкта, щоб користувач вирішив, продовжувати чи скасувати.
     * За замовчуванням — ні: помилки лише потрапляють до переліку необроблених (сценарій 3).
     */
    protected boolean pausesOnFailure() {
        return false;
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
        processed(path, 1, bytes);
    }

    /** Оброблено одразу кілька об'єктів (каталог, перейменований разом із вмістом). */
    protected final void processed(Path path, long items, long bytes) {
        partialBytes = 0;
        processedItems += items;
        processedBytes += bytes;
        progress(path, false);
    }

    /** Об'єкт переглянуто, але не оброблено (обхід під час пошуку). */
    protected final void visited(Path path) {
        progress(path, false);
    }

    /** Частину файлу скопійовано (для великих файлів хід виконання показується всередині файлу). */
    protected final void copiedPart(Path path, long bytes) {
        partialBytes += bytes;
        progress(path, false);
    }

    /** Копіювання файлу перервано: його частина не вважається обробленою. */
    protected final void discardPart() {
        partialBytes = 0;
    }

    /** Об'єкт пропущено (конфлікт імен, вибрано «Пропустити»). */
    protected final void skipped(Path path, long items, long bytes) {
        skipped += items;
        skippedBytes += bytes;
        processedItems += items;
        processedBytes += bytes;
        progress(path, false);
    }

    /**
     * Об'єкт не вдалося обробити: запис до переліку з поясненням українською. Якщо операція зупиняється
     * на помилках, метод повертається після відповіді користувача, тому викликати його слід тоді,
     * коли файли закрито, а тимчасовий файл прибрано.
     */
    protected final void fail(Path path, IOException e) {
        fail(path, path, e);
    }

    /**
     * @param path необроблений об'єкт
     * @param at   де сталася помилка: у самому об'єкті чи в місці призначення
     */
    protected final void fail(Path path, Path at, IOException e) {
        fail(path, FsException.from(e, at).getMessage());
    }

    protected final void fail(Path path, String reason) {
        discardPart();
        Failure failure = new Failure(path.toString(), reason);
        failures.add(failure);
        if (pausesOnFailure()) {
            context.lifecycle().confirmContinue(new FailureResponse(context.requestId(), failure));
        }
    }

    /**
     * Об'єкт з іменем, яке Windows сприйняла б як інше ({@link PathNames}), не обробляється.
     *
     * @return {@code true}, якщо це такий об'єкт; його вже записано до необроблених
     */
    protected final boolean refusedAlias(Path path) {
        if (!PathNames.isAlias(path)) {
            return false;
        }
        fail(path, PathNames.explanation(path.getFileName().toString()));
        return true;
    }

    protected final boolean cancelled() {
        return !context.lifecycle().canContinue();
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
            context.lifecycle().report(new ProgressResponse(context.requestId(), current == null ? null : current.toString(),
                    processedItems, totalItems, processedBytes + partialBytes, totalBytes));
        }
    }

    /**
     * Місце запису об'єкта.
     *
     * @param path    повний шлях
     * @param replace користувач дозволив замінити наявний файл
     */
    protected record Destination(Path path, boolean replace) {
    }

    /**
     * Визначає, куди записати об'єкт, розв'язуючи конфлікт імен (ФВ-07, ФВ-08).
     *
     * @return місце запису або {@code null}, якщо записувати не треба: об'єкт пропущено,
     *         замінити його не можна або операцію скасовано
     */
    protected final Destination destination(Path source, Path dest, boolean sourceIsDirectory) {
        if (!Files.exists(dest, LinkOption.NOFOLLOW_LINKS)) {
            return new Destination(dest, false);
        }
        ConflictAction action = context.lifecycle().resolveConflict(
                new ConflictResponse(context.requestId(), info(source), info(dest)));
        if (action == null) {
            return null;  // поки операція чекала на відповідь, її скасували
        }
        return switch (action) {
            case SKIP -> {
                long[] m = measure(source);
                skipped(source, m[0], m[1]);
                yield null;
            }
            case RENAME -> new Destination(uniqueName(dest, sourceIsDirectory), false);
            case REPLACE -> replaceable(source, dest, sourceIsDirectory) ? new Destination(dest, true) : null;
        };
    }

    private boolean replaceable(Path source, Path dest, boolean sourceIsDirectory) {
        if (sourceIsDirectory || Files.isDirectory(dest) || Files.isDirectory(dest, LinkOption.NOFOLLOW_LINKS)) {
            fail(source, "«" + dest + "» не можна замінити: заміна можлива лише файлу файлом");
            return false;
        }
        try {
            // інший запис шляху (посилання, коротке ім'я) може вказувати на саме джерело
            if (sameFile(source, dest)) {
                fail(source, "Не можна замінити файл самим собою");
                return false;
            }
        } catch (NoSuchFileException e) {
            if (Files.exists(source, LinkOption.NOFOLLOW_LINKS)) {
                return true;  // файл, який мали замінити, вже прибрав хтось інший
            }
            fail(source, e);
            return false;
        } catch (AccessDeniedException e) {
            // система не повідомляє, якому з двох шляхів бракує прав
            fail(source, "Немає доступу до «" + source + "» або «" + dest + "»");
            return false;
        } catch (IOException e) {
            fail(source, e);
            return false;
        }
        return true;
    }

    private boolean sameFile(Path source, Path dest) throws IOException {
        for (int attempt = 0; ; attempt++) {
            try {
                return Files.isSameFile(source, dest);
            } catch (AccessDeniedException e) {
                if (!pauseBeforeRetry(attempt)) {
                    throw e;
                }
            }
        }
    }

    /**
     * Поки файл замінює інший клієнт, Windows на мить відмовляє в доступі до нього, тому дію повторюють.
     *
     * @param attempt скільки повторів уже було
     * @return {@code false}, якщо повторювати більше не треба
     */
    protected final boolean pauseBeforeRetry(int attempt) {
        if (attempt >= BUSY_RETRY_MS.length || cancelled()) {
            return false;
        }
        try {
            Thread.sleep(BUSY_RETRY_MS[attempt]);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * Кількість об'єктів і байтів у файлі або дереві каталогу. Недоступні частини пропускаються,
     * посилання на каталог рахується як один об'єкт, скасування перериває підрахунок.
     */
    protected long[] measure(Path path) {
        long[] total = new long[2];
        try {
            Files.walkFileTree(path, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    total[0]++;
                    if (cancelled()) {
                        return FileVisitResult.TERMINATE;
                    }
                    progress(dir, false);
                    return PathNames.isAlias(dir) || isLink(dir, attrs)
                            ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    total[0]++;
                    total[1] += attrs.size();
                    if (cancelled()) {
                        return FileVisitResult.TERMINATE;
                    }
                    progress(file, false);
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

    /**
     * Перевіряє, що об'єкт, з яким працює операція, існує. {@code Files.exists} відповідає «ні» й тоді,
     * коли об'єкт є, але його властивостей не прочитати (системний файл, немає доступу), — тож користувач
     * побачив би «не знайдено» замість справжньої причини. Тут причину пояснює сама система.
     *
     * @throws OperationException «не знайдено», якщо об'єкта справді немає, інакше — пояснення відмови
     */
    protected static void requireExists(Path path) throws OperationException {
        try {
            Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException e) {
            throw new OperationException(ErrorCode.NOT_FOUND, "«" + path + "» не знайдено");
        } catch (IOException e) {
            FsException explained = FsException.from(e, path);
            throw new OperationException(explained.code(), explained.getMessage());
        }
    }

    /**
     * Чи є об'єкт посиланням. {@code Files.walkFileTree} заходить у з'єднання каталогів Windows
     * (junction) як у звичайні каталоги, тому обхід має зупинятися на них сам: інакше видалення
     * каталогу з посиланням стерло б вміст того каталогу, на який воно вказує.
     */
    protected static boolean isLink(Path path, BasicFileAttributes attrs) {
        if (attrs.isSymbolicLink()) {
            return true;
        }
        if (!attrs.isDirectory() || !attrs.isOther() || path.getParent() == null) {
            return false;
        }
        try {
            // каталоги хмарних сховищ теж мають точку повторного аналізу, але нікуди не перенаправляють
            Path itself = path.getParent().toRealPath()
                    .resolve(path.toRealPath(LinkOption.NOFOLLOW_LINKS).getFileName());
            return !path.toRealPath().equals(itself);
        } catch (IOException e) {
            return true;  // ціль недоступна: безпечніше вважати посиланням
        }
    }

    /** Видаляє один об'єкт (посилання — без того, на що воно вказує); атрибут «лише для читання» знімається. */
    protected static void deleteOne(Path path) throws IOException {
        try {
            Files.delete(path);
        } catch (AccessDeniedException e) {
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

    /**
     * Параметри переміщення файлу на його місце. Заміна атомарна: звичайний {@code Files.move}
     * у Windows спершу видаляє наявний файл і лише потім переміщує, тож у разі збою він зник би.
     */
    protected static CopyOption[] replaceOptions(boolean replace) {
        return replace
                ? new CopyOption[]{StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE}
                : new CopyOption[0];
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
    protected static Path uniqueName(Path path, boolean directory) {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        boolean hasExt = dot > 0 && !directory;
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
