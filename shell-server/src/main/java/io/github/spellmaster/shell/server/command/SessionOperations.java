package io.github.spellmaster.shell.server.command;

import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.dao.OperationLogDao;
import io.github.spellmaster.shell.server.interpreter.FileOperations;
import io.github.spellmaster.shell.server.net.Session;
import io.github.spellmaster.shell.server.operation.ConflictResolver;
import io.github.spellmaster.shell.server.operation.OperationContext;
import io.github.spellmaster.shell.server.operation.OperationCreator;
import io.github.spellmaster.shell.server.operation.OperationLauncher;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;

/** Файлові операції для запитів сеансу: результат і хід виконання надсилаються клієнту цього сеансу. */
public final class SessionOperations implements CommandProcessor.OperationsProvider {

    /** Повідомлення про хід виконання — не частіше ніж раз на 200 мс. */
    private static final Duration PROGRESS_INTERVAL = Duration.ofMillis(200);

    private final Map<OperationType, OperationCreator> creators = OperationCreator.standard();
    private final OperationLogDao log;

    public SessionOperations(OperationLogDao log) {
        this.log = log;
    }

    @Override
    public FileOperations forRequest(Session session, long requestId) {
        OperationContext context = new OperationContext(requestId, session.user().id(),
                message -> send(session, message), log, ConflictResolver.SKIP, Clock.systemUTC(), PROGRESS_INTERVAL);
        return new OperationLauncher(creators, context);
    }

    private static void send(Session session, ServerMessage message) {
        try {
            session.send(message);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
