package io.github.spellmaster.shell.common.protocol;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * Параметри протоколу обміну: повідомлення передаються через TCP-з'єднання як рядки JSON
 * у кодуванні UTF-8, по одному повідомленню в рядку (рядок завершується символом {@code \n}).
 */
public final class Protocol {

    /** Порт сервера за замовчуванням (змінюється у файлах server.properties і client.properties). */
    public static final int DEFAULT_PORT = 7007;

    /** Кодування рядків повідомлень. */
    public static final Charset CHARSET = StandardCharsets.UTF_8;

    /**
     * Найбільша довжина одного повідомлення в символах. Вміст каталогу з 10 000 об'єктів (НФВ-01)
     * займає близько 2 млн символів, тож запас достатній; довші рядки вважаються порушенням протоколу.
     */
    public static final int MAX_MESSAGE_LENGTH = 16 * 1024 * 1024;

    /** Значення {@code requestId} для повідомлень сервера, не пов'язаних із жодним запитом. */
    public static final long NO_REQUEST = 0;

    private Protocol() {
    }
}
