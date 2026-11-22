package io.github.spellmaster.shell.server.net;

import io.github.spellmaster.shell.common.protocol.JsonCodec;
import io.github.spellmaster.shell.server.account.UserAccounts;
import jdk.net.ExtendedSocketOptions;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketOption;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Багатопотоковий TCP-сервер (НФВ-06): окремий потік приймає підключення,
 * а кожного клієнта обслуговує власний потік із пулу.
 *
 * <p>Розрив з'єднання виявляється й тоді, коли клієнт про нього не повідомив: зниклого (вимкнено живлення,
 * пропала мережа) знаходить перевірка TCP keep-alive приблизно за півтори хвилини, а того, хто перестав
 * читати відповіді, — спостереження за записом. В обох випадках операції сеансу скасовуються.
 */
public final class ShellServer implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(ShellServer.class.getName());

    /** Скільки один запис відповіді може чекати, поки клієнт читає. */
    private static final Duration WRITE_TIMEOUT = Duration.ofSeconds(30);
    private static final int KEEP_IDLE_SECONDS = 60;
    private static final int KEEP_INTERVAL_SECONDS = 10;
    private static final int KEEP_PROBES = 3;

    private final int requestedPort;
    private final Duration writeTimeout;
    private final ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "shell-watchdog");
        t.setDaemon(true);
        return t;
    });
    private final UserAccounts accounts;
    private final RequestHandler handler;
    private final JsonCodec codec = new JsonCodec();
    private final Set<ClientConnection> connections = ConcurrentHashMap.newKeySet();
    private final AtomicInteger threadNumber = new AtomicInteger();
    private final ExecutorService pool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "client-" + threadNumber.incrementAndGet());
        t.setDaemon(true);
        return t;
    });
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean closed;

    /**
     * @param port     порт; 0 — будь-який вільний (для тестів)
     * @param accounts перевірка логіна й пароля
     * @param handler  обробник запитів після входу
     */
    public ShellServer(int port, UserAccounts accounts, RequestHandler handler) {
        this(port, accounts, handler, WRITE_TIMEOUT);
    }

    ShellServer(int port, UserAccounts accounts, RequestHandler handler, Duration writeTimeout) {
        this.writeTimeout = writeTimeout;
        this.requestedPort = port;
        this.accounts = accounts;
        this.handler = handler;
    }

    /** Відкриває порт і починає приймати підключення. */
    public synchronized void start() throws IOException {
        if (serverSocket != null) {
            throw new IllegalStateException("Сервер уже запущено");
        }
        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new InetSocketAddress(requestedPort));
        acceptThread = new Thread(this::acceptLoop, "shell-accept");
        acceptThread.start();
        long period = Math.max(1, Math.min(1_000, writeTimeout.toMillis()));
        watchdog.scheduleWithFixedDelay(() -> connections.forEach(c -> c.closeIfStalled(writeTimeout)),
                period, period, TimeUnit.MILLISECONDS);
        LOG.info(() -> "Сервер приймає підключення на порту " + port());
    }

    private void acceptLoop() {
        while (!closed) {
            try {
                serve(serverSocket.accept());
            } catch (IOException e) {
                if (!closed) {
                    LOG.log(Level.WARNING, "Помилка приймання підключення", e);
                }
            }
        }
    }

    /** Починає обслуговувати клієнта; невдача з одним підключенням не зупиняє приймання інших. */
    private void serve(Socket socket) {
        ClientConnection[] self = new ClientConnection[1];
        try {
            configure(socket);
            self[0] = new ClientConnection(socket, accounts, handler, codec, () -> connections.remove(self[0]));
            connections.add(self[0]);
            pool.execute(self[0]);
            if (closed) {
                self[0].close();  // сервер зупинено, поки підключення оформлювалося
            }
        } catch (IOException | RuntimeException e) {
            if (self[0] != null) {
                connections.remove(self[0]);
            }
            try {
                socket.close();
            } catch (IOException ignored) {
                // з'єднання вже закрите
            }
            if (!closed) {
                LOG.log(Level.WARNING, "Не вдалося прийняти підключення", e);
            }
        }
    }

    static void configure(Socket socket) throws IOException {
        socket.setTcpNoDelay(true);
        socket.setKeepAlive(true);
        // без цих параметрів Windows перевіряє мовчазне з'єднання лише через дві години
        setIfSupported(socket, ExtendedSocketOptions.TCP_KEEPIDLE, KEEP_IDLE_SECONDS);
        setIfSupported(socket, ExtendedSocketOptions.TCP_KEEPINTERVAL, KEEP_INTERVAL_SECONDS);
        setIfSupported(socket, ExtendedSocketOptions.TCP_KEEPCOUNT, KEEP_PROBES);
    }

    private static void setIfSupported(Socket socket, SocketOption<Integer> option, int value) throws IOException {
        if (socket.supportedOptions().contains(option)) {
            socket.setOption(option, value);
        }
    }

    /** Фактичний порт сервера. */
    public int port() {
        return serverSocket.getLocalPort();
    }

    /** Кількість відкритих з'єднань. */
    public int connectionCount() {
        return connections.size();
    }

    /** Кількість користувачів, що увійшли в систему. */
    public long sessionCount() {
        return connections.stream().filter(c -> c.session() != null).count();
    }

    /** Чекає, доки сервер не буде зупинено (наприклад, сигналом Ctrl+C). */
    public void awaitStop() throws InterruptedException {
        acceptThread.join();
    }

    /** Зупиняє сервер: закриває порт і всі з'єднання. */
    @Override
    public synchronized void close() {
        watchdog.shutdownNow();
        if (closed || serverSocket == null) {
            closed = true;
            return;
        }
        closed = true;
        try {
            serverSocket.close();
        } catch (IOException ignored) {
            // порт уже закрито
        }
        connections.forEach(ClientConnection::close);
        pool.shutdown();
        try {
            if (!pool.awaitTermination(5, TimeUnit.SECONDS)) {
                pool.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        LOG.info("Сервер зупинено");
    }
}
