package io.github.spellmaster.shell.server.command;

import io.github.spellmaster.shell.common.model.Bookmark;
import io.github.spellmaster.shell.common.model.DriveInfo;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.LogEntry;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.BookmarksResponse;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.DrivesResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.LogResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.common.protocol.message.TextResponse;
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
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Виконання команд оболонки через справжній сервер і сокет. */
class CommandProcessorTest {

    @TempDir
    Path tmp;
    private Path files;
    private ShellServer server;
    private SessionOperations operations;
    private TestClient client;

    @BeforeEach
    void setUp() throws IOException {
        Database db = Database.open(tmp.resolve("shell.db"));
        UserAccounts accounts = new UserAccounts(new JdbcUserDao(db), new PasswordHasher(1_000));
        accounts.addUser("admin", "secret1".toCharArray());
        operations = new SessionOperations(new JdbcOperationLogDao(db));
        CommandProcessor processor = new CommandProcessor(new FileSystemService(), new JdbcBookmarkDao(db),
                new JdbcOperationLogDao(db), operations);
        server = new ShellServer(0, accounts, processor);
        server.start();

        files = Files.createDirectory(tmp.resolve("Файли"));
        Files.createDirectory(files.resolve("Проєкти"));
        Files.writeString(files.resolve("readme.txt"), "hello");
        Files.writeString(files.resolve("Проєкти").resolve("Main.java"), "class Main {}");

        client = new TestClient(server.port());
        client.login("admin", "secret1");
    }

    @AfterEach
    void tearDown() throws IOException {
        client.close();
        server.close();
        operations.close();
    }

    private ServerMessage run(String command) throws IOException {
        return run(command, null);
    }

    private ServerMessage run(String command, Path directory) throws IOException {
        long id = client.nextId();
        client.send(new CommandRequest(id, command, directory == null ? null : directory.toString()));
        ServerMessage reply = client.receive();
        assertEquals(id, reply.requestId());
        return reply;
    }

    private ErrorResponse error(String command, Path directory, ErrorCode code) throws IOException {
        ErrorResponse e = assertInstanceOf(ErrorResponse.class, run(command, directory));
        assertEquals(code, e.code(), e.message());
        return e;
    }

    private static List<String> names(DirectoryResponse r) {
        return r.entries().stream().map(FileInfo::name).toList();
    }

    @Test
    void cdListsDirectoryWithFoldersFirst() throws IOException {
        DirectoryResponse r = assertInstanceOf(DirectoryResponse.class, run("cd \"" + files + "\""));
        assertEquals(files.toString(), r.path());
        assertEquals(tmp.toString(), r.parent());
        assertEquals(List.of("Проєкти", "readme.txt"), names(r));
        assertEquals(5, r.entries().get(1).size());
    }

    @Test
    void relativePathsUseCurrentDirectory() throws IOException {
        DirectoryResponse sub = assertInstanceOf(DirectoryResponse.class, run("cd Проєкти", files));
        assertEquals(List.of("Main.java"), names(sub));
        DirectoryResponse up = assertInstanceOf(DirectoryResponse.class, run("cd ..", files.resolve("Проєкти")));
        assertEquals(files.toString(), up.path());
        DirectoryResponse current = assertInstanceOf(DirectoryResponse.class, run("dir", files));
        assertEquals(files.toString(), current.path());
        DirectoryResponse root = assertInstanceOf(DirectoryResponse.class, run("cd \\", files));
        assertNull(root.parent());
    }

    @Test
    void driveLetterAloneMeansRoot() throws IOException {
        String drive = tmp.getRoot().toString().substring(0, 2);  // наприклад, «C:»
        DirectoryResponse r = assertInstanceOf(DirectoryResponse.class, run("cd " + drive));
        assertEquals(tmp.getRoot().toString(), r.path());
    }

    @Test
    void drivesIncludeTempDrive() throws IOException {
        DrivesResponse r = assertInstanceOf(DrivesResponse.class, run("drives"));
        assertTrue(r.drives().stream().map(DriveInfo::root).anyMatch(tmp.getRoot().toString()::equalsIgnoreCase));
    }

    @Test
    void errorsAreExplained() throws IOException {
        error("cd \"" + files.resolve("немає") + "\"", null, ErrorCode.NOT_FOUND);
        error("cd readme.txt", files, ErrorCode.INVALID_ARGUMENT);
        ErrorResponse relative = error("cd Проєкти", null, ErrorCode.INVALID_ARGUMENT);
        assertTrue(relative.message().contains("поточний каталог не задано"), relative.message());
        ErrorResponse unknown = error("format C:", null, ErrorCode.SYNTAX_ERROR);
        assertTrue(unknown.message().endsWith("(позиція 1)"), unknown.message());
        error("dir", null, ErrorCode.INVALID_ARGUMENT);
        error("cd C:\\a\\b", Path.of("relative"), ErrorCode.INVALID_ARGUMENT);
    }

    @Test
    void fileOperationsRunAndAreLogged() throws IOException {
        OperationResponse copied = operation("copy readme.txt Проєкти", files);
        assertEquals(OperationState.COMPLETED, copied.state(), copied.message());
        assertEquals("hello", Files.readString(files.resolve("Проєкти").resolve("readme.txt")));

        assertEquals(OperationState.COMPLETED, operation("mkdir Архів", files).state());
        assertEquals(OperationState.COMPLETED, operation("ren readme.txt прочитай.txt", files).state());
        assertEquals(OperationState.COMPLETED, operation("move прочитай.txt Архів", files).state());
        assertTrue(Files.exists(files.resolve("Архів").resolve("прочитай.txt")));
        assertEquals(OperationState.COMPLETED, operation("del Архів", files).state());
        assertTrue(Files.notExists(files.resolve("Архів")));

        OperationResponse failed = operation("copy немає.txt Проєкти", files);
        assertEquals(OperationState.FAILED, failed.state());

        LogResponse log = assertInstanceOf(LogResponse.class, run("log"));
        assertEquals(List.of(OperationType.COPY, OperationType.DELETE, OperationType.MOVE, OperationType.RENAME,
                        OperationType.MKDIR, OperationType.COPY),
                log.entries().stream().map(LogEntry::operation).toList());
        assertEquals("admin", log.entries().getFirst().login());
        assertEquals(OperationState.FAILED, log.entries().getFirst().result());
        assertEquals(1, assertInstanceOf(LogResponse.class, run("log -type del")).entries().size());
    }

    @Test
    void invalidOperationArguments() throws IOException {
        error("find *.txt", null, ErrorCode.INVALID_ARGUMENT);
        ErrorResponse range = error("find *.txt -size 10k..1k", files, ErrorCode.INVALID_ARGUMENT);
        assertEquals("Мінімальний розмір більший за максимальний", range.message());
        error("ren readme.txt a/b.txt", files, ErrorCode.INVALID_ARGUMENT);
    }

    /** Запускає операцію й повертає її результат, пропустивши повідомлення про хід виконання. */
    private OperationResponse operation(String command, Path directory) throws IOException {
        long id = client.nextId();
        client.send(new CommandRequest(id, command, directory.toString()));
        while (true) {
            ServerMessage m = client.receive();
            assertEquals(id, m.requestId());
            if (m instanceof OperationResponse r) {
                return r;
            }
            assertInstanceOf(ProgressResponse.class, m);
        }
    }

    @Test
    void helpListsCommands() throws IOException {
        TextResponse all = assertInstanceOf(TextResponse.class, run("help"));
        assertTrue(all.text().contains("cd <каталог>") && all.text().contains("find <маска>"), all.text());
        TextResponse one = assertInstanceOf(TextResponse.class, run("help md"));
        assertTrue(one.text().startsWith("mkdir <каталог>"), one.text());
        error("help zip", null, ErrorCode.INVALID_ARGUMENT);
    }

    @Test
    void bookmarksLifecycle() throws IOException {
        BookmarksResponse added = assertInstanceOf(BookmarksResponse.class,
                run("bookmark add Проєкти Проєкти", files));
        assertEquals(1, added.bookmarks().size());
        Bookmark b = added.bookmarks().getFirst();
        assertEquals("Проєкти", b.name());
        assertEquals(files.resolve("Проєкти").toString(), b.path());

        assertInstanceOf(BookmarksResponse.class, run("bookmark add тут", files));
        error("bookmark add ПРОЄКТИ", files, ErrorCode.ALREADY_EXISTS);
        error("bookmark add зник \"" + files.resolve("немає") + "\"", null, ErrorCode.NOT_FOUND);

        DirectoryResponse go = assertInstanceOf(DirectoryResponse.class, run("bookmark go проєкти"));
        assertEquals(List.of("Main.java"), names(go));

        BookmarksResponse list = assertInstanceOf(BookmarksResponse.class, run("bookmark"));
        assertEquals(List.of("Проєкти", "тут"), list.bookmarks().stream().map(Bookmark::name).toList());

        BookmarksResponse left = assertInstanceOf(BookmarksResponse.class, run("bookmark del Проєкти"));
        assertEquals(List.of("тут"), left.bookmarks().stream().map(Bookmark::name).toList());
        error("bookmark go Проєкти", null, ErrorCode.NOT_FOUND);
    }

    @Test
    void logCommand() throws IOException {
        LogResponse r = assertInstanceOf(LogResponse.class, run("log -from 01.11.2026 -type copy,del -limit 5"));
        assertTrue(r.entries().isEmpty());
        error("log -from 02.01.2026 -to 01.01.2026", null, ErrorCode.INVALID_ARGUMENT);
        error("log -type zip", null, ErrorCode.INVALID_ARGUMENT);
        error("log -type \",\"", null, ErrorCode.INVALID_ARGUMENT);
        error("log -to +999999999-12-31", null, ErrorCode.INVALID_ARGUMENT);
        error("log -limit 5001", null, ErrorCode.INVALID_ARGUMENT);
        assertInstanceOf(LogResponse.class, run("log -limit 5000"));
    }
}
