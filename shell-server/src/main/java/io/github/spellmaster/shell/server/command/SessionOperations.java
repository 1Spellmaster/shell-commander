package io.github.spellmaster.shell.server.command;

import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.dao.OperationLogDao;
import io.github.spellmaster.shell.server.interpreter.FileOperations;
import io.github.spellmaster.shell.server.net.Session;
import io.github.spellmaster.shell.server.operation.OperationContext;
import io.github.spellmaster.shell.server.operation.OperationCreator;
import io.github.spellmaster.shell.server.operation.OperationLauncher;
import io.github.spellmaster.shell.server.operation.OperationRunner;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Файлові операції сеансів, зокрема пошук: виконуються у фоні, а хід, запитання про конфлікти,
 * знайдені об'єкти й результат надсилаються клієнту, який запустив операцію. Дати в критеріях пошуку
 * задаються в часовому поясі сервера, як і в команді {@code log}.
 */
public final class SessionOperations implements CommandProcessor.OperationsProvider, AutoCloseable {

    private static final Logger LOG = Logger.getLogger(SessionOperations.class.getName());

    /** Повідомлення про хід виконання — не частіше ніж раз на 200 мс. */
    private static final Duration PROGRESS_INTERVAL = Duration.ofMillis(200);

    private final Map<OperationType, OperationCreator> creators = OperationCreator.standard();
    private final OperationRunner runner = new OperationRunner();
    private final OperationLogDao log;

    public SessionOperations(OperationLogDao log) {
        this.log = log;
    }

    @Override
    public FileOperations forRequest(Session session, long requestId) {
        OperationContext context = new OperationContext(requestId, session.user().id(),
                message -> send(session, requestId, message), log, Clock.systemDefaultZone(), PROGRESS_INTERVAL);
        return new OperationLauncher(creators, context, runner, session.id());
    }

    @Override
    public boolean cancel(Session session, long requestId) {
        return runner.cancel(session.id(), requestId);
    }

    @Override
    public boolean decide(Session session, long requestId, ConflictAction action, boolean applyToAll) {
        return runner.decide(session.id(), requestId, action, applyToAll);
    }

    @Override
    public boolean proceed(Session session, long requestId, boolean applyToAll) {
        return runner.proceed(session.id(), requestId, applyToAll);
    }

    @Override
    public void sessionClosed(Session session) {
        runner.cancelSession(session.id());
    }

    /** Зупиняє всі операції (сервер завершує роботу). */
    @Override
    public void close() {
        runner.close();
    }

    /** Розрив з'єднання не має обривати операцію посеред файлу: вона скасовується й записує журнал. */
    private void send(Session session, long requestId, ServerMessage message) {
        try {
            session.send(message);
        } catch (IOException e) {
            LOG.log(Level.FINE, "Клієнт недоступний: " + session, e);
            runner.cancel(session.id(), requestId);
        }
    }
}
