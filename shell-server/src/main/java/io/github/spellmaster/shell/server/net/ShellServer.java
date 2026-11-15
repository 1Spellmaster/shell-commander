package io.github.spellmaster.shell.server.net;

import io.github.spellmaster.shell.common.protocol.JsonCodec;
import io.github.spellmaster.shell.server.account.UserAccounts;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Багатопотоковий TCP-сервер (НФВ-06): окремий потік приймає підключення,
 * а кожного клієнта обслуговує власний потік із пулу.
 */
public final class ShellServer implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(ShellServer.class.getName());

    private final int requestedPort;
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
        LOG.info(() -> "Сервер приймає підключення на порту " + port());
    }

    private void acceptLoop() {
        while (!closed) {
            try {
                Socket socket = serverSocket.accept();
                socket.setTcpNoDelay(true);
                ClientConnection[] self = new ClientConnection[1];
                self[0] = new ClientConnection(socket, accounts, handler, codec, () -> connections.remove(self[0]));
                connections.add(self[0]);
                pool.execute(self[0]);
            } catch (IOException e) {
                if (!closed) {
                    LOG.log(Level.WARNING, "Помилка приймання підключення", e);
                }
            }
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
