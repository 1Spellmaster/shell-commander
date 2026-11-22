package io.github.spellmaster.shell.server.command;

import io.github.spellmaster.shell.common.model.Bookmark;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.LogEntry;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.JsonCodec;
import io.github.spellmaster.shell.common.protocol.Protocol;
import io.github.spellmaster.shell.common.protocol.message.BookmarksResponse;
import io.github.spellmaster.shell.common.protocol.message.CancelRequest;
import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.LogResponse;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.SearchResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.account.UserAccounts;
import io.github.spellmaster.shell.server.dao.LogFilter;
import io.github.spellmaster.shell.server.dao.LogRecord;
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
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Пошук (ФВ-11), журнал (ФВ-14) і закладки (ФВ-15) через справжній сервер і сокет. */
@Timeout(60)
class SearchLogBookmarksTest {

    @TempDir
    Path tmp;
    private Path files;
    private ShellServer server;
    private SessionOperations operations;
    private JdbcOperationLogDao log;
    private long adminId;
    private long guestId;
    private TestClient client;

    @BeforeEach
    void setUp() throws IOException {
        Database db = Database.open(tmp.resolve("shell.db"));
        UserAccounts accounts = new UserAccounts(new JdbcUserDao(db), new PasswordHasher(1_000));
        adminId = accounts.addUser("admin", "secret1".toCharArray()).id();
        guestId = accounts.addUser("guest", "secret2".toCharArray()).id();
        log = new JdbcOperationLogDao(db);
        operations = new SessionOperations(log);
        server = new ShellServer(0, accounts,
                new CommandProcessor(new FileSystemService(), new JdbcBookmarkDao(db), log, operations));
        server.start();

        files = Files.createDirectories(tmp.resolve("Мої файли"));
        Files.createDirectory(files.resolve("Вкладені"));
        client = new TestClient(server.port());
        client.login("admin", "secret1");
    }

    @AfterEach
    void tearDown() throws IOException {
        client.close();
        server.close();
        operations.close();
    }

    // ------------------------------------------------------------------ пошук

    @Test
    void findSendsResultsThenSummary() throws IOException {
        Files.writeString(files.resolve("a.txt"), "1");
        Files.writeString(files.resolve("Вкладені").resolve("b.txt"), "2");
        Files.writeString(files.resolve("c.md"), "3");

        Found found = find("find *.txt");

        assertEquals(Set.of("a.txt", "b.txt"), found.names());
        assertEquals(OperationState.COMPLETED, found.result().state());
        assertEquals(OperationType.FIND, found.result().operation());
        assertEquals(2, found.result().processed());
    }

    @Test
    void findUnderstandsAllOptions() throws IOException {
        Path good = sized(files.resolve("good.dat"), 2048, LocalDateTime.of(2026, 3, 11, 0, 30));
        sized(files.resolve("small.dat"), 1023, LocalDateTime.of(2026, 3, 11, 12, 0));
        sized(files.resolve("old.dat"), 2048, LocalDateTime.of(2026, 3, 10, 23, 30));
        sized(files.resolve("Вкладені").resolve("deep.dat"), 2048, LocalDateTime.of(2026, 3, 11, 12, 0));

        // 00:30 за часом сервера — це ще попередня доба за UTC, тож перевіряється й часовий пояс
        Found found = find("find *.dat in \"" + files + "\" -size 1k..2k -date 11.03.2026..11.03.2026 -norec");

        assertEquals(List.of(good.toString()), found.objects().stream().map(FileInfo::path).toList());
    }

    @Test
    void invalidCriteriaDoNotStartSearch() throws IOException {
        for (String command : List.of("find a:b", "find * -size 10k..1k", "find * -date 02.01.2026..01.01.2026",
                "find * -date ..31.02.2026", "find \";\"")) {
            assertEquals(ErrorCode.INVALID_ARGUMENT, assertInstanceOf(ErrorResponse.class, reply(command)).code(),
                    command);
        }
        assertTrue(log.find(adminId, LogFilter.latest()).isEmpty(), "пошук, який не запущено, не записується");
    }

    @Test
    void findIsLoggedWhenResultArrives() throws IOException {
        find("find * -norec");

        List<LogEntry> entries = log("log -type find");

        assertEquals(1, entries.size());
        assertEquals(OperationType.FIND, entries.getFirst().operation());
        assertEquals(files.toString(), entries.getFirst().source());
        assertTrue(entries.getFirst().details().contains("знайдено 1 об’єкт"), entries.getFirst().details());
    }

    /** Системний каталог великий і лише читається, тому до скасування обхід закінчитися не встигає. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void runningSearchCanBeStopped() throws IOException {
        long id = send("find * in \"" + System.getenv("SystemRoot") + "\"");
        List<FileInfo> found = new ArrayList<>();
        while (found.isEmpty()) {
            if (next(id) instanceof SearchResponse part) {
                found.addAll(part.found());
            }
        }
        client.send(new CancelRequest(client.nextId(), id));
        OperationResponse result;
        while (true) {
            ServerMessage message = next(id);
            if (message instanceof SearchResponse part) {
                found.addAll(part.found());
            } else {
                result = assertInstanceOf(OperationResponse.class, message);
                break;
            }
        }

        assertEquals(OperationState.CANCELLED, result.state());
        assertEquals(found.size(), result.processed(), "усе знайдене до зупинки отримано");
        assertEquals(OperationState.CANCELLED, log.find(adminId, LogFilter.latest()).getFirst().result());
    }

    // ------------------------------------------------------------------ журнал

    @Test
    void logPeriodIncludesBothDays() throws IOException {
        logged(adminId, LocalDateTime.of(2026, 3, 9, 23, 59, 59), OperationType.COPY, "до періоду");
        logged(adminId, LocalDateTime.of(2026, 3, 10, 0, 0), OperationType.COPY, "перша мить");
        logged(adminId, LocalDateTime.of(2026, 3, 11, 23, 59, 59), OperationType.MOVE, "остання секунда");
        logged(adminId, LocalDateTime.of(2026, 3, 12, 0, 0), OperationType.MOVE, "після періоду");

        assertEquals(List.of("остання секунда", "перша мить"), details("log -from 10.03.2026 -to 11.03.2026"));
        assertEquals(List.of("після періоду", "остання секунда", "перша мить"), details("log -from 2026-03-10"));
        assertEquals(List.of("до періоду"), details("log -to 09.03.2026"));
    }

    @Test
    void logFiltersCombine() throws IOException {
        logged(adminId, LocalDateTime.of(2026, 3, 1, 10, 0), OperationType.DELETE, "давнє видалення");
        logged(adminId, LocalDateTime.of(2026, 3, 10, 10, 0), OperationType.DELETE, "видалення");
        logged(adminId, LocalDateTime.of(2026, 3, 11, 10, 0), OperationType.FIND, "пошук");
        logged(adminId, LocalDateTime.of(2026, 3, 12, 10, 0), OperationType.COPY, "копіювання");

        assertEquals(List.of("пошук", "видалення"), details("log -type DEL,find -from 05.03.2026"));
        assertEquals(List.of("пошук"), details("log -type del,find -from 05.03.2026 -limit 1"), "лишаються найновіші");
    }

    @Test
    void logShowsOnlyOwnOperations() throws IOException {
        logged(guestId, LocalDateTime.of(2026, 3, 10, 10, 0), OperationType.COPY, "чужа операція");
        logged(adminId, LocalDateTime.of(2026, 3, 10, 11, 0), OperationType.COPY, "своя операція");

        assertEquals(List.of("своя операція"), details("log"));
    }

    @Test
    void largestLogAnswerFitsIntoMessage() {
        String path = "C:\\каталог\\".repeat(30);  // близько 330 символів, риски в JSON подвоюються
        LogEntry entry = new LogEntry(Long.MAX_VALUE, at(LocalDateTime.of(2026, 3, 10, 10, 0)), "admin",
                OperationType.COPY, path.repeat(3), path, OperationState.FAILED, path);

        String json = new JsonCodec().encode(new LogResponse(1, Collections.nCopies(LogFilter.MAX_LIMIT, entry)));

        assertTrue(json.length() < Protocol.MAX_MESSAGE_LENGTH, "символів: " + json.length());
    }

    // ------------------------------------------------------------------ закладки

    @Test
    void bookmarksBelongToUser() throws IOException {
        bookmarks("bookmark add Робота");
        try (TestClient guest = new TestClient(server.port())) {
            guest.login("guest", "secret2");
            guest.send(new CommandRequest(guest.nextId(), "bookmark"));
            assertTrue(assertInstanceOf(BookmarksResponse.class, guest.receive()).bookmarks().isEmpty());
            for (String command : List.of("bookmark go Робота", "bookmark del Робота")) {
                guest.send(new CommandRequest(guest.nextId(), command));
                assertEquals(ErrorCode.NOT_FOUND, assertInstanceOf(ErrorResponse.class, guest.receive()).code());
            }
            guest.send(new CommandRequest(guest.nextId(), "bookmark add Робота", tmp.toString()));
            assertEquals(tmp.toString(), assertInstanceOf(BookmarksResponse.class, guest.receive())
                    .bookmarks().getFirst().path(), "однакові назви в різних користувачів дозволено");
        }
        assertEquals(List.of(files.toString()), bookmarks("bookmark").stream().map(Bookmark::path).toList());
    }

    @Test
    void bookmarksSurviveReconnect() throws IOException {
        bookmarks("bookmark add \"Мої файли\"");
        client.close();
        client = new TestClient(server.port());
        client.login("admin", "secret1");

        assertEquals(List.of("Мої файли"), bookmarks("bookmark").stream().map(Bookmark::name).toList());
        assertEquals(files.toString(),
                assertInstanceOf(DirectoryResponse.class, reply("bookmark go \"мої ФАЙЛИ\"")).path());
    }

    @Test
    void bookmarkOfVanishedDirectoryCanStillBeRemoved() throws IOException {
        bookmarks("bookmark add тимчасова Вкладені");
        Files.delete(files.resolve("Вкладені"));

        assertEquals(ErrorCode.NOT_FOUND, assertInstanceOf(ErrorResponse.class, reply("bookmark go тимчасова")).code());
        assertTrue(bookmarks("bookmark del тимчасова").isEmpty());
    }

    @Test
    void onlyDirectoriesAndDrivesCanBeBookmarked() throws IOException {
        Files.writeString(files.resolve("файл.txt"), "1");
        assertEquals(ErrorCode.INVALID_ARGUMENT,
                assertInstanceOf(ErrorResponse.class, reply("bookmark add ф файл.txt")).code());

        String drive = tmp.getRoot().toString().substring(0, 2);  // наприклад, «C:»
        assertEquals(List.of(tmp.getRoot().toString()),
                bookmarks("bookmark add диск " + drive).stream().map(Bookmark::path).toList());
        assertFalse(assertInstanceOf(DirectoryResponse.class, reply("bookmark go диск")).entries().isEmpty());
    }

    // ------------------------------------------------------------------ допоміжне

    private record Found(List<FileInfo> objects, OperationResponse result) {
        Set<String> names() {
            return objects.stream().map(FileInfo::name).collect(Collectors.toSet());
        }
    }

    private Found find(String command) throws IOException {
        long id = send(command);
        List<FileInfo> objects = new ArrayList<>();
        while (true) {
            ServerMessage message = next(id);
            if (message instanceof SearchResponse part) {
                objects.addAll(part.found());
            } else {
                return new Found(objects, assertInstanceOf(OperationResponse.class, message));
            }
        }
    }

    private long send(String command) throws IOException {
        long id = client.nextId();
        client.send(new CommandRequest(id, command, files.toString()));
        return id;
    }

    private ServerMessage reply(String command) throws IOException {
        return next(send(command));
    }

    /** Наступне повідомлення запиту, крім ходу виконання. */
    private ServerMessage next(long id) throws IOException {
        while (true) {
            ServerMessage message = client.receive();
            if (!(message instanceof ProgressResponse)) {
                assertEquals(id, message.requestId(), String.valueOf(message));
                return message;
            }
        }
    }

    private List<LogEntry> log(String command) throws IOException {
        return assertInstanceOf(LogResponse.class, reply(command)).entries();
    }

    private List<String> details(String command) throws IOException {
        return log(command).stream().map(LogEntry::details).toList();
    }

    private List<Bookmark> bookmarks(String command) throws IOException {
        return assertInstanceOf(BookmarksResponse.class, reply(command)).bookmarks();
    }

    private void logged(long userId, LocalDateTime time, OperationType type, String details) {
        log.add(userId, new LogRecord(at(time), type, files.toString(), null, OperationState.COMPLETED, details));
    }

    private static Path sized(Path file, int size, LocalDateTime modified) throws IOException {
        Files.write(file, new byte[size]);
        Files.setLastModifiedTime(file, FileTime.from(at(modified)));
        return file;
    }

    private static Instant at(LocalDateTime local) {
        return local.atZone(ZoneId.systemDefault()).toInstant();
    }
}
