package io.github.spellmaster.shell.client.connection;

import io.github.spellmaster.shell.common.protocol.message.ErrorCode;

/** Дію із з'єднанням не виконано; повідомлення — для користувача. */
public class ConnectionException extends Exception {

    private final ErrorCode code;

    /** Помилка самого з'єднання (сервер недоступний, з'єднання розірвано, неможлива дія). */
    public ConnectionException(String message) {
        this(null, message);
    }

    /** Відмова сервера з кодом помилки протоколу. */
    public ConnectionException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    /** Код помилки сервера або {@code null}, якщо відмовив не сервер. */
    public ErrorCode code() {
        return code;
    }
}
