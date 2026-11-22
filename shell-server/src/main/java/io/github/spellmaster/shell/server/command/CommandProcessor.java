package io.github.spellmaster.shell.server.command;

import io.github.spellmaster.shell.common.protocol.message.CancelRequest;
import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictDecision;
import io.github.spellmaster.shell.common.protocol.message.ContinueRequest;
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
 * Скасування, рішення щодо конфліктів і продовження після помилки передає операціям; окремої
 * відповіді на них немає: відповіддю є подальші повідомлення самої операції, а помилкою — {@code error}.
 */
public final class CommandProcessor implements RequestHandler {

    private static final Logger LOG = Logger.getLogger(CommandProcessor.class.getName());

    /** Файлові операції сеансів (операції надсилають хід і результат самі). */
    public interface OperationsProvider {
        FileOperations forRequest(Session session, long requestId);

        /** @return {@code false}, якщо в сеансі немає такої незавершеної операції */
        boolean cancel(Session session, long requestId);

        /** @return {@code false}, якщо операція не чекає на рішення */
        boolean decide(Session session, long requestId, ConflictAction action, boolean applyToAll);

        /** @return {@code false}, якщо операція не чекає через помилку */
        boolean proceed(Session session, long requestId, boolean applyToAll);

        void sessionClosed(Session session);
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
            case CancelRequest c -> cancel(session, c);
            case ConflictDecision c -> decide(session, c);
            case ContinueRequest c -> proceed(session, c);
            case LoginRequest l -> session.send(new ErrorResponse(l.id(), ErrorCode.INVALID_ARGUMENT,
                    "Вхід уже виконано"));
        }
    }

    @Override
    public void sessionClosed(Session session) {
        operations.sessionClosed(session);
    }

    private void cancel(Session session, CancelRequest request) throws IOException {
        if (!operations.cancel(session, request.targetId())) {
            session.send(new ErrorResponse(request.id(), ErrorCode.INVALID_ARGUMENT,
                    "Немає незавершеної операції, запущеної запитом " + request.targetId()));
        }
    }

    private void decide(Session session, ConflictDecision request) throws IOException {
        if (!operations.decide(session, request.targetId(), request.action(), request.applyToAll())) {
            session.send(new ErrorResponse(request.id(), ErrorCode.INVALID_ARGUMENT,
                    "Операція, запущена запитом " + request.targetId() + ", не чекає на рішення щодо конфлікту"));
        }
    }

    private void proceed(Session session, ContinueRequest request) throws IOException {
        if (!operations.proceed(session, request.targetId(), request.applyToAll())) {
            session.send(new ErrorResponse(request.id(), ErrorCode.INVALID_ARGUMENT,
                    "Операція, запущена запитом " + request.targetId() + ", не чекає через помилку"));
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
