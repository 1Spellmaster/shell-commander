package io.github.spellmaster.shell.server.net;

import io.github.spellmaster.shell.common.protocol.MessageWriter;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.dao.User;

import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Сеанс автентифікованого користувача: відкривається після успішного входу й триває до розриву з'єднання.
 * Через сеанс обробники запитів надсилають клієнту відповіді, зокрема з інших потоків
 * (хід виконання фонової операції), — запис повідомлень синхронізовано.
 */
public final class Session {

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

    /** Надсилає повідомлення клієнту цього сеансу. */
    public void send(ServerMessage message) throws IOException {
        writer.write(message);
    }

    @Override
    public String toString() {
        return "сеанс " + id + " (" + user.login() + ", " + remoteAddress + ")";
    }
}
