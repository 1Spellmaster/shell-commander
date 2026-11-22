package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.dao.LogRecord;
import io.github.spellmaster.shell.server.dao.OperationLogDao;
import io.github.spellmaster.shell.server.operation.state.OperationLifecycle;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Середовище виконання файлової операції: куди надсилати повідомлення клієнту, де записати журнал
 * і в якому вона стані ({@link OperationLifecycle}). Через нього операцією керують з іншого потоку:
 * скасовують її, передають рішення щодо конфліктів імен і дозвіл продовжити після помилки.
 */
public final class OperationContext {

    private static final Logger LOG = Logger.getLogger(OperationContext.class.getName());

    private final long requestId;
    private final long userId;
    private final Consumer<ServerMessage> sink;
    private final OperationLogDao log;
    private final Clock clock;
    private final Duration progressInterval;
    private final OperationLifecycle lifecycle;

    /**
     * @param requestId        номер запиту, яким запущено операцію
     * @param userId           користувач, від імені якого виконується операція
     * @param sink             надсилання повідомлень клієнту
     * @param log              журнал операцій або {@code null}, якщо журнал не ведеться
     * @param clock            час для журналу й часовий пояс, у якому пошук порівнює дати зміни
     * @param progressInterval найменший проміжок між повідомленнями про хід виконання і між частинами
     *                         результатів пошуку, якщо частина ще не повна
     */
    public OperationContext(long requestId, long userId, Consumer<ServerMessage> sink, OperationLogDao log,
                            Clock clock, Duration progressInterval) {
        this.requestId = requestId;
        this.userId = userId;
        this.sink = Objects.requireNonNull(sink, "sink");
        this.log = log;
        this.lifecycle = new OperationLifecycle(sink);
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

    OperationLifecycle lifecycle() {
        return lifecycle;
    }

    /** Поточний стан операції. */
    public OperationState state() {
        return lifecycle.state();
    }

    /**
     * Скасовує операцію; вже оброблені об'єкти лишаються як є (ФВ-16).
     *
     * @return {@code false}, якщо операцію вже закінчено
     */
    public boolean cancel() {
        return lifecycle.cancel();
    }

    /**
     * Передає операції рішення користувача щодо конфлікту імен.
     *
     * @param applyToAll застосувати й до всіх наступних конфліктів цієї операції
     * @return {@code false}, якщо операція не чекає на рішення
     */
    public boolean decide(ConflictAction action, boolean applyToAll) {
        return lifecycle.decide(action, applyToAll);
    }

    /**
     * Продовжує операцію, зупинену через помилку об'єкта.
     *
     * @param applyToAll більше не зупинятися на помилках цієї операції
     * @return {@code false}, якщо операція не чекає через помилку
     */
    public boolean proceed(boolean applyToAll) {
        return lifecycle.proceed(applyToAll);
    }
}
