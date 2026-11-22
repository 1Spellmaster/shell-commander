package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.model.SearchCriteria;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.server.interpreter.CommandException;
import io.github.spellmaster.shell.server.interpreter.FileOperations;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Запуск файлових операцій за командами оболонки: формує параметри операції, обирає творця
 * за типом (Factory Method) і передає роботу на фонове виконання ({@link OperationRunner}).
 */
public final class OperationLauncher implements FileOperations {

    private final Map<OperationType, OperationCreator> creators;
    private final OperationContext context;
    private final OperationRunner runner;
    private final long sessionId;

    /**
     * @param runner    фонове виконання
     * @param sessionId сеанс, якому належать запущені операції
     */
    public OperationLauncher(Map<OperationType, OperationCreator> creators, OperationContext context,
                             OperationRunner runner, long sessionId) {
        this.creators = creators;
        this.context = context;
        this.runner = runner;
        this.sessionId = sessionId;
    }

    private void launch(OperationRequest request) throws CommandException {
        OperationCreator creator = creators.get(request.type());
        runner.submit(sessionId, context, () -> creator.run(request, context));
    }

    @Override
    public void copy(List<Path> sources, Path target) throws CommandException {
        launch(new OperationRequest(OperationType.COPY, sources, target, null));
    }

    @Override
    public void move(List<Path> sources, Path target) throws CommandException {
        launch(new OperationRequest(OperationType.MOVE, sources, target, null));
    }

    @Override
    public void rename(Path source, String newName) throws CommandException {
        launch(new OperationRequest(OperationType.RENAME, List.of(source), null, newName));
    }

    @Override
    public void delete(List<Path> paths) throws CommandException {
        launch(new OperationRequest(OperationType.DELETE, paths, null, null));
    }

    @Override
    public void mkdir(Path path) throws CommandException {
        launch(new OperationRequest(OperationType.MKDIR, List.of(path), null, null));
    }

    @Override
    public void find(SearchCriteria criteria) throws CommandException {
        throw new CommandException(ErrorCode.INVALID_ARGUMENT,
                "Команду «find» розпізнано, але пошук на сервері не підключено");
    }
}
