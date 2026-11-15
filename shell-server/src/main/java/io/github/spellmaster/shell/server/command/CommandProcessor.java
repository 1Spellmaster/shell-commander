package io.github.spellmaster.shell.server.command;

import io.github.spellmaster.shell.common.protocol.message.CancelRequest;
import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.ConflictDecision;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.LoginRequest;
import io.github.spellmaster.shell.server.dao.BookmarkDao;
import io.github.spellmaster.shell.server.dao.OperationLogDao;
import io.github.spellmaster.shell.server.fs.FileSystemService;
import io.github.spellmaster.shell.server.interpreter.CommandException;
import io.github.spellmaster.shell.server.interpreter.Commands.Command;
import io.github.spellmaster.shell.server.interpreter.FileOperations;
import io.github.spellmaster.shell.server.interpreter.Parser;
import io.github.spellmaster.shell.server.net.RequestHandler;
import io.github.spellmaster.shell.server.net.Session;

import java.io.IOException;
import java.util.logging.Logger;

/**
 * Обробник запитів автентифікованого користувача: розбирає команду мовою оболонки
 * ({@link Parser}) і виконує отримане дерево виразів у контексті сеансу (шаблон Interpreter).
 */
public final class CommandProcessor implements RequestHandler {

    private static final Logger LOG = Logger.getLogger(CommandProcessor.class.getName());

    /** Постачальник файлових операцій для запиту (операції надсилають хід і результат самі). */
    @FunctionalInterface
    public interface OperationsProvider {
        FileOperations forRequest(Session session, long requestId);
    }

    private final FileSystemService fileSystem;
    private final BookmarkDao bookmarks;
    private final OperationLogDao log;
    private final OperationsProvider operations;

    public CommandProcessor(FileSystemService fileSystem, BookmarkDao bookmarks, OperationLogDao log,
                            OperationsProvider operations) {
        this.fileSystem = fileSystem;
        this.bookmarks = bookmarks;
        this.log = log;
        this.operations = operations;
    }

    @Override
    public void handle(Session session, ClientMessage request) throws IOException {
        switch (request) {
            case CommandRequest c -> execute(session, c);
            case CancelRequest c -> session.send(new ErrorResponse(c.id(), ErrorCode.INVALID_ARGUMENT,
                    "Немає операції, запущеної запитом " + c.targetId()));
            case ConflictDecision c -> session.send(new ErrorResponse(c.id(), ErrorCode.INVALID_ARGUMENT,
                    "Немає операції, запущеної запитом " + c.targetId()));
            case LoginRequest l -> session.send(new ErrorResponse(l.id(), ErrorCode.INVALID_ARGUMENT,
                    "Вхід уже виконано"));
        }
    }

    private void execute(Session session, CommandRequest request) throws IOException {
        try {
            Command command = Parser.parse(request.command());
            LOG.fine(() -> session + ": " + request.command());
            command.interpret(new SessionContext(session, request.id(), request.directory(), fileSystem, bookmarks,
                    log, operations.forRequest(session, request.id())));
        } catch (CommandException e) {
            session.send(new ErrorResponse(request.id(), e.code(), e.getMessage()));
        }
    }
}
