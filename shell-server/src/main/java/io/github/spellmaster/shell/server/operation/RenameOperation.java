package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;

/** Перейменування одного файлу або каталогу в тому самому каталозі (ФВ-08). */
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
        if (!Files.exists(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new OperationException(ErrorCode.NOT_FOUND, "«" + source + "» не знайдено");
        }
        renamed = source.resolveSibling(newName);
        try {
            // в Windows зміна лише регістру («a.txt» → «A.txt») дає той самий файл — це не конфлікт
            if (Files.exists(renamed, LinkOption.NOFOLLOW_LINKS) && !Files.isSameFile(source, renamed)) {
                throw new OperationException(ErrorCode.ALREADY_EXISTS, "«" + newName + "» уже існує");
            }
        } catch (IOException e) {
            throw new OperationException(ErrorCode.IO_ERROR, e.getMessage());
        }
    }

    @Override
    protected List<Path> prepare() {
        setTotals(1, 0);
        return List.of(source);
    }

    @Override
    protected void process(Path item) {
        try {
            if (Files.exists(renamed, LinkOption.NOFOLLOW_LINKS) && Files.isSameFile(item, renamed)) {
                // Зміна лише регістру в Windows: Files.move вважає це тим самим файлом і нічого не робить,
                // тому перейменування виконується через тимчасове ім'я.
                Path temp = item.resolveSibling(item.getFileName() + ".~ren" + System.nanoTime());
                Files.move(item, temp);
                Files.move(temp, renamed);
            } else {
                Files.move(item, renamed);
            }
            processed(item, 0);
        } catch (IOException e) {
            fail(item, e);
        }
    }

    @Override
    protected String summary(OperationState state) {
        return state == OperationState.COMPLETED
                ? "«" + source.getFileName() + "» перейменовано на «" + newName + "»"
                : "Не вдалося перейменувати «" + source.getFileName() + "»";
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
