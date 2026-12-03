package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.server.fs.PathNames;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;

/**
 * Перейменування одного файлу або каталогу в тому самому каталозі (ФВ-08). Якщо нове ім'я зайняте,
 * користувача запитують так само, як під час копіювання: замінити, пропустити або перейменувати.
 */
public final class RenameOperation extends FileOperation {

    private final Path source;
    private final String newName;
    private Path renamed;

    public RenameOperation(Path source, String newName, OperationContext context) {
        super(context);
        this.source = source;
        this.newName = newName;
    }

    @Override
    protected OperationType type() {
        return OperationType.RENAME;
    }

    @Override
    protected void validate() throws OperationException {
        if (source.getParent() == null) {
            throw new OperationException(ErrorCode.INVALID_ARGUMENT, "Диск " + source + " не можна перейменувати");
        }
        requireExists(source);
        if (newName.endsWith(".") || newName.endsWith(" ")) {
            throw new OperationException(ErrorCode.INVALID_ARGUMENT,
                    "Ім’я не може закінчуватися крапкою чи пробілом");
        }
        if (PathNames.changes(newName)) {
            throw new OperationException(ErrorCode.INVALID_ARGUMENT, PathNames.explanation(newName));
        }
        renamed = source.resolveSibling(newName);
    }

    @Override
    protected List<Path> prepare() {
        setTotals(1, 0);
        return List.of(source);
    }

    @Override
    protected void process(Path item) {
        try {
            if (Files.exists(renamed, LinkOption.NOFOLLOW_LINKS) && sameEntry(item, renamed)) {
                changeSpelling(item);
            } else {
                Destination to = destination(item, renamed, Files.isDirectory(item, LinkOption.NOFOLLOW_LINKS));
                if (to == null || cancelled()) {
                    return;
                }
                Files.move(item, to.path(), replaceOptions(to.replace()));
                renamed = to.path();
            }
            processed(item, 0);
        } catch (IOException e) {
            fail(item, e);
        }
    }

    /** Перейменований каталог — один об'єкт, хай скільки в ньому вмісту. */
    @Override
    protected long[] measure(Path path) {
        return new long[]{1, 0};
    }

    /**
     * Чи це той самий запис каталогу, названий інакше: у Windows імена не залежать від регістру.
     * Жорстке посилання на той самий файл — інший запис, тобто конфлікт.
     */
    private static boolean sameEntry(Path a, Path b) throws IOException {
        return a.toRealPath(LinkOption.NOFOLLOW_LINKS).equals(b.toRealPath(LinkOption.NOFOLLOW_LINKS));
    }

    /**
     * Зміна лише регістру в Windows: {@code Files.move} вважає це тим самим файлом і нічого не робить,
     * тому перейменування виконується через тимчасове ім'я.
     */
    private void changeSpelling(Path item) throws IOException {
        Path temp = item.resolveSibling(item.getFileName() + ".~ren" + System.nanoTime());
        Files.move(item, temp);
        try {
            Files.move(temp, renamed);
        } catch (IOException e) {
            Files.move(temp, item);
            throw e;
        }
    }

    @Override
    protected String summary(OperationState state) {
        String from = "«" + source.getFileName() + "»";
        if (processedItems() > skippedItems()) {
            return from + " перейменовано на «" + renamed.getFileName() + "»" + tail(state);
        }
        return state == OperationState.FAILED ? "Не вдалося перейменувати " + from
                : from + " не перейменовано" + tail(state);
    }

    @Override
    protected String logSource() {
        return source.toString();
    }

    @Override
    protected String logTarget() {
        return renamed != null ? renamed.toString() : null;
    }
}
