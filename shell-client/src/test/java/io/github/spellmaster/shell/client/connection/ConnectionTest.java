package io.github.spellmaster.shell.client.connection;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.DrivesResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.account.UserAccounts;
import io.github.spellmaster.shell.server.command.CommandProcessor;
import io.github.spellmaster.shell.server.command.SessionOperations;
import io.github.spellmaster.shell.server.dao.jdbc.JdbcBookmarkDao;
import io.github.spellmaster.shell.server.dao.jdbc.JdbcOperationLogDao;
import io.github.spellmaster.shell.server.dao.jdbc.JdbcUserDao;
import io.github.spellmaster.shell.server.db.Database;
import io.github.spellmaster.shell.server.fs.FileSystemService;
import io.github.spellmaster.shell.server.net.ShellServer;
import io.github.spellmaster.shell.server.security.PasswordHasher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Стани з'єднання клієнта (шаблон State) зі справжнім сервером. */
@Timeout(60)
class ConnectionTest {

    private static final String HOST = "127.0.0.1";

    @TempDir
    Path tmp;
    private ShellServer server;
    private SessionOperations operations;
    private final ExecutorService ui = Executors.newSingleThreadExecutor();  // як потік JavaFX
    private Connection connection;
    private final Events events = new Events();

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
        connection = new Connection(ui);
        connection.addListener(events);
    }

    @AfterEach
    void tearDown() {
        connection.close();
        server.close();
        operations.close();
        ui.shutdownNow();
    }

    @Test
    void withoutConnectionNothingIsSent() {
        assertEquals(ConnectionStatus.DISCONNECTED, connection.status());
        ConnectionException login = assertThrows(ConnectionException.class,
                () -> connection.login("admin", "secret1".toCharArray()));
        assertEquals("Немає з'єднання із сервером", login.getMessage());
        assertThrows(ConnectionException.class, () -> connection.send("drives", null, new Recorder()));
        assertThrows(ConnectionException.class, () -> connection.cancel(1));
        assertNull(connection.server());
    }

    @Test
    void connectThenLoginGoesThroughAllStates() throws Exception {
        connection.connect(HOST, server.port());
        assertEquals(ConnectionStatus.CONNECTED, connection.status());
        assertEquals(HOST + ":" + server.port(), connection.server());

        assertEquals("admin", connection.login("ADMIN", "secret1".toCharArray()));

        assertEquals(ConnectionStatus.AUTHENTICATED, connection.status());
        assertEquals("admin", connection.user());
        events.awaitStatus(ConnectionStatus.AUTHENTICATED);
        assertEquals(List.of(ConnectionStatus.CONNECTED, ConnectionStatus.AUTHENTICATED), events.statuses);
    }

    @Test
    void commandsBeforeLoginAreNotSent() throws Exception {
        connection.connect(HOST, server.port());

        ConnectionException e = assertThrows(ConnectionException.class,
                () -> connection.send("drives", null, new Recorder()));

        assertEquals("Спершу потрібно увійти в систему", e.getMessage());
        assertEquals(0, server.sessionCount());
    }

    @Test
    void wrongPasswordKeepsConnectionForAnotherTry() throws Exception {
        connection.connect(HOST, server.port());
        char[] wrong = "wrong-1".toCharArray();

        ConnectionException e = assertThrows(ConnectionException.class, () -> connection.login("admin", wrong));

        assertEquals(ErrorCode.AUTH_FAILED, e.code());
        assertEquals(ConnectionStatus.CONNECTED, connection.status());
        assertEquals("\0".repeat(7), new String(wrong), "пароль стерто з пам'яті");
        assertEquals("admin", connection.login("admin", "secret1".toCharArray()));
    }

    @Test
    void tooManyWrongPasswordsEndConnection() throws Exception {
        connection.connect(HOST, server.port());
        ConnectionException last = null;
        for (int i = 0; i < 5; i++) {
            last = assertThrows(ConnectionException.class, () -> connection.login("admin", "wrong".toCharArray()));
        }

        assertTrue(last.getMessage().contains("Забагато"), last.getMessage());
        assertEquals("Сервер закрив з'єднання", events.lost.poll(10, TimeUnit.SECONDS));
        assertEquals(ConnectionStatus.DISCONNECTED, connection.status());
    }

    @Test
    void secondConnectAndSecondLoginAreRefused() throws Exception {
        signIn();
        assertThrows(ConnectionException.class, () -> connection.connect(HOST, server.port()));
        assertEquals("Вхід уже виконано",
                assertThrows(ConnectionException.class, () -> connection.login("admin", "secret1".toCharArray()))
                        .getMessage());
    }

    @Test
    void eachRequestGetsItsOwnAnswers() throws Exception {
        signIn();
        List<Path> dirs = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            dirs.add(Files.createDirectory(tmp.resolve("каталог " + i)));
        }
        ExecutorService senders = Executors.newFixedThreadPool(8);
        List<Future<Recorder>> sent = new ArrayList<>();
        for (Path dir : dirs) {
            sent.add(senders.submit(() -> {
                Recorder r = new Recorder();
                connection.send("dir \"" + dir + "\"", null, r);
                return r;
            }));
        }
        for (int i = 0; i < dirs.size(); i++) {
            DirectoryResponse answer = assertInstanceOf(DirectoryResponse.class, sent.get(i).get().next());
            assertEquals(dirs.get(i).toString(), answer.path());
        }
        senders.shutdown();
    }

    @Test
    void operationIsControlledByItsRequestNumber() throws Exception {
        Path src = Files.createDirectory(tmp.resolve("src"));
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        Files.writeString(src.resolve("a.txt"), "нове");
        Files.writeString(dst.resolve("a.txt"), "старе");
        signIn();
        Recorder copy = new Recorder();

        long id = connection.send("copy a.txt \"" + dst + "\"", src.toString(), copy);
        assertInstanceOf(ConflictResponse.class, copy.nextNotProgress());
        connection.proceed(id, false);  // операція чекає на рішення щодо конфлікту, а не на продовження
        assertInstanceOf(ErrorResponse.class, copy.refused.poll(10, TimeUnit.SECONDS));
        connection.decide(id, ConflictAction.REPLACE, false);

        assertEquals(OperationState.COMPLETED, assertInstanceOf(OperationResponse.class, copy.nextNotProgress()).state());
        assertEquals("нове", Files.readString(dst.resolve("a.txt")));
    }

    @Test
    void stoppedServerIsReportedAndPendingRequestsAreReleased() throws Exception {
        Path src = Files.createDirectory(tmp.resolve("src"));
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        Files.writeString(src.resolve("a.txt"), "нове");
        Files.writeString(dst.resolve("a.txt"), "старе");
        signIn();
        Recorder waiting = new Recorder();
        connection.send("copy a.txt \"" + dst + "\"", src.toString(), waiting);
        assertInstanceOf(ConflictResponse.class, waiting.nextNotProgress());

        server.close();

        assertTrue(events.lost.poll(10, TimeUnit.SECONDS).startsWith("Сервер закрив з'єднання"));
        assertEquals("Сервер закрив з'єднання", waiting.lost.poll(10, TimeUnit.SECONDS));
        assertEquals(ConnectionStatus.DISCONNECTED, connection.status());
        assertNull(connection.user());
        assertThrows(ConnectionException.class, () -> connection.send("drives", null, new Recorder()));
    }

    @Test
    void userDisconnectIsNotReportedAsLoss() throws Exception {
        signIn();
        Recorder waiting = new Recorder();
        Files.writeString(Files.createDirectory(tmp.resolve("dst")).resolve("a.txt"), "старе");
        Files.writeString(tmp.resolve("a.txt"), "нове");
        connection.send("copy a.txt dst", tmp.toString(), waiting);
        assertInstanceOf(ConflictResponse.class, waiting.nextNotProgress());

        connection.disconnect();

        events.awaitStatus(ConnectionStatus.DISCONNECTED);
        assertTrue(waiting.lost.poll(10, TimeUnit.SECONDS) != null, "запит не чекає вічно");
        assertNull(events.lost.poll(500, TimeUnit.MILLISECONDS), "розрив з волі користувача — не втрата");
    }

    @Test
    void canConnectAgainAfterDisconnect() throws Exception {
        signIn();
        connection.disconnect();

        signIn();

        Recorder drives = new Recorder();
        connection.send("drives", null, drives);
        assertInstanceOf(DrivesResponse.class, drives.next());
    }

    @Test
    void unavailableServerIsExplained() throws IOException {
        int closedPort;
        try (ServerSocket s = new ServerSocket(0)) {
            closedPort = s.getLocalPort();
        }
        ConnectionException refused = assertThrows(ConnectionException.class,
                () -> connection.connect(HOST, closedPort));
        assertTrue(refused.getMessage().contains("сервер не запущено"), refused.getMessage());

        ConnectionException unknown = assertThrows(ConnectionException.class,
                () -> connection.connect("no-such-host.invalid", 7007));
        assertEquals("Невідома адреса сервера «no-such-host.invalid»", unknown.getMessage());
        assertEquals(ConnectionStatus.DISCONNECTED, connection.status());
    }

    private void signIn() throws ConnectionException {
        connection.connect(HOST, server.port());
        connection.login("admin", "secret1".toCharArray());
    }

    /** Отримувач відповідей одного запиту. */
    static final class Recorder implements ResponseHandler {
        final BlockingQueue<ServerMessage> messages = new LinkedBlockingQueue<>();
        final BlockingQueue<String> lost = new LinkedBlockingQueue<>();
        final BlockingQueue<ErrorResponse> refused = new LinkedBlockingQueue<>();

        @Override
        public void onMessage(ServerMessage message) {
            messages.add(message);
        }

        @Override
        public void onConnectionLost(String reason) {
            lost.add(reason);
        }

        @Override
        public void onControlRefused(ErrorResponse error) {
            refused.add(error);
        }

        ServerMessage next() throws InterruptedException {
            ServerMessage m = messages.poll(15, TimeUnit.SECONDS);
            assertTrue(m != null, "відповіді немає");
            return m;
        }

        ServerMessage nextNotProgress() throws InterruptedException {
            while (true) {
                ServerMessage m = next();
                if (!(m instanceof io.github.spellmaster.shell.common.protocol.message.ProgressResponse)) {
                    return m;
                }
            }
        }
    }

    /** Події з'єднання. */
    static final class Events implements ConnectionListener {
        final List<ConnectionStatus> statuses = new CopyOnWriteArrayList<>();
        final BlockingQueue<String> lost = new LinkedBlockingQueue<>();

        @Override
        public void statusChanged(ConnectionStatus status) {
            statuses.add(status);
        }

        @Override
        public void connectionLost(String reason) {
            lost.add(reason);
        }

        void awaitStatus(ConnectionStatus status) throws InterruptedException {
            for (int i = 0; i < 500 && (statuses.isEmpty() || statuses.getLast() != status); i++) {
                Thread.sleep(10);
            }
            assertEquals(status, statuses.getLast());
        }
    }
}
