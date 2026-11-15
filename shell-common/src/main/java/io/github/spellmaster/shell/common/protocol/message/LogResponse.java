package io.github.spellmaster.shell.common.protocol.message;

import io.github.spellmaster.shell.common.model.LogEntry;

import java.util.List;

/**
 * Записи журналу операцій (ФВ-14), відібрані за умовами команди перегляду журналу.
 *
 * @param requestId номер запиту
 * @param entries   записи від найновішого до найстарішого
 */
public record LogResponse(long requestId, List<LogEntry> entries) implements ServerMessage {

    public LogResponse {
        entries = entries == null ? List.of() : List.copyOf(entries);
    }
}
