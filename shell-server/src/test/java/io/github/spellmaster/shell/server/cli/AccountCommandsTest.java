package io.github.spellmaster.shell.server.cli;

import io.github.spellmaster.shell.server.account.UserAccounts;
import io.github.spellmaster.shell.server.dao.jdbc.JdbcUserDao;
import io.github.spellmaster.shell.server.db.Database;
import io.github.spellmaster.shell.server.security.PasswordHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountCommandsTest {

    @TempDir
    Path dir;
    private UserAccounts accounts;
    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private final PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8);

    @BeforeEach
    void setUp() {
        accounts = new UserAccounts(new JdbcUserDao(Database.open(dir.resolve("shell.db"))), new PasswordHasher(1_000));
    }

    /** Імітація введення паролів: повертає задані рядки по черзі. */
    private static PasswordReader typed(String... inputs) {
        Deque<String> queue = new ArrayDeque<>(java.util.List.of(inputs));
        return prompt -> queue.isEmpty() ? null : queue.poll().toCharArray();
    }

    private String output() {
        return buffer.toString(StandardCharsets.UTF_8);
    }

    @Test
    void addUserAsksPasswordTwice() {
        int code = new AccountCommands(accounts, typed("secret1", "secret1"), out)
                .run(CommandLine.Action.ADD_USER, "admin");
        assertEquals(0, code);
        assertTrue(output().contains("Створено користувача «admin»"), output());
        assertTrue(accounts.authenticate("admin", "secret1".toCharArray()).isPresent());
    }

    @Test
    void mismatchedPasswordsCreateNothing() {
        int code = new AccountCommands(accounts, typed("secret1", "secret2"), out)
                .run(CommandLine.Action.ADD_USER, "admin");
        assertEquals(1, code);
        assertTrue(output().contains("паролі не збігаються"), output());
        assertEquals(0, accounts.count());
    }

    @Test
    void endOfInputIsAnError() {
        assertEquals(1, new AccountCommands(accounts, typed(), out).run(CommandLine.Action.ADD_USER, "admin"));
        assertEquals(0, accounts.count());
    }

    @Test
    void validationErrorsArePrinted() {
        int code = new AccountCommands(accounts, typed("123", "123"), out).run(CommandLine.Action.ADD_USER, "admin");
        assertEquals(1, code);
        assertTrue(output().startsWith("Помилка: Пароль має містити"), output());
    }

    @Test
    void listChangeAndDelete() {
        AccountCommands commands = new AccountCommands(accounts, typed("secret1", "secret1", "newpass1", "newpass1"), out);
        assertEquals(0, commands.run(CommandLine.Action.LIST_USERS, null));
        assertTrue(output().contains("Користувачів немає"), output());

        assertEquals(0, commands.run(CommandLine.Action.ADD_USER, "admin"));
        assertEquals(0, commands.run(CommandLine.Action.LIST_USERS, null));
        assertTrue(output().contains("Користувачі (1):") && output().contains("admin"), output());

        assertEquals(0, commands.run(CommandLine.Action.CHANGE_PASSWORD, "admin"));
        assertTrue(accounts.authenticate("admin", "newpass1".toCharArray()).isPresent());

        assertEquals(0, commands.run(CommandLine.Action.DELETE_USER, "admin"));
        assertEquals(1, commands.run(CommandLine.Action.DELETE_USER, "admin"));
        assertTrue(output().contains("Користувача «admin» не знайдено"), output());
    }
}
