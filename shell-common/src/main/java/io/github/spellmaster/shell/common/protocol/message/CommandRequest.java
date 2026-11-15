package io.github.spellmaster.shell.common.protocol.message;

import java.util.Objects;

/**
 * Команда мовою оболонки, наприклад {@code copy "C:\Docs\report.txt" "D:\Backup"}.
 * Так передаються всі дії користувача: і введені в командному рядку, і виконані клавішами чи кнопками.
 *
 * @param id        номер запиту
 * @param command   текст команди
 * @param directory поточний каталог активної панелі, відносно якого розв'язуються відносні шляхи
 *                  ({@code ..\Backup}, {@code report.txt}); може бути {@code null}
 */
public record CommandRequest(long id, String command, String directory) implements ClientMessage {

    public CommandRequest {
        Objects.requireNonNull(command, "command");
    }

    /** Команда без поточного каталогу: усі шляхи в ній мають бути повними. */
    public CommandRequest(long id, String command) {
        this(id, command, null);
    }
}
