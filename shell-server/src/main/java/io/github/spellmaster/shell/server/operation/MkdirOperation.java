package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;

/** Створення каталогу (ФВ-10); проміжні каталоги шляху створюються за потреби. */
public final class MkdirOperation extends FileOperation {

    private final Path directory;

    public MkdirOperation(Path directory, OperationContext context) {
        super(context);
        this.directory = directory;
    }

    @Override
    protected OperationType type() {
        return OperationType.MKDIR;
    }

    @Override
    protected void validate() throws OperationException {
        if (directory.getParent() == null) {
            throw new OperationException(ErrorCode.INVALID_ARGUMENT, "Не вказано ім’я нового каталогу");
        }
        if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new OperationException(ErrorCode.ALREADY_EXISTS, "«" + directory.getFileName() + "» уже існує");
        }
        if (directory.getFileName().toString().endsWith(".") || directory.getFileName().toString().endsWith(" ")) {
            throw new OperationException(ErrorCode.INVALID_ARGUMENT,
                    "Ім’я каталогу не може закінчуватися крапкою чи пробілом");
        }
    }

    @Override
    protected List<Path> prepare() {
        setTotals(1, 0);
        return List.of(directory);
    }

    @Override
    protected void process(Path item) {
        try {
            Files.createDirectories(item);
            processed(item, 0);
        } catch (IOException e) {
            fail(item, e);
        }
    }

    @Override
    protected String summary(OperationState state) {
        String name = "«" + directory.getFileName() + "»";
        if (processedItems() > 0) {
            return "Створено каталог " + name + tail(state);
        }
        return state == OperationState.CANCELLED ? "Створення каталогу " + name + " скасовано"
                : "Не вдалося створити каталог " + name;
    }

    @Override
    protected String logSource() {
        return null;
    }

    @Override
    protected String logTarget() {
        return directory.toString();
    }
}
