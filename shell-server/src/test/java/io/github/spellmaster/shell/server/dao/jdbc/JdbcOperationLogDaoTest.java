package io.github.spellmaster.shell.server.dao.jdbc;

import io.github.spellmaster.shell.common.model.LogEntry;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.server.dao.LogFilter;
import io.github.spellmaster.shell.server.dao.LogRecord;
import io.github.spellmaster.shell.server.db.Database;
import io.github.spellmaster.shell.server.security.PasswordHash;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JdbcOperationLogDaoTest {

    @TempDir
    Path dir;
    private JdbcOperationLogDao log;
    private long alice;
    private long bob;

    private static Instant at(String time) {
        return Instant.parse("2026-11-" + time + "Z");
    }

    @BeforeEach
    void setUp() {
        Database db = Database.open(dir.resolve("shell.db"));
        JdbcUserDao users = new JdbcUserDao(db);
        PasswordHash h = new PasswordHash("aA==", "cw==", 1);
        alice = users.create("alice", h).id();
        bob = users.create("bob", h).id();
        log = new JdbcOperationLogDao(db);

        log.add(alice, new LogRecord(at("10T08:00:00"), OperationType.COPY, "C:\\a.txt", "D:\\", OperationState.COMPLETED, "1 об’єкт"));
        log.add(alice, new LogRecord(at("12T09:00:00"), OperationType.DELETE, "C:\\Temp", null, OperationState.FAILED, "Немає доступу"));
        log.add(alice, new LogRecord(at("14T10:00:00"), OperationType.MKDIR, null, "D:\\New", OperationState.COMPLETED, null));
        log.add(alice, new LogRecord(at("15T11:00:00"), OperationType.COPY, "C:\\b", "E:\\", OperationState.CANCELLED, null));
        log.add(bob, new LogRecord(at("15T12:00:00"), OperationType.COPY, "C:\\x", "C:\\y", OperationState.COMPLETED, null));
    }

    private List<OperationType> types(List<LogEntry> entries) {
        return entries.stream().map(LogEntry::operation).toList();
    }

    @Test
    void addReturnsStoredEntryWithLogin() {
        LogEntry e = log.add(bob, new LogRecord(at("15T13:00:00.123456"), OperationType.RENAME, "C:\\old.txt",
                "C:\\new.txt", OperationState.COMPLETED, "Перейменовано"));
        assertEquals("bob", e.login());
        assertEquals(at("15T13:00:00.123"), e.time(), "мілісекундна точність");
        assertEquals(e, log.find(bob, LogFilter.latest()).getFirst());
    }

    @Test
    void returnsOnlyOwnEntriesNewestFirst() {
        List<LogEntry> entries = log.find(alice, LogFilter.latest());
        assertEquals(List.of(OperationType.COPY, OperationType.MKDIR, OperationType.DELETE, OperationType.COPY),
                types(entries));
        assertEquals(OperationState.CANCELLED, entries.getFirst().result());
        assertEquals(1, log.find(bob, LogFilter.latest()).size());
    }

    @Test
    void filtersByPeriodTypeAndLimit() {
        LogFilter period = new LogFilter(at("12T00:00:00"), at("15T00:00:00"), Set.of(), 100);
        assertEquals(List.of(OperationType.MKDIR, OperationType.DELETE), types(log.find(alice, period)));

        LogFilter copies = new LogFilter(null, null, Set.of(OperationType.COPY), 100);
        assertEquals(2, log.find(alice, copies).size());

        LogFilter copiesAndDeletes = new LogFilter(null, null, Set.of(OperationType.COPY, OperationType.DELETE), 100);
        assertEquals(3, log.find(alice, copiesAndDeletes).size());

        LogFilter last = new LogFilter(null, null, Set.of(), 1);
        assertEquals(List.of(OperationType.COPY), types(log.find(alice, last)));
    }

    @Test
    void filterValidatesArguments() {
        assertThrows(IllegalArgumentException.class, () -> new LogFilter(null, null, Set.of(), 0));
        assertThrows(IllegalArgumentException.class,
                () -> new LogFilter(at("15T00:00:00"), at("14T00:00:00"), Set.of(), 10));
        assertThrows(IllegalArgumentException.class, () -> new LogRecord(at("15T00:00:00"), OperationType.COPY,
                null, null, OperationState.RUNNING, null));
    }
}
