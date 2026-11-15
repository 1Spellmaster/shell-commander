package io.github.spellmaster.shell.server.account;

import io.github.spellmaster.shell.server.dao.User;
import io.github.spellmaster.shell.server.dao.jdbc.JdbcUserDao;
import io.github.spellmaster.shell.server.db.Database;
import io.github.spellmaster.shell.server.security.PasswordHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserAccountsTest {

    @TempDir
    Path dir;
    private JdbcUserDao dao;
    private UserAccounts accounts;

    @BeforeEach
    void setUp() {
        dao = new JdbcUserDao(Database.open(dir.resolve("shell.db")));
        accounts = new UserAccounts(dao, new PasswordHasher(1_000));
    }

    @Test
    void addedUserCanLogIn() {
        accounts.addUser("  admin ", "secret1".toCharArray());
        User user = accounts.authenticate("ADMIN", "secret1".toCharArray()).orElseThrow();
        assertEquals("admin", user.login());
        assertTrue(accounts.authenticate("admin", "secret2".toCharArray()).isEmpty());
        assertTrue(accounts.authenticate("ghost", "secret1".toCharArray()).isEmpty());
        assertTrue(accounts.authenticate(null, "secret1".toCharArray()).isEmpty());
    }

    @Test
    void passwordIsNotStoredInPlainText() {
        accounts.addUser("admin", "secret1".toCharArray());
        User stored = dao.findByLogin("admin").orElseThrow();
        assertTrue(!stored.password().hash().contains("secret1") && !stored.password().salt().isEmpty());
    }

    @Test
    void duplicateLoginIsReported() {
        accounts.addUser("admin", "secret1".toCharArray());
        AccountException e = assertThrows(AccountException.class, () -> accounts.addUser("Admin", "secret2".toCharArray()));
        assertEquals("Користувач «Admin» уже існує", e.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ab", "with space", "slash/name", "abcdefghijklmnopqrstuvwxyz1234567", "semi;colon"})
    void invalidLoginsAreRejected(String login) {
        assertThrows(AccountException.class, () -> accounts.addUser(login, "secret1".toCharArray()));
    }

    @Test
    void cyrillicAndPunctuationLoginsAreAllowed() {
        accounts.addUser("олександр.н", "secret1".toCharArray());
        accounts.addUser("user_2-test", "secret1".toCharArray());
        assertEquals(2, accounts.count());
    }

    @Test
    void shortPasswordIsRejected() {
        AccountException e = assertThrows(AccountException.class, () -> accounts.addUser("admin", "12345".toCharArray()));
        assertTrue(e.getMessage().contains(String.valueOf(UserAccounts.MIN_PASSWORD_LENGTH)));
    }

    @Test
    void changePasswordAndDelete() {
        accounts.addUser("admin", "secret1".toCharArray());
        accounts.changePassword("admin", "newpass1".toCharArray());
        assertTrue(accounts.authenticate("admin", "secret1".toCharArray()).isEmpty());
        assertTrue(accounts.authenticate("admin", "newpass1".toCharArray()).isPresent());

        accounts.deleteUser("ADMIN");
        assertEquals(0, accounts.count());
        assertThrows(AccountException.class, () -> accounts.deleteUser("admin"));
        assertThrows(AccountException.class, () -> accounts.changePassword("admin", "newpass2".toCharArray()));
    }

    @Test
    void outdatedHashIsUpgradedAfterLogin() {
        new UserAccounts(dao, new PasswordHasher(500)).addUser("admin", "secret1".toCharArray());
        assertEquals(500, dao.findByLogin("admin").orElseThrow().password().iterations());

        User user = accounts.authenticate("admin", "secret1".toCharArray()).orElseThrow();
        assertEquals(1_000, user.password().iterations());
        assertEquals(1_000, dao.findByLogin("admin").orElseThrow().password().iterations());
        assertTrue(accounts.authenticate("admin", "secret1".toCharArray()).isPresent());
    }
}
