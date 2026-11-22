package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.LogEntry;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.dao.LogFilter;
import io.github.spellmaster.shell.server.dao.LogRecord;
import io.github.spellmaster.shell.server.dao.OperationLogDao;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Середовище для тестів операцій: збирає повідомлення клієнту й записи журналу. */
final class OperationFixture {

    final List<ServerMessage> messages = new ArrayList<>();
    final List<LogRecord> log = new ArrayList<>();
    final List<Path> conflicts = new ArrayList<>();

    private final OperationLogDao logDao = new OperationLogDao() {
        @Override
        public LogEntry add(long userId, LogRecord record) {
            log.add(record);
            return null;
        }

        @Override
        public List<LogEntry> find(long userId, LogFilter filter) {
            return List.of();
        }
    };

    /** Контекст із заданою дією для всіх конфліктів ({@code null} — скасувати). */
    OperationContext context(ConflictAction action) {
        return new OperationContext(7, 1, messages::add, logDao, (source, existing) -> {
            conflicts.add(Path.of(source.path()));
            return action;
        }, Clock.systemUTC(), Duration.ZERO);
    }

    /** Контекст, що скасовує операцію, щойно клієнт побачить перші скопійовані байти. */
    OperationContext cancellingAfterFirstBytes(ConflictAction action) {
        OperationContext[] self = new OperationContext[1];
        self[0] = new OperationContext(7, 1, message -> {
            messages.add(message);
            if (message instanceof ProgressResponse p && p.processedBytes() > 0) {
                self[0].cancel();
            }
        }, logDao, (source, existing) -> action, Clock.systemUTC(), Duration.ZERO);
        return self[0];
    }

    OperationContext context() {
        return context(ConflictAction.SKIP);
    }

    List<ProgressResponse> progress() {
        return messages.stream().filter(m -> m instanceof ProgressResponse).map(m -> (ProgressResponse) m).toList();
    }

    static Path write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }
}
