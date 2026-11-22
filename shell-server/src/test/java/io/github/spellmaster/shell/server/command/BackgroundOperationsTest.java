package io.github.spellmaster.shell.server.command;

import io.github.spellmaster.shell.common.model.LogEntry;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.protocol.message.CancelRequest;
import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictDecision;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.ContinueRequest;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.FailureResponse;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.account.UserAccounts;
import io.github.spellmaster.shell.server.dao.LogFilter;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Фонові операції через справжній сервер і сокет. Операція, що чекає на рішення про конфлікт,
 * гарантовано ще виконується, тому тести не залежать від швидкості диска.
 */
class BackgroundOperationsTest {

    @TempDir
    Path tmp;
    private Path src;
    private Path dst;
    private ShellServer server;
    private SessionOperations operations;
    private JdbcOperationLogDao log;
    private long userId;
    private TestClient client;

    @BeforeEach
    void setUp() throws IOException {
        Database db = Database.open(tmp.resolve("shell.db"));
        UserAccounts accounts = new UserAccounts(new JdbcUserDao(db), new PasswordHasher(1_000));
        userId = accounts.addUser("admin", "secret1".toCharArray()).id();
        log = new JdbcOperationLogDao(db);
        operations = new SessionOperations(log);
        server = new ShellServer(0, accounts,
                new CommandProcessor(new FileSystemService(), new JdbcBookmarkDao(db), log, operations));
        server.start();

        src = Files.createDirectory(tmp.resolve("Джерело"));
        dst = Files.createDirectory(tmp.resolve("Призначення"));
        for (String name : List.of("a", "b", "c", "d")) {
            Files.writeString(src.resolve(name), "нове " + name);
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
    void userDecidesEachConflict() throws IOException {
        existing("a", "b");
        long id = command("copy a b c \"" + dst + "\"");
        assertEquals(src.resolve("a").toString(), conflict(id).source().path());
        decide(id, ConflictAction.REPLACE, false);
        assertEquals(src.resolve("b").toString(), conflict(id).source().path());
        decide(id, ConflictAction.RENAME, false);

        assertEquals(OperationState.COMPLETED, result(id).state());
        assertEquals("нове a", read("a"));
        assertEquals("старе b", read("b"));
        assertEquals("нове b", read("b (2)"));
        assertEquals("нове c", read("c"));
    }

    @Test
    void decisionForAllIsAskedOnce() throws IOException {
        existing("a", "b", "c");
        long id = command("copy a b c d \"" + dst + "\"");
        conflict(id);
        decide(id, ConflictAction.SKIP, true);

        OperationResponse r = result(id);  // ще одне запитання було б тут помилкою
        assertEquals(OperationState.COMPLETED, r.state());
        assertEquals("старе c", read("c"));
        assertEquals("нове d", read("d"));
        assertTrue(r.message().contains("пропущено 3 об’єкти"), r.message());
    }

    @Test
    void cancelKeepsProcessedObjects() throws IOException {
        existing("b");
        long id = command("copy a b c \"" + dst + "\"");
        conflict(id);
        client.send(new CancelRequest(client.nextId(), id));

        OperationResponse r = result(id);
        assertEquals(OperationState.CANCELLED, r.state());
        assertEquals(1, r.processed());
        assertEquals("нове a", read("a"));
        assertEquals("старе b", read("b"));
        assertFalse(Files.exists(dst.resolve("c")));
        assertEquals(OperationState.CANCELLED, logged().getFirst().result());
    }

    @Test
    void connectionServesOtherRequestsWhileOperationWaits() throws IOException {
        existing("a");
        long waiting = command("copy a \"" + dst + "\"");
        conflict(waiting);

        long listing = command("dir");
        assertEquals(listing, assertInstanceOf(DirectoryResponse.class, client.receive()).requestId());
        long second = command("mkdir Архів");
        assertEquals(OperationState.COMPLETED, result(second).state(), "друга операція не чекає на першу");

        decide(waiting, ConflictAction.SKIP, false);
        assertEquals(OperationState.COMPLETED, result(waiting).state());
    }

    @Test
    void otherConnectionCannotControlOperation() throws IOException {
        existing("a");
        long id = command("copy a \"" + dst + "\"");
        conflict(id);
        try (TestClient other = new TestClient(server.port())) {
            other.login("admin", "secret1");
            other.send(new ConflictDecision(20, id, ConflictAction.REPLACE, false));
            assertEquals(20, assertInstanceOf(ErrorResponse.class, other.receive()).requestId());
            other.send(new CancelRequest(21, id));
            assertEquals(21, assertInstanceOf(ErrorResponse.class, other.receive()).requestId());
        }
        decide(id, ConflictAction.SKIP, false);
        assertEquals(OperationState.COMPLETED, result(id).state());
        assertEquals("старе a", read("a"));
    }

    @Test
    void controlRequestsWithoutOperationAreRefused() throws IOException {
        long id = command("copy a \"" + dst + "\"");
        assertEquals(OperationState.COMPLETED, result(id).state());

        client.send(new CancelRequest(30, id));
        ErrorResponse cancel = assertInstanceOf(ErrorResponse.class, client.receive());
        assertEquals(30, cancel.requestId());
        assertEquals(ErrorCode.INVALID_ARGUMENT, cancel.code());
        client.send(new ConflictDecision(31, id, ConflictAction.SKIP, false));
        assertEquals(31, assertInstanceOf(ErrorResponse.class, client.receive()).requestId());
    }

    @Test
    void requestNumberOfRunningOperationCannotBeReused() throws IOException {
        existing("a");
        long id = command("copy a \"" + dst + "\"");
        conflict(id);
        client.send(new CommandRequest(id, "mkdir Інший", src.toString()));
        assertTrue(assertInstanceOf(ErrorResponse.class, client.receive()).message().contains("уже виконується"));
        assertFalse(Files.exists(src.resolve("Інший")));
        client.send(new CancelRequest(client.nextId(), id));
        assertEquals(OperationState.CANCELLED, result(id).state());
    }

    @Test
    void invalidDecisionDoesNotAnswerConflict() throws IOException {
        existing("a");
        long id = command("copy a \"" + dst + "\"");
        conflict(id);
        client.sendRaw("{\"type\":\"conflict-decision\",\"id\":40,\"targetId\":" + id + "}");
        assertEquals(ErrorCode.BAD_MESSAGE, assertInstanceOf(ErrorResponse.class, client.receive()).code());
        decide(id, ConflictAction.SKIP, false);
        assertEquals(OperationState.COMPLETED, result(id).state());
    }

    @Test
    void disconnectCancelsOperationsOfSession() throws Exception {
        existing("b");
        long id = command("copy a b c \"" + dst + "\"");
        conflict(id);
        client.close();

        long deadline = System.currentTimeMillis() + 5_000;
        while (logged().isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertEquals(List.of(OperationState.CANCELLED), logged().stream().map(LogEntry::result).toList());
        assertEquals("старе b", read("b"));
        assertFalse(Files.exists(dst.resolve("c")));
    }

    @Test
    void stoppingServerWaitsUntilCancelledOperationsAreLogged() throws IOException {
        existing("a");
        long id = command("copy a \"" + dst + "\"");
        conflict(id);
        server.close();
        operations.close();
        assertEquals(List.of(OperationState.CANCELLED), logged().stream().map(LogEntry::result).toList());
    }

    @Test
    void operationWaitsAfterFailureUntilContinue() throws IOException {
        long id = copyOntoDirectories("a", "b");
        assertEquals(src.resolve("a").toString(), failure(id).failure().path());

        long listing = command("dir");
        assertEquals(listing, assertInstanceOf(DirectoryResponse.class, client.receive()).requestId());

        proceed(id, false);
        assertEquals(src.resolve("b").toString(), failure(id).failure().path(), "наступна помилка — нова пауза");
        proceed(id, false);
        OperationResponse r = result(id);
        assertEquals(OperationState.FAILED, r.state());
        assertEquals(2, r.failures().size());
        assertEquals("нове d", read("d"));
    }

    @Test
    void continueForAllErrorsIsAskedOnce() throws IOException {
        long id = copyOntoDirectories("a", "b", "c");
        failure(id);
        proceed(id, true);
        assertEquals(3, result(id).failures().size());
        assertEquals("нове d", read("d"));
    }

    @Test
    void cancelDuringPauseStopsOperation() throws IOException {
        long id = copyOntoDirectories("a");
        failure(id);
        client.send(new CancelRequest(client.nextId(), id));
        assertEquals(OperationState.CANCELLED, result(id).state());
        assertFalse(Files.exists(dst.resolve("d")));
        assertEquals(OperationState.CANCELLED, logged().getFirst().result());
    }

    @Test
    void disconnectDuringPauseCancelsOperation() throws Exception {
        long id = copyOntoDirectories("a");
        failure(id);
        client.close();

        long deadline = System.currentTimeMillis() + 5_000;
        while (logged().isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertEquals(List.of(OperationState.CANCELLED), logged().stream().map(LogEntry::result).toList());
        assertFalse(Files.exists(dst.resolve("d")));
    }

    @Test
    void stoppingServerReleasesPausedOperation() throws IOException {
        long id = copyOntoDirectories("a");
        failure(id);
        server.close();
        operations.close();
        assertEquals(List.of(OperationState.CANCELLED), logged().stream().map(LogEntry::result).toList());
    }

    @Test
    void continueIsAcceptedOnlyByPausedOperationOfSameConnection() throws IOException {
        existing("a");
        long waiting = command("copy a \"" + dst + "\"");
        conflict(waiting);
        client.send(new ContinueRequest(50, waiting, true));
        assertEquals(50, assertInstanceOf(ErrorResponse.class, client.receive()).requestId(), "це конфлікт, а не пауза");
        decide(waiting, ConflictAction.SKIP, false);
        assertEquals(OperationState.COMPLETED, result(waiting).state());

        long paused = copyOntoDirectories("b");
        failure(paused);
        client.send(new ConflictDecision(51, paused, ConflictAction.SKIP, false));
        assertEquals(51, assertInstanceOf(ErrorResponse.class, client.receive()).requestId(), "це пауза, а не конфлікт");
        try (TestClient other = new TestClient(server.port())) {
            other.login("admin", "secret1");
            other.send(new ContinueRequest(52, paused, false));
            assertEquals(52, assertInstanceOf(ErrorResponse.class, other.receive()).requestId());
        }
        proceed(paused, false);
        assertEquals(OperationState.FAILED, result(paused).state());
    }

    /** Копіює названі файли й d; замість файлів у призначенні каталоги, тож їх заміна — помилка. */
    private long copyOntoDirectories(String... names) throws IOException {
        for (String name : names) {
            Files.createDirectory(dst.resolve(name));
        }
        long id = command("copy " + String.join(" ", names) + " d \"" + dst + "\"");
        conflict(id);
        decide(id, ConflictAction.REPLACE, true);
        return id;
    }

    private void proceed(long id, boolean all) throws IOException {
        client.send(new ContinueRequest(client.nextId(), id, all));
    }

    private FailureResponse failure(long id) throws IOException {
        return assertInstanceOf(FailureResponse.class, next(id));
    }

    private void existing(String... names) throws IOException {
        for (String name : names) {
            Files.writeString(dst.resolve(name), "старе " + name);
        }
    }

    private String read(String name) throws IOException {
        return Files.readString(dst.resolve(name));
    }

    private List<LogEntry> logged() {
        return log.find(userId, LogFilter.latest());
    }

    private long command(String command) throws IOException {
        long id = client.nextId();
        client.send(new CommandRequest(id, command, src.toString()));
        return id;
    }

    private void decide(long id, ConflictAction action, boolean all) throws IOException {
        client.send(new ConflictDecision(client.nextId(), id, action, all));
    }

    private ConflictResponse conflict(long id) throws IOException {
        return assertInstanceOf(ConflictResponse.class, next(id));
    }

    private OperationResponse result(long id) throws IOException {
        return assertInstanceOf(OperationResponse.class, next(id));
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
}
