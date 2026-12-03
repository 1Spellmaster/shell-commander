package io.github.spellmaster.shell.client.connection;

import io.github.spellmaster.shell.common.protocol.message.CancelRequest;
import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictDecision;
import io.github.spellmaster.shell.common.protocol.message.ContinueRequest;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.LoginRequest;
import io.github.spellmaster.shell.common.protocol.message.LoginResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongFunction;

/**
 * З'єднання клієнта із сервером — контекст шаблону State.
 *
 * <p>Поведінка залежить від стану (розділ 1): «не підключено» — можна лише підключитися;
 * «підключено» — лише увійти; «автентифіковано» — надсилати команди й керувати операціями.
 * Сам клас станів не перевіряє: кожну дію чи подію він передає поточному стану, а той вирішує,
 * чи вона можлива і в який стан перейти. Тому, наприклад, команду до входу клієнт навіть не надсилає.
 *
 * <p>Відповіді на запит отримує його {@link ResponseHandler}, а зміни стану й розрив з'єднання —
 * {@link ConnectionListener}. Обидва викликаються через виконавця зворотних викликів (у застосунку —
 * потік JavaFX), по одному й у порядку надходження. Підключення та вхід блокують потік, тому інтерфейс
 * викликає їх у фоновому потоці.
 */
public final class Connection implements AutoCloseable {

    /** Скільки чекати на підключення до сервера. */
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    /** Скільки чекати на відповідь на вхід: сервер навмисно перевіряє пароль повільно. */
    static final Duration LOGIN_TIMEOUT = Duration.ofSeconds(60);

    private final Executor callbacks;
    private final List<ConnectionListener> listeners = new CopyOnWriteArrayList<>();
    private final AtomicLong ids = new AtomicLong();
    private ConnectionState state = new DisconnectedState();
    private Link link;

    /**
     * @param callbacks виконавець зворотних викликів; має виконувати завдання по одному й у порядку
     *                  надходження (наприклад, {@code Platform::runLater})
     */
    public Connection(Executor callbacks) {
        this.callbacks = Objects.requireNonNull(callbacks, "callbacks");
    }

    public void addListener(ConnectionListener listener) {
        listeners.add(listener);
    }

    public void removeListener(ConnectionListener listener) {
        listeners.remove(listener);
    }

    /** Поточний стан. */
    public synchronized ConnectionStatus status() {
        return state.status();
    }

    /** Користувач, який увійшов, або {@code null}. */
    public synchronized String user() {
        return state.user();
    }

    /** Адреса сервера ({@code host:port}) або {@code null}, якщо з'єднання немає. */
    public synchronized String server() {
        return link != null ? link.address() : null;
    }

    /**
     * Підключається до сервера. Блокує потік до підключення або тайм-ауту.
     *
     * @throws ConnectionException якщо з'єднання вже є або сервер недоступний
     */
    public void connect(String host, int port) throws ConnectionException {
        synchronized (this) {
            state.checkConnect();
        }
        Link opened = Link.open(host, port, CONNECT_TIMEOUT);  // без блокування: стан тим часом можна читати
        synchronized (this) {
            state.opened(this, opened);
        }
        opened.start(this);
    }

    /**
     * Входить у систему (ФВ-01). Блокує потік до відповіді сервера. Масив пароля після надсилання очищається.
     *
     * @return логін так, як його записано на сервері
     * @throws ConnectionException якщо логін або пароль неправильні (код {@link ErrorCode#AUTH_FAILED}),
     *                             вхід зараз неможливий або з'єднання розірвано
     */
    public String login(String login, char[] password) throws ConnectionException {
        Link current;
        synchronized (this) {
            state.checkLogin();
            current = link;
        }
        long id = ids.incrementAndGet();
        CompletableFuture<ServerMessage> answer = new CompletableFuture<>();
        current.register(this, id, new ResponseHandler() {
            @Override
            public void onMessage(ServerMessage message) {
                if (message instanceof LoginResponse ok) {
                    loggedIn(current, ok.login());  // у потоці читання: наступна відповідь застане новий стан
                }
                answer.complete(message);
            }

            @Override
            public void onConnectionLost(String reason) {
                answer.completeExceptionally(new ConnectionException(reason));
            }
        }, true);
        String secret = new String(password);
        Arrays.fill(password, '\0');
        current.send(new LoginRequest(id, login, secret));
        ServerMessage reply = await(answer, current);
        if (reply instanceof LoginResponse ok) {
            return ok.login();
        }
        if (reply instanceof ErrorResponse error) {
            throw new ConnectionException(error.code(), error.message());
        }
        throw new ConnectionException("Неочікувана відповідь сервера на вхід");
    }

    private ServerMessage await(CompletableFuture<ServerMessage> answer, Link current) throws ConnectionException {
        try {
            return answer.get(LOGIN_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw (ConnectionException) e.getCause();
        } catch (TimeoutException e) {
            linkLost(current, "Сервер не відповідає");
            throw new ConnectionException("Сервер не відповів на вхід за " + LOGIN_TIMEOUT.toSeconds() + " с");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConnectionException("Вхід перервано");
        }
    }

    /**
     * Надсилає команду мовою оболонки.
     *
     * @param directory поточний каталог активної панелі або {@code null}
     * @param handler   отримувач усіх відповідей на цю команду
     * @return номер запиту, яким потім керують операцією (скасування, рішення щодо конфлікту)
     * @throws ConnectionException якщо вхід не виконано або з'єднання немає
     */
    public long send(String command, String directory, ResponseHandler handler) throws ConnectionException {
        Objects.requireNonNull(handler, "handler");
        Link current = requestLink();
        long id = ids.incrementAndGet();
        current.register(this, id, handler, false);
        current.send(new CommandRequest(id, command, directory));
        return id;
    }

    /** Скасовує операцію, запущену запитом {@code targetId} (ФВ-16). */
    public void cancel(long targetId) throws ConnectionException {
        control(targetId, id -> new CancelRequest(id, targetId));
    }

    /** Відповідає на запитання про конфлікт імен. */
    public void decide(long targetId, ConflictAction action, boolean applyToAll) throws ConnectionException {
        control(targetId, id -> new ConflictDecision(id, targetId, action, applyToAll));
    }

    /** Продовжує операцію, зупинену через помилку об'єкта. */
    public void proceed(long targetId, boolean applyToAll) throws ConnectionException {
        control(targetId, id -> new ContinueRequest(id, targetId, applyToAll));
    }

    private void control(long targetId, LongFunction<ClientMessage> message) throws ConnectionException {
        Link current = requestLink();
        long id = ids.incrementAndGet();
        current.registerControl(id, targetId);
        current.send(message.apply(id));
    }

    private synchronized Link requestLink() throws ConnectionException {
        state.checkRequest();
        return link;
    }

    /** Відключається від сервера з волі користувача; про розрив слухачі не сповіщаються. */
    public synchronized void disconnect() {
        state.disconnect(this);
    }

    @Override
    public void close() {
        disconnect();
    }

    // ------------------------------------------------------------------ для станів і з'єднання

    synchronized void transitionTo(ConnectionState next, String lostReason) {
        state = next;
        ConnectionStatus status = next.status();
        callbacks.execute(() -> listeners.forEach(l -> l.statusChanged(status)));
        if (lostReason != null) {
            callbacks.execute(() -> listeners.forEach(l -> l.connectionLost(lostReason)));
        }
    }

    void attach(Link opened) {
        link = opened;
    }

    void detach() {
        Link old = link;
        link = null;
        if (old != null) {
            old.close();
        }
    }

    private synchronized void loggedIn(Link from, String user) {
        if (from == link) {
            state.loggedIn(this, user);
        }
    }

    /** З'єднання {@code from} розірвано; давно замінене з'єднання стану не змінює. */
    synchronized void linkLost(Link from, String reason) {
        if (from == link) {
            state.lost(this, reason);
        }
    }

    void notice(ServerMessage message) {
        callbacks.execute(() -> listeners.forEach(l -> l.notice(message)));
    }

    void deliver(Runnable task) {
        callbacks.execute(task);
    }
}
