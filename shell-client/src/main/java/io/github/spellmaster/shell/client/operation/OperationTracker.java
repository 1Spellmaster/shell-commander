package io.github.spellmaster.shell.client.operation;

import io.github.spellmaster.shell.client.connection.Connection;
import io.github.spellmaster.shell.client.connection.ConnectionException;
import io.github.spellmaster.shell.client.connection.ResponseHandler;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import io.github.spellmaster.shell.common.protocol.message.FailureResponse;
import io.github.spellmaster.shell.common.protocol.message.FailuresResponse;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.SearchResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Стежить за однією файловою операцією, запущеною командою: передає вікну хід виконання, запитання
 * про конфлікт імен і помилку об'єкта, збирає перелік необроблених об'єктів і повідомляє результат.
 *
 * <p>Сервер не нумерує запитання: рішення щодо конфлікту та «продовжити» стосуються того запитання,
 * на яке операція чекає зараз. Тому на кожне запитання надсилається рівно одна відповідь
 * ({@link Question}): повторне натискання чи запізніле закриття вікна не відповість на наступне,
 * ще не показане запитання.
 */
public final class OperationTracker implements ResponseHandler {

    /** Вікно операції. Методи викликаються у потоці зворотних викликів {@link Connection}. */
    public interface View {

        /** Хід виконання. */
        default void progress(ProgressResponse progress) {
        }

        /** Чергова частина результатів пошуку. */
        default void found(List<FileInfo> part) {
        }

        /** У каталозі призначення вже є об'єкт із таким іменем; операція чекає на відповідь. */
        void conflict(ConflictResponse conflict, Question question);

        /** Об'єкт не вдалося обробити; операція чекає: продовжити чи скасувати. */
        void failure(Failure failure, Question question);

        /** Операція завершилася (успішно, з помилками, скасована) або сервер її відхилив. */
        void finished(Result result);

        /** З'єднання розірвано до завершення операції: результату не буде. */
        void connectionLost(String reason);
    }

    /**
     * Результат операції.
     *
     * @param state     кінцевий стан
     * @param processed оброблено об'єктів
     * @param failures  повний перелік необроблених об'єктів (усі частини разом)
     * @param message   підсумок або пояснення помилки
     * @param rejected  сервер відхилив команду чи перервав операцію повідомленням про помилку
     */
    public record Result(OperationState state, long processed, List<Failure> failures, String message,
                         boolean rejected) {

        public Result {
            failures = List.copyOf(failures);
        }

        /** Усе оброблено без жодної помилки. */
        public boolean clean() {
            return state == OperationState.COMPLETED && failures.isEmpty();
        }
    }

    /** Запитання операції; відповісти на нього можна лише раз. */
    public final class Question {
        private final long targetId;
        private boolean closed;

        private Question(long targetId) {
            this.targetId = targetId;
        }

        /** Чи ще можна відповісти: немає відповіді, операція не завершилася. */
        public boolean isOpen() {
            synchronized (OperationTracker.this) {
                return !closed;
            }
        }

        /** Рішення щодо конфлікту імен. @return {@code false}, якщо відповідь уже була */
        public boolean decide(ConflictAction action, boolean applyToAll) {
            Objects.requireNonNull(action, "action");
            if (!close()) {
                return false;
            }
            control(() -> connection.decide(targetId, action, applyToAll));
            return true;
        }

        /** «Продовжити» після помилки об'єкта. @return {@code false}, якщо відповідь уже була */
        public boolean proceed(boolean applyToAll) {
            if (!close()) {
                return false;
            }
            control(() -> connection.proceed(targetId, applyToAll));
            return true;
        }

        /** «Скасувати» операцію. @return {@code false}, якщо відповідь уже була */
        public boolean cancel() {
            return isOpen() && OperationTracker.this.cancel();
        }

        private boolean close() {
            synchronized (OperationTracker.this) {
                if (closed) {
                    return false;
                }
                closed = true;
                if (pending == this) {
                    pending = null;
                }
                return true;
            }
        }
    }

    private final Connection connection;
    private final View view;
    private final List<Failure> failures = new ArrayList<>();
    private volatile long requestId;
    private Question pending;
    private boolean finished;
    private boolean cancelRequested;

    private OperationTracker(Connection connection, View view) {
        this.connection = connection;
        this.view = view;
    }

    /**
     * Надсилає команду й стежить за операцією, яку вона запускає.
     *
     * @param directory поточний каталог для відносних шляхів або {@code null}
     * @throws ConnectionException якщо команду не надіслано
     */
    public static OperationTracker start(Connection connection, String command, String directory, View view)
            throws ConnectionException {
        OperationTracker tracker = new OperationTracker(Objects.requireNonNull(connection, "connection"),
                Objects.requireNonNull(view, "view"));
        tracker.requestId = connection.send(command, directory, tracker);
        return tracker;
    }

    /** Номер запиту, яким запущено операцію. */
    public long requestId() {
        return requestId;
    }

    /**
     * Скасовує операцію (ФВ-16). Запитання, на яке вона чекає, закривається: скасування і є відповіддю.
     *
     * @return {@code false}, якщо операцію вже завершено або скасування вже надіслано
     */
    public boolean cancel() {
        synchronized (this) {
            if (finished || cancelRequested) {
                return false;
            }
            cancelRequested = true;
            if (pending != null) {
                pending.closed = true;
                pending = null;
            }
        }
        control(() -> connection.cancel(requestId));
        return true;
    }

    /** Чи надіслано скасування. */
    public synchronized boolean isCancelling() {
        return cancelRequested;
    }

    public synchronized boolean isFinished() {
        return finished;
    }

    @Override
    public void onMessage(ServerMessage message) {
        switch (message) {
            case ProgressResponse p -> view.progress(p);
            case ConflictResponse c -> view.conflict(c, ask(c.requestId()));
            case FailureResponse f -> view.failure(f.failure(), ask(f.requestId()));
            case FailuresResponse f -> collect(f.failures());
            case SearchResponse s -> view.found(s.found());
            case OperationResponse o -> {
                collect(o.failures());
                finish(new Result(o.state(), o.processed(), allFailures(), o.message(), false));
            }
            case ErrorResponse e -> finish(new Result(OperationState.FAILED, 0, allFailures(), e.message(), true));
            default -> {
                // інших відповідей на команди операцій сервер не надсилає
            }
        }
    }

    @Override
    public void onConnectionLost(String reason) {
        synchronized (this) {
            closeAll();
        }
        view.connectionLost(reason);
    }

    private synchronized Question ask(long targetId) {
        if (pending != null) {
            pending.closed = true;  // сервер поставив нове запитання: попереднє вже неактуальне
        }
        pending = new Question(targetId);
        if (cancelRequested) {
            pending.closed = true;  // скасування вже в дорозі — воно й буде відповіддю
        }
        return pending;
    }

    private synchronized void collect(List<Failure> part) {
        failures.addAll(part);
    }

    private synchronized List<Failure> allFailures() {
        return List.copyOf(failures);
    }

    private void finish(Result result) {
        synchronized (this) {
            closeAll();
        }
        view.finished(result);
    }

    private void closeAll() {
        finished = true;
        if (pending != null) {
            pending.closed = true;
            pending = null;
        }
    }

    /** Відповідь не надіслано лише тоді, коли з'єднання вже немає: про це повідомить {@link #onConnectionLost}. */
    private static void control(Action action) {
        try {
            action.run();
        } catch (ConnectionException ignored) {
            // з'єднання розірвано; операцію сервер скасує сам
        }
    }

    @FunctionalInterface
    private interface Action {
        void run() throws ConnectionException;
    }
}
