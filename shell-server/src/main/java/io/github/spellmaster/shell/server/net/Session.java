package io.github.spellmaster.shell.server.net;

import io.github.spellmaster.shell.common.protocol.MessageTooLongException;
import io.github.spellmaster.shell.common.protocol.MessageWriter;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.dao.User;

import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

/**
 * Сеанс автентифікованого користувача: відкривається після успішного входу й триває до розриву з'єднання.
 * Через сеанс обробники запитів надсилають клієнту відповіді, зокрема з інших потоків
 * (хід виконання фонової операції), — запис повідомлень синхронізовано.
 */
public final class Session {

    private static final Logger LOG = Logger.getLogger(Session.class.getName());
    private static final AtomicLong IDS = new AtomicLong();

    private final long id = IDS.incrementAndGet();
    private final User user;
    private final String remoteAddress;
    private final MessageWriter writer;
    private final Instant started = Instant.now();

    Session(User user, String remoteAddress, MessageWriter writer) {
        this.user = user;
        this.remoteAddress = remoteAddress;
        this.writer = writer;
    }

    /** Номер сеансу (для журналу сервера). */
    public long id() {
        return id;
    }

    /** Користувач, який увійшов. */
    public User user() {
        return user;
    }

    /** Адреса й порт клієнта. */
    public String remoteAddress() {
        return remoteAddress;
    }

    public Instant started() {
        return started;
    }

    /**
     * Надсилає повідомлення клієнту цього сеансу. Замість повідомлення, довшого за межу протоколу,
     * надсилається помилка: інакше запит лишився б без відповіді.
     */
    public void send(ServerMessage message) throws IOException {
        try {
            writer.write(message);
        } catch (MessageTooLongException e) {
            LOG.warning(() -> this + ": відповідь на запит " + message.requestId() + " не надіслано. " + e.getMessage());
            writer.write(new ErrorResponse(message.requestId(), ErrorCode.INVALID_ARGUMENT,
                    "Відповідь завелика для одного повідомлення. Уточніть запит"));
        }
    }

    @Override
    public String toString() {
        return "сеанс " + id + " (" + user.login() + ", " + remoteAddress + ")";
    }
}
