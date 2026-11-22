package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import io.github.spellmaster.shell.common.protocol.message.FailuresResponse;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.interpreter.CommandException;
import io.github.spellmaster.shell.server.util.MessageParts;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Виконує файлові операції у фонових потоках і веде облік незавершених, щоб потік з'єднання
 * тим часом приймав інші запити: скасування (ФВ-16), рішення щодо конфліктів імен і продовження
 * після помилки.
 *
 * <p>Операцію визначають сеанс і номер запиту, яким її запущено, тому керувати нею може
 * лише з'єднання, що її запустило.
 */
public final class OperationRunner implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(OperationRunner.class.getName());
    /** Скільки чекати під час зупинки сервера, поки скасовані операції запишуть журнал. */
    private static final int STOP_TIMEOUT_SECONDS = 10;
    /** Символів JSON на необроблений об'єкт, крім шляху й причини. */
    private static final int FAILURE_OVERHEAD = 30;

    private record Key(long sessionId, long requestId) {
    }

    private final Map<Key, OperationContext> active = new ConcurrentHashMap<>();
    private final AtomicInteger threadNumber = new AtomicInteger();
    private final ExecutorService threads = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "operation-" + threadNumber.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });
    private boolean closed;

    /**
     * Запускає операцію й одразу повертає керування; результат отримає клієнт операції.
     *
     * @throws CommandException якщо запит із таким номером уже виконує операцію або сервер зупиняється
     */
    synchronized void submit(long sessionId, OperationContext context, Supplier<OperationResponse> work)
            throws CommandException {
        if (closed) {
            throw new CommandException(ErrorCode.INTERNAL_ERROR, "Сервер зупиняється, операцію не розпочато");
        }
        Key key = new Key(sessionId, context.requestId());
        if (active.putIfAbsent(key, context) != null) {
            throw new CommandException(ErrorCode.INVALID_ARGUMENT,
                    "Операція із запитом " + context.requestId() + " уже виконується");
        }
        threads.execute(() -> run(key, context, work));
    }

    private void run(Key key, OperationContext context, Supplier<OperationResponse> work) {
        ServerMessage last;
        try {
            last = work.get();
        } catch (Throwable e) {  // і Error, як-от StackOverflowError: без відповіді клієнт чекав би вічно
            LOG.log(Level.SEVERE, "Не вдалося виконати операцію із запитом " + key.requestId(), e);
            last = new ErrorResponse(key.requestId(), ErrorCode.INTERNAL_ERROR, null);
        } finally {
            active.remove(key);
        }
        sendResult(context, last);  // після вилучення: отримавши результат, клієнт уже не застане операцію активною
    }

    /** Надсилає результат; перелік необробленого, що не вміщується в одне повідомлення, — частинами. */
    private static void sendResult(OperationContext context, ServerMessage last) {
        ServerMessage end = last;
        if (last instanceof OperationResponse r) {
            List<List<Failure>> parts = MessageParts.split(r.failures(),
                    f -> f.path().length() + f.reason().length() + FAILURE_OVERHEAD);
            if (parts.size() > 1) {
                for (List<Failure> part : parts.subList(0, parts.size() - 1)) {
                    context.send(new FailuresResponse(r.requestId(), part));
                }
                end = new OperationResponse(r.requestId(), r.operation(), r.state(), r.processed(),
                        parts.getLast(), r.message());
            }
        }
        context.send(end);
    }

    /** @return {@code false}, якщо в сеансі немає такої незавершеної операції */
    public boolean cancel(long sessionId, long requestId) {
        OperationContext context = active.get(new Key(sessionId, requestId));
        return context != null && context.cancel();
    }

    /** @return {@code false}, якщо в сеансі немає операції, що чекає на рішення */
    public boolean decide(long sessionId, long requestId, ConflictAction action, boolean applyToAll) {
        OperationContext context = active.get(new Key(sessionId, requestId));
        return context != null && context.decide(action, applyToAll);
    }

    /** @return {@code false}, якщо в сеансі немає операції, що чекає через помилку */
    public boolean proceed(long sessionId, long requestId, boolean applyToAll) {
        OperationContext context = active.get(new Key(sessionId, requestId));
        return context != null && context.proceed(applyToAll);
    }

    /** Скасовує всі операції сеансу (клієнт від'єднався). */
    public void cancelSession(long sessionId) {
        active.forEach((key, context) -> {
            if (key.sessionId() == sessionId) {
                context.cancel();
            }
        });
    }

    /** Скасовує всі операції й чекає, доки вони запишуть результат у журнал. */
    @Override
    public void close() {
        synchronized (this) {
            closed = true;
            active.values().forEach(OperationContext::cancel);
            threads.shutdown();
        }
        try {
            if (!threads.awaitTermination(STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                LOG.warning("Не всі файлові операції встигли зупинитися");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
