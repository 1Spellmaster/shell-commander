package io.github.spellmaster.shell.server.dao.jdbc;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.server.dao.LogFilter;
import io.github.spellmaster.shell.server.dao.LogRecord;
import io.github.spellmaster.shell.server.dao.User;
import io.github.spellmaster.shell.server.db.Database;
import io.github.spellmaster.shell.server.db.DuplicateKeyException;
import io.github.spellmaster.shell.server.security.PasswordHash;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JdbcUserDaoTest {

    private static final Instant NOW = Instant.parse("2026-11-15T10:00:00.250Z");
    private static final PasswordHash HASH = new PasswordHash("aGFzaA==", "c2FsdA==", 1000);

    @TempDir
    Path dir;
    private Database db;
    private JdbcUserDao users;

    @BeforeEach
    void setUp() {
        db = Database.open(dir.resolve("shell.db"));
        users = new JdbcUserDao(db, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void createsAndFindsUserIgnoringLoginCase() {
        User created = users.create("Admin", HASH);
        assertTrue(created.id() > 0);
        assertEquals(NOW, created.createdAt());

        User found = users.findByLogin("ADMIN").orElseThrow();
        assertEquals(created, found);
        assertEquals(created, users.findById(created.id()).orElseThrow());
        assertTrue(users.findByLogin("nobody").isEmpty());
    }

    @Test
    void loginMustBeUnique() {
        users.create("admin", HASH);
        assertThrows(DuplicateKeyException.class, () -> users.create("ADMIN", HASH));
        assertEquals(1, users.count());
    }

    @Test
    void cyrillicLoginsIgnoreCaseToo() {
        users.create("Марія", HASH);
        assertEquals("Марія", users.findByLogin("марія").orElseThrow().login());
        assertEquals("Марія", users.findByLogin("МАРІЯ").orElseThrow().login());
        assertThrows(DuplicateKeyException.class, () -> users.create("марія", HASH));
    }

    @Test
    void listsUsersInUkrainianAlphabeticalOrder() {
        users.create("Ірина", HASH);
        users.create("zoe", HASH);
        users.create("Євген", HASH);
        users.create("adam", HASH);
        users.create("Андрій", HASH);
        assertEquals(List.of("adam", "zoe", "Андрій", "Євген", "Ірина"),
                users.findAll().stream().map(User::login).toList());
    }

    @Test
    void updatesPassword() {
        User u = users.create("admin", HASH);
        PasswordHash fresh = new PasswordHash("bmV3", "c2FsdDI=", 2000);
        assertTrue(users.updatePassword(u.id(), fresh));
        assertEquals(fresh, users.findById(u.id()).orElseThrow().password());
        assertFalse(users.updatePassword(999, fresh));
    }

    @Test
    void deletingUserRemovesBookmarksAndLog() {
        User u = users.create("admin", HASH);
        User other = users.create("guest", HASH);
        JdbcBookmarkDao bookmarks = new JdbcBookmarkDao(db);
        JdbcOperationLogDao log = new JdbcOperationLogDao(db);
        bookmarks.add(u.id(), "Проєкти", "D:\\Projects");
        bookmarks.add(other.id(), "Temp", "C:\\Temp");
        log.add(u.id(), new LogRecord(NOW, OperationType.MKDIR, null, "D:\\New", OperationState.COMPLETED, null));

        assertTrue(users.delete(u.id()));
        assertFalse(users.delete(u.id()));
        assertTrue(bookmarks.findByUser(u.id()).isEmpty());
        assertTrue(log.find(u.id(), LogFilter.latest()).isEmpty());
        assertEquals(1, bookmarks.findByUser(other.id()).size(), "чужі закладки лишилися");
        assertEquals(1, users.count());
    }
}
