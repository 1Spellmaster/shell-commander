package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.NameMask;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.model.SearchCriteria;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.SearchResponse;
import io.github.spellmaster.shell.server.fs.DirectoryCreator;
import io.github.spellmaster.shell.server.fs.DirectoryObject;
import io.github.spellmaster.shell.server.fs.FileCreator;
import io.github.spellmaster.shell.server.fs.FileObject;
import io.github.spellmaster.shell.server.fs.FsException;
import io.github.spellmaster.shell.server.fs.FsObject;
import io.github.spellmaster.shell.server.fs.FsObjectCreator;
import io.github.spellmaster.shell.server.fs.PathNames;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Пошук файлів і каталогів (ФВ-11): обходить дерево каталогу й частинами надсилає клієнту об'єкти,
 * що відповідають критеріям (сценарій 4).
 *
 * <ul>
 *   <li>недоступні каталоги пропускаються: пошук через них не зупиняється й помилкою не вважається,
 *       у підсумку наводиться їхня кількість;</li>
 *   <li>посилання на каталог потрапляє до результатів, але обхід у нього не заходить, тож не зациклюється;
 *       якщо посиланням є сам каталог пошуку, шукають у його вмісті;</li>
 *   <li>у разі скасування клієнт отримує все, що знайдено до цього (ФВ-16).</li>
 * </ul>
 * Загальний обсяг роботи наперед невідомий, тому хід виконання повідомляє кількість знайденого
 * й каталог, що переглядається, а «усього» дорівнює -1.
 */
public final class SearchOperation extends FileOperation {

    /** Найбільше об'єктів в одному повідомленні з результатами. */
    static final int PART_SIZE = 100;

    private final SearchCriteria criteria;
    private final Path start;
    private final FsObjectCreator fileCreator = new FileCreator();
    private final FsObjectCreator directoryCreator = new DirectoryCreator();
    private final List<FileInfo> part = new ArrayList<>();
    private Instant partSent = Instant.EPOCH;
    private NameMask mask;
    private ZoneId zone;
    /** Звідки починається обхід: каталог пошуку або ціль, якщо він є символічним посиланням. */
    private Path root;
    private long unreadable;

    /** @param criteria критерії з повним шляхом каталогу пошуку */
    public SearchOperation(SearchCriteria criteria, OperationContext context) {
        super(context);
        this.criteria = criteria;
        this.start = Path.of(criteria.getStartDirectory());
    }

    @Override
    protected OperationType type() {
        return OperationType.FIND;
    }

    @Override
    protected void validate() throws OperationException {
        try {
            criteria.validate();
        } catch (IllegalArgumentException e) {
            throw new OperationException(ErrorCode.INVALID_ARGUMENT, e.getMessage());
        }
        mask = NameMask.of(criteria.getMask());
        zone = context.clock().getZone();
        try (DirectoryStream<Path> ignored = Files.newDirectoryStream(start)) {
            // каталог відкрився — шукати можна; обхід у символічне посилання сам не заходить
            root = Files.isSymbolicLink(start) ? start.toRealPath() : start;
        } catch (IOException e) {
            FsException explained = FsException.from(e, start);
            throw new OperationException(explained.code(), explained.getMessage());
        }
    }

    @Override
    protected List<Path> prepare() {
        return List.of(root);
    }

    @Override
    protected void process(Path item) {
        Set<FileVisitOption> withoutFollowingLinks = EnumSet.noneOf(FileVisitOption.class);
        int depth = criteria.isRecursive() ? Integer.MAX_VALUE : 1;
        try {
            Files.walkFileTree(item, withoutFollowingLinks, depth, new Walker());
        } catch (IOException e) {
            fail(start, e);
        } finally {
            sendPart();  // зокрема після скасування: знайдене зберігається
        }
    }

    private final class Walker extends SimpleFileVisitor<Path> {

        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            if (cancelled()) {
                return FileVisitResult.TERMINATE;
            }
            if (dir.equals(root)) {
                return FileVisitResult.CONTINUE;  // сам каталог пошуку до результатів не входить
            }
            examine(dir, attrs);
            if (PathNames.isAlias(dir)) {
                unreadable++;  // звичайний шлях до нього веде в сусідній каталог
                return FileVisitResult.SKIP_SUBTREE;
            }
            return isLink(dir, attrs) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
        }

        /** Файли, символічні посилання, а за пошуку без підкаталогів — і підкаталоги. */
        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
            if (cancelled()) {
                return FileVisitResult.TERMINATE;
            }
            examine(file, attrs);
            return FileVisitResult.CONTINUE;
        }

        /** Каталог не відкрився; сам він може відповідати критеріям, тому все одно перевіряється. */
        @Override
        public FileVisitResult visitFileFailed(Path file, IOException e) {
            if (cancelled()) {
                return FileVisitResult.TERMINATE;
            }
            if (file.equals(root)) {
                fail(start, e);
                return FileVisitResult.CONTINUE;
            }
            try {
                BasicFileAttributes attrs =
                        Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                examine(file, attrs);
                if (isLink(file, attrs)) {
                    return FileVisitResult.CONTINUE;  // у посилання однаково не заходимо
                }
            } catch (IOException ignored) {
                // властивості теж недоступні
            }
            unreadable++;
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path dir, IOException e) {
            if (e != null) {  // перелік каталогу обірвався
                if (dir.equals(root)) {
                    fail(start, e);
                } else {
                    unreadable++;
                }
            }
            return cancelled() ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
        }
    }

    private void examine(Path path, BasicFileAttributes attrs) {
        // шляхи показуються через каталог, який назвав користувач, а не через ціль посилання
        Path shown = root.equals(start) ? path : start.resolve(root.relativize(path));
        visited(shown);
        if (mask.matches(path.getFileName().toString())) {
            try {
                FileInfo info = describe(path, shown, attrs);
                if (criteria.matches(info, zone)) {
                    part.add(info);
                    processed(shown, 0);
                }
            } catch (IOException e) {
                fail(shown, e);
            }
        }
        if (!part.isEmpty() && (part.size() >= PART_SIZE
                || !context.clock().instant().isBefore(partSent.plus(context.progressInterval())))) {
            sendPart();
        }
    }

    /** Відомості про об'єкт; для символічного посилання — про його ціль, як у переліку каталогу. */
    private FileInfo describe(Path path, Path shown, BasicFileAttributes attrs) throws IOException {
        BasicFileAttributes actual = attrs;
        if (attrs.isSymbolicLink()) {
            try {
                actual = Files.readAttributes(path, BasicFileAttributes.class);
            } catch (IOException ignored) {
                // ціль недоступна — відомості про саме посилання
            }
        }
        FsObject object = (actual.isDirectory() ? directoryCreator : fileCreator).create(shown, actual);
        return object instanceof FileObject file ? file.toInfo() : ((DirectoryObject) object).toInfo();
    }

    private void sendPart() {
        if (part.isEmpty()) {
            return;
        }
        context.send(new SearchResponse(context.requestId(), part));
        part.clear();
        partSent = context.clock().instant();
    }

    @Override
    protected String summary(OperationState state) {
        return "За маскою «" + criteria.getMask() + "» знайдено " + objects(processedItems())
                + (unreadable > 0 ? "; недоступних каталогів пропущено: " + unreadable : "") + tail(state);
    }

    @Override
    protected String logSource() {
        return start.toString();
    }

    @Override
    protected String logTarget() {
        return null;
    }
}
