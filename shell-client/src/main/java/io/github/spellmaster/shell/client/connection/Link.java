package io.github.spellmaster.shell.client.connection;

import io.github.spellmaster.shell.common.protocol.InvalidMessageException;
import io.github.spellmaster.shell.common.protocol.JsonCodec;
import io.github.spellmaster.shell.common.protocol.MessageReader;
import io.github.spellmaster.shell.common.protocol.MessageWriter;
import io.github.spellmaster.shell.common.protocol.Protocol;
import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import jdk.net.ExtendedSocketOptions;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketOption;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Одне TCP-з'єднання із сервером. Окремий потік безперервно читає відповіді й передає кожну отримувачу
 * її запиту за номером: так клієнт не пропускає повідомлень, поки користувач думає над діалогом,
 * а сервер не вважає його клієнтом, що не читає. Надсилає запити теж окремий потік, тож інтерфейс
 * ніколи не чекає на мережу.
 */
final class Link implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(Link.class.getName());
    private static final int KEEP_IDLE_SECONDS = 60;
    private static final int KEEP_INTERVAL_SECONDS = 10;
    private static final int KEEP_PROBES = 3;

    /**
     * Отримувач відповідей на запит.
     *
     * @param direct  викликати в потоці читання, а не через виконавця зворотних викликів
     * @param control номер операції, якою керує цей запит (скасування, рішення), або 0
     */
    private record Pending(ResponseHandler handler, boolean direct, long control) {
    }

    private final Socket socket;
    private final String address;
    private final MessageReader reader;
    private final MessageWriter writer;
    private final ExecutorService output = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "shell-writer");
        t.setDaemon(true);
        return t;
    });
    private final Map<Long, Pending> pending = new HashMap<>();
    private boolean finished;

    private Link(Socket socket, String address) throws IOException {
        this.socket = socket;
        this.address = address;
        JsonCodec codec = new JsonCodec();
        this.reader = new MessageReader(socket.getInputStream(), codec);
        this.writer = new MessageWriter(socket.getOutputStream(), codec);
    }

    /**
     * Відкриває з'єднання (блокує потік до підключення або тайм-ауту).
     *
     * @throws ConnectionException з поясненням, чому сервер недоступний
     */
    static Link open(String host, int port, Duration timeout) throws ConnectionException {
        String address = host + ":" + port;
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), (int) timeout.toMillis());
            socket.setTcpNoDelay(true);
            keepAlive(socket);
            return new Link(socket, address);
        } catch (UnknownHostException e) {
            close(socket);
            throw new ConnectionException("Невідома адреса сервера «" + host + "»");
        } catch (SocketTimeoutException e) {
            close(socket);
            throw new ConnectionException("Сервер " + address + " не відповів за " + timeout.toSeconds() + " с");
        } catch (ConnectException e) {
            close(socket);
            throw new ConnectionException("Не вдалося підключитися до " + address
                    + ": сервер не запущено або з'єднання заблоковано мережевим екраном");
        } catch (IOException | IllegalArgumentException e) {
            close(socket);
            throw new ConnectionException("Не вдалося підключитися до " + address + ": " + e.getMessage());
        }
    }

    /** Мовчазне з'єднання з вимкненим сервером виявляється приблизно за півтори хвилини, а не за дві години. */
    private static void keepAlive(Socket socket) throws IOException {
        socket.setKeepAlive(true);
        setIfSupported(socket, ExtendedSocketOptions.TCP_KEEPIDLE, KEEP_IDLE_SECONDS);
        setIfSupported(socket, ExtendedSocketOptions.TCP_KEEPINTERVAL, KEEP_INTERVAL_SECONDS);
        setIfSupported(socket, ExtendedSocketOptions.TCP_KEEPCOUNT, KEEP_PROBES);
    }

    private static void setIfSupported(Socket socket, SocketOption<Integer> option, int value) throws IOException {
        if (socket.supportedOptions().contains(option)) {
            socket.setOption(option, value);
        }
    }

    /** Адреса сервера у вигляді {@code host:port}. */
    String address() {
        return address;
    }

    /** Запускає потік читання відповідей. */
    void start(Connection owner) {
        Thread thread = new Thread(() -> read(owner), "shell-reader");
        thread.setDaemon(true);
        thread.start();
    }

    private void read(Connection owner) {
        String reason;
        try {
            while (true) {
                ServerMessage message;
                try {
                    message = reader.readServerMessage();
                } catch (InvalidMessageException e) {
                    LOG.warning(() -> "Некоректне повідомлення сервера: " + e.getMessage());
                    continue;
                }
                if (message == null) {
                    reason = "Сервер закрив з'єднання";
                    break;
                }
                dispatch(owner, message);
            }
        } catch (IOException e) {
            reason = "З'єднання із сервером " + address + " розірвано";
        }
        owner.linkLost(this, reason);
        failPending(owner, reason);
    }

    private void dispatch(Connection owner, ServerMessage message) {
        long id = message.requestId();
        if (id == Protocol.NO_REQUEST) {
            owner.notice(message);
            return;
        }
        Pending p;
        Pending target = null;
        synchronized (this) {
            p = pending.get(id);
            if (p == null) {
                LOG.fine(() -> "Повідомлення для невідомого запиту " + id);
                return;
            }
            if (p.control() != 0) {
                pending.remove(id);
                target = pending.get(p.control());
            } else if (Responses.isFinal(message)) {
                pending.remove(id);
            }
        }
        if (p.control() != 0) {
            Pending operation = target;
            if (operation != null && message instanceof ErrorResponse error) {
                owner.deliver(() -> operation.handler().onControlRefused(error));
            }
        } else if (p.direct()) {
            p.handler().onMessage(message);
        } else {
            owner.deliver(() -> p.handler().onMessage(message));
        }
    }

    /**
     * Реєструє отримувача відповідей. Якщо з'єднання вже розірвано, отримувач одразу дізнається про це.
     *
     * @param direct викликати в потоці читання (для внутрішніх запитів на зразок входу)
     */
    void register(Connection owner, long id, ResponseHandler handler, boolean direct) {
        synchronized (this) {
            if (!finished) {
                pending.put(id, new Pending(handler, direct, 0));
                return;
            }
        }
        lost(owner, new Pending(handler, direct, 0), "Немає з'єднання із сервером");
    }

    /** Реєструє запит керування операцією {@code target}: його помилку отримає отримувач операції. */
    synchronized void registerControl(long id, long target) {
        if (!finished) {
            pending.put(id, new Pending(null, false, target));
        }
    }

    /** Надсилає повідомлення; збій запису розриває з'єднання, і про це повідомить потік читання. */
    void send(ClientMessage message) {
        try {
            output.execute(() -> {
                try {
                    writer.write(message);
                } catch (IOException e) {
                    LOG.log(Level.FINE, "Не вдалося надіслати запит " + message.id(), e);
                    close();
                }
            });
        } catch (RejectedExecutionException e) {
            // з'єднання вже закрито
        }
    }

    private void failPending(Connection owner, String reason) {
        List<Pending> left;
        synchronized (this) {
            finished = true;
            left = new ArrayList<>(pending.values());
            pending.clear();
        }
        for (Pending p : left) {
            if (p.control() == 0) {
                lost(owner, p, reason);
            }
        }
    }

    private static void lost(Connection owner, Pending p, String reason) {
        if (p.direct()) {
            p.handler().onConnectionLost(reason);
        } else {
            owner.deliver(() -> p.handler().onConnectionLost(reason));
        }
    }

    /** Закриває з'єднання; потік читання завершиться сам. */
    @Override
    public void close() {
        output.shutdownNow();
        close(socket);
    }

    private static void close(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // уже закрито
        }
    }
}
