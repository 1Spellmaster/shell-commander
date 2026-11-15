package io.github.spellmaster.shell.server.net;

import io.github.spellmaster.shell.common.protocol.message.ClientMessage;

import java.io.IOException;

/**
 * Обробник запитів автентифікованого користувача: команд оболонки, скасування операцій
 * і відповідей на конфлікти імен. Вхід у систему обробляє сам сервер.
 */
public interface RequestHandler {

    /**
     * Обробляє запит; відповіді надсилаються через {@link Session#send}.
     * Тривалі операції обробник має виконувати у фоні, щоб з'єднання могло приймати інші запити.
     */
    void handle(Session session, ClientMessage request) throws IOException;

    /** Викликається після закриття з'єднання (наприклад, щоб скасувати операції сеансу). */
    default void sessionClosed(Session session) {
    }
}
