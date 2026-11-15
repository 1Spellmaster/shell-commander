package io.github.spellmaster.shell.common.protocol.message;

import java.util.Objects;

/**
 * Команда мовою оболонки, наприклад {@code copy "C:\Docs\report.txt" "D:\Backup"}.
 * Так передаються всі дії користувача: і введені в командному рядку, і виконані клавішами чи кнопками.
 *
 * @param id      номер запиту
 * @param command текст команди
 */
public record CommandRequest(long id, String command) implements ClientMessage {

    public CommandRequest {
        Objects.requireNonNull(command, "command");
    }
}
