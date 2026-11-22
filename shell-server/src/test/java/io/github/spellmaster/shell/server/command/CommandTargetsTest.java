package io.github.spellmaster.shell.server.command;

import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.account.UserAccounts;
import io.github.spellmaster.shell.server.dao.jdbc.JdbcBookmarkDao;
import io.github.spellmaster.shell.server.dao.jdbc.JdbcOperationLogDao;
import io.github.spellmaster.shell.server.dao.jdbc.JdbcUserDao;
import io.github.spellmaster.shell.server.db.Database;
import io.github.spellmaster.shell.server.fs.FileSystemService;
import io.github.spellmaster.shell.server.net.ShellServer;
import io.github.spellmaster.shell.server.net.TestClient;
import io.github.spellmaster.shell.server.security.PasswordHasher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * Команда діє саме на той об'єкт, який названо. Для видалення правила ті самі, але перевіряються вони
 * копіюванням і переглядом: помилка в них не має коштувати видаленого каталогу.
 */
class CommandTargetsTest {

    @TempDir
    Path tmp;
    private Path cwd;
    private Path dst;
    private ShellServer server;
    private SessionOperations operations;
    private TestClient client;

    @BeforeEach
    void setUp() throws IOException {
        Database db = Database.open(tmp.resolve("shell.db"));
        UserAccounts accounts = new UserAccounts(new JdbcUserDao(db), new PasswordHasher(1_000));
        accounts.addUser("admin", "secret1".toCharArray());
        JdbcOperationLogDao log = new JdbcOperationLogDao(db);
        operations = new SessionOperations(log);
        server = new ShellServer(0, accounts,
                new CommandProcessor(new FileSystemService(), new JdbcBookmarkDao(db), log, operations));
        server.start();

        cwd = Files.createDirectory(tmp.resolve("поточний"));
        dst = Files.createDirectory(tmp.resolve("призначення"));
        for (String name : List.of("a", " a", "em", "em ", "New", "New　folder")) {
            Files.createDirectory(cwd.resolve(name));
        }
        client = new TestClient(server.port());
        client.login("admin", "secret1");
    }

    @AfterEach
    void tearDown() throws IOException {
        client.close();
        server.close();
        operations.close();
    }

    @Test
    void emptyPathIsNotCurrentDirectory() throws IOException {
        for (String command : List.of("dir \"\"", "dir \" \"", "copy \"\" \"" + dst + "\"", "copy a \"\"")) {
            assertEquals(ErrorCode.INVALID_ARGUMENT, assertInstanceOf(ErrorResponse.class, run(command)).code(), command);
        }
        try (Stream<Path> copied = Files.list(dst)) {
            assertEquals(0, copied.count(), "поточний каталог не скопійовано");
        }
    }

    @Test
    void leadingSpaceIsPartOfName() throws IOException {
        assertEquals(cwd.resolve(" a").toString(), opened("dir \" a\""));
    }

    @Test
    void unicodeSpaceIsPartOfName() throws IOException {
        assertEquals(cwd.resolve("em ").toString(), opened("dir \"em \""));
        assertEquals(cwd.resolve("New　folder").toString(), opened("dir New　folder"));
    }

    @Test
    void currentDirectoryIsTakenLiterally() throws IOException {
        Path current = cwd.resolve("em ");
        client.send(new CommandRequest(client.nextId(), "dir", current.toString()));
        assertEquals(current.toString(), assertInstanceOf(DirectoryResponse.class, client.receive()).path());
    }

    /** Windows мовчки відкидає крапки й пробіли в кінці імені: «a.» і «a » вказали б на каталог «a». */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void namesWindowsWouldChangeAreRefused() throws IOException {
        for (String path : List.of("a.", "\"a \"", "...", "\"" + cwd.resolve("a.") + "\"")) {
            assertEquals(ErrorCode.INVALID_ARGUMENT,
                    assertInstanceOf(ErrorResponse.class, run("dir " + path)).code(), path);
        }
    }

    @Test
    void dotAndDotDotStillWork() throws IOException {
        assertEquals(cwd.toString(), opened("dir ."));
        assertEquals(tmp.toString(), opened("dir .."));
        assertEquals(cwd.toString(), opened("dir a\\.."));
        assertEquals(cwd.resolve("a").toString(), opened("dir a\\"));
    }

    private String opened(String command) throws IOException {
        return assertInstanceOf(DirectoryResponse.class, run(command)).path();
    }

    private ServerMessage run(String command) throws IOException {
        client.send(new CommandRequest(client.nextId(), command, cwd.toString()));
        return client.receive();
    }
}
