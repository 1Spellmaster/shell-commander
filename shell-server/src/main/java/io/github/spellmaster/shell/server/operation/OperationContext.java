package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.dao.LogRecord;
import io.github.spellmaster.shell.server.dao.OperationLogDao;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Середовище виконання файлової операції: куди надсилати повідомлення клієнту, де записати журнал,
 * як розв'язувати конфлікти імен, чи не скасовано операцію.
 */
public final class OperationContext {

    private static final Logger LOG = Logger.getLogger(OperationContext.class.getName());

    private final long requestId;
    private final long userId;
    private final Consumer<ServerMessage> sink;
    private final OperationLogDao log;
    private final ConflictResolver conflicts;
    private final Clock clock;
    private final Duration progressInterval;
    private final AtomicBoolean cancelled = new AtomicBoolean();

    /**
     * @param requestId        номер запиту, яким запущено операцію
     * @param userId           користувач, від імені якого виконується операція
     * @param sink             надсилання повідомлень клієнту
     * @param log              журнал операцій або {@code null}, якщо журнал не ведеться
     * @param conflicts        розв'язання конфліктів імен
     * @param progressInterval найменший проміжок між повідомленнями про хід виконання
     */
    public OperationContext(long requestId, long userId, Consumer<ServerMessage> sink, OperationLogDao log,
                            ConflictResolver conflicts, Clock clock, Duration progressInterval) {
        this.requestId = requestId;
        this.userId = userId;
        this.sink = Objects.requireNonNull(sink, "sink");
        this.log = log;
        this.conflicts = Objects.requireNonNull(conflicts, "conflicts");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.progressInterval = Objects.requireNonNull(progressInterval, "progressInterval");
    }

    public long requestId() {
        return requestId;
    }

    public Clock clock() {
        return clock;
    }

    Duration progressInterval() {
        return progressInterval;
    }

    /** Надсилає повідомлення клієнту. */
    public void send(ServerMessage message) {
        sink.accept(message);
    }

    /** Записує операцію в журнал; збій журналу не впливає на результат операції. */
    void log(LogRecord record) {
        if (log == null) {
            return;
        }
        try {
            log.add(userId, record);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Не вдалося записати операцію в журнал", e);
        }
    }

    ConflictAction resolve(FileInfo source, FileInfo existing) {
        return conflicts.resolve(source, existing);
    }

    /** Просить операцію зупинитися; вже оброблені об'єкти лишаються як є (ФВ-16). */
    public void cancel() {
        cancelled.set(true);
    }

    public boolean isCancelled() {
        return cancelled.get();
    }
}
