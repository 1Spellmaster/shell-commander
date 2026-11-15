package io.github.spellmaster.shell.server.net;

import io.github.spellmaster.shell.common.protocol.InvalidMessageException;
import io.github.spellmaster.shell.common.protocol.JsonCodec;
import io.github.spellmaster.shell.common.protocol.MessageReader;
import io.github.spellmaster.shell.common.protocol.MessageWriter;
import io.github.spellmaster.shell.common.protocol.Protocol;
import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.LoginRequest;
import io.github.spellmaster.shell.common.protocol.message.LoginResponse;
import io.github.spellmaster.shell.server.account.UserAccounts;
import io.github.spellmaster.shell.server.dao.User;

import java.io.IOException;
import java.net.Socket;
import java.net.SocketException;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Обслуговування одного клієнта в окремому потоці (НФВ-06): читання запитів, вхід у систему,
 * передавання решти запитів обробнику. До успішного входу виконується лише запит {@code login} (ФВ-01).
 */
final class ClientConnection implements Runnable {

    /** Після стількох невдалих спроб входу поспіль з'єднання закривається (захист від перебору паролів). */
    static final int MAX_FAILED_LOGINS = 5;

    private static final Logger LOG = Logger.getLogger(ClientConnection.class.getName());

    private final Socket socket;
    private final String remote;
    private final UserAccounts accounts;
    private final RequestHandler handler;
    private final JsonCodec codec;
    private final Runnable onClose;
    private MessageWriter writer;
    private volatile Session session;
    private int failedLogins;

    ClientConnection(Socket socket, UserAccounts accounts, RequestHandler handler, JsonCodec codec, Runnable onClose) {
        this.socket = socket;
        this.remote = socket.getRemoteSocketAddress().toString().replaceFirst("^/", "");
        this.accounts = accounts;
        this.handler = handler;
        this.codec = codec;
        this.onClose = onClose;
    }

    @Override
    public void run() {
        LOG.info(() -> "Підключено клієнта " + remote);
        try (socket) {
            MessageReader reader = new MessageReader(socket.getInputStream(), codec);
            writer = new MessageWriter(socket.getOutputStream(), codec);
            while (true) {
                ClientMessage message;
                try {
                    message = reader.readClientMessage();
                } catch (InvalidMessageException e) {
                    LOG.warning(() -> "Некоректне повідомлення від " + remote + ": " + e.getMessage());
                    writer.write(new ErrorResponse(Protocol.NO_REQUEST, ErrorCode.BAD_MESSAGE, e.getMessage()));
                    continue;
                }
                if (message == null || !process(message)) {
                    break;
                }
            }
        } catch (SocketException e) {
            // з'єднання розірвано клієнтом або закрито під час зупинки сервера
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Помилка з'єднання з " + remote, e);
        } finally {
            if (session != null) {
                handler.sessionClosed(session);
            }
            LOG.info(() -> (session != null ? "Завершено " + session : "Відключено клієнта " + remote));
            onClose.run();
        }
    }

    /** @return {@code false}, якщо з'єднання слід закрити */
    private boolean process(ClientMessage message) throws IOException {
        if (message instanceof LoginRequest login) {
            return login(login);
        }
        if (session == null) {
            writer.write(new ErrorResponse(message.id(), ErrorCode.NOT_AUTHENTICATED,
                    "Спершу потрібно увійти в систему"));
            return true;
        }
        try {
            handler.handle(session, message);
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Помилка обробки запиту " + message.id() + " у " + session, e);
            writer.write(new ErrorResponse(message.id(), ErrorCode.INTERNAL_ERROR, null));
        }
        return true;
    }

    private boolean login(LoginRequest request) throws IOException {
        if (session != null) {
            writer.write(new ErrorResponse(request.id(), ErrorCode.INVALID_ARGUMENT, "Вхід уже виконано"));
            return true;
        }
        Optional<User> user = accounts.authenticate(request.login(), request.password().toCharArray());
        if (user.isPresent()) {
            session = new Session(user.get(), remote, writer);
            failedLogins = 0;
            writer.write(new LoginResponse(request.id(), user.get().login()));
            LOG.info(() -> "Вхід: " + session);
            return true;
        }
        failedLogins++;
        LOG.warning(() -> "Невдала спроба входу «" + request.login() + "» з " + remote
                + " (" + failedLogins + " з " + MAX_FAILED_LOGINS + ")");
        if (failedLogins >= MAX_FAILED_LOGINS) {
            writer.write(new ErrorResponse(request.id(), ErrorCode.AUTH_FAILED,
                    "Забагато невдалих спроб входу, з'єднання закрито"));
            return false;
        }
        writer.write(new ErrorResponse(request.id(), ErrorCode.AUTH_FAILED, null));
        return true;
    }

    /** Закриває з'єднання (під час зупинки сервера); потік обслуговування завершиться сам. */
    void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // з'єднання вже закрите
        }
    }

    /** Користувач сеансу або {@code null} до входу. */
    Session session() {
        return session;
    }
}
