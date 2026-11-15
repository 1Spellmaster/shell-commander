package io.github.spellmaster.shell.server.dao.jdbc;

import io.github.spellmaster.shell.common.model.Bookmark;
import io.github.spellmaster.shell.server.db.Database;
import io.github.spellmaster.shell.server.db.DuplicateKeyException;
import io.github.spellmaster.shell.server.security.PasswordHash;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JdbcBookmarkDaoTest {

    @TempDir
    Path dir;
    private JdbcBookmarkDao bookmarks;
    private long alice;
    private long bob;

    @BeforeEach
    void setUp() {
        Database db = Database.open(dir.resolve("shell.db"));
        JdbcUserDao users = new JdbcUserDao(db);
        PasswordHash h = new PasswordHash("aA==", "cw==", 1);
        alice = users.create("alice", h).id();
        bob = users.create("bob", h).id();
        bookmarks = new JdbcBookmarkDao(db);
    }

    @Test
    void addsAndListsBookmarksByName() {
        Bookmark docs = bookmarks.add(alice, "Документи", "C:\\Users\\alice\\Documents");
        bookmarks.add(alice, "Backup", "D:\\Backup");
        bookmarks.add(bob, "Temp", "C:\\Temp");

        List<Bookmark> list = bookmarks.findByUser(alice);
        assertEquals(List.of("Backup", "Документи"), list.stream().map(Bookmark::name).toList());
        assertEquals(docs, list.get(1));
        assertEquals(docs, bookmarks.findByName(alice, "документи").orElseThrow());
        assertTrue(bookmarks.findByName(bob, "Документи").isEmpty());
    }

    @Test
    void nameIsUniquePerUser() {
        bookmarks.add(alice, "Backup", "D:\\Backup");
        assertThrows(DuplicateKeyException.class, () -> bookmarks.add(alice, "backup", "E:\\Backup"));
        bookmarks.add(bob, "Backup", "E:\\Backup");  // в іншого користувача — можна
        assertEquals(1, bookmarks.findByUser(bob).size());
    }

    @Test
    void userCannotDeleteSomeoneElsesBookmark() {
        Bookmark b = bookmarks.add(alice, "Backup", "D:\\Backup");
        assertFalse(bookmarks.delete(bob, b.id()));
        assertEquals(1, bookmarks.findByUser(alice).size());
        assertTrue(bookmarks.delete(alice, b.id()));
        assertTrue(bookmarks.findByUser(alice).isEmpty());
    }
}
