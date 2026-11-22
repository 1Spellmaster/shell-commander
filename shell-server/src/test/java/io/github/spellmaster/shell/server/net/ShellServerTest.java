package io.github.spellmaster.shell.server.net;

import io.github.spellmaster.shell.common.protocol.Protocol;
import io.github.spellmaster.shell.common.protocol.message.CancelRequest;
import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.LoginResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.common.protocol.message.TextResponse;
import io.github.spellmaster.shell.server.account.UserAccounts;
import io.github.spellmaster.shell.server.dao.jdbc.JdbcUserDao;
import io.github.spellmaster.shell.server.db.Database;
import io.github.spellmaster.shell.server.security.PasswordHasher;
import jdk.net.ExtendedSocketOptions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShellServerTest {

    @TempDir
    Path dir;
    private ShellServer server;
    /** Сеанси, у яких обробник отримував запити, і закриті сеанси. */
    private final Set<String> handledBy = ConcurrentHashMap.newKeySet();
    private final Set<Long> closedSessions = ConcurrentHashMap.newKeySet();

    /** Тестовий обробник: на команду відповідає текстом з іменем користувача. */
    private final RequestHandler echo = new RequestHandler() {
        @Override
        public void handle(Session session, ClientMessage request) throws IOException {
            handledBy.add(session.user().login());
            if (request instanceof CommandRequest c && c.command().equals("crash")) {
                throw new IllegalStateException("тестовий збій");
            }
            session.send(new TextResponse(request.id(), session.user().login() + ": " + request));
        }

        @Override
        public void sessionClosed(Session session) {
            closedSessions.add(session.id());
        }
    };

    @BeforeEach
    void setUp() throws IOException {
        UserAccounts accounts = new UserAccounts(new JdbcUserDao(Database.open(dir.resolve("shell.db"))),
                new PasswordHasher(1_000));
        accounts.addUser("admin", "secret1".toCharArray());
        accounts.addUser("Марія", "secret2".toCharArray());
        server = new ShellServer(0, accounts, echo);
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void loginWithCorrectPassword() throws IOException {
        try (TestClient c = new TestClient(server.port())) {
            assertEquals(new LoginResponse(1, "admin"), c.login("ADMIN", "secret1"));
            c.send(new CommandRequest(c.nextId(), "dir"));
            TextResponse r = assertInstanceOf(TextResponse.class, c.receive());
            assertEquals(2, r.requestId());
            assertTrue(r.text().startsWith("admin: "), r.text());
        }
    }

    @Test
    void wrongPasswordOrUnknownUserIsRejected() throws IOException {
        try (TestClient c = new TestClient(server.port())) {
            ErrorResponse wrong = assertInstanceOf(ErrorResponse.class, c.login("admin", "wrong"));
            assertEquals(ErrorCode.AUTH_FAILED, wrong.code());
            ErrorResponse unknown = assertInstanceOf(ErrorResponse.class, c.login("ghost", "secret1"));
            assertEquals(ErrorCode.AUTH_FAILED, unknown.code());
            assertEquals(wrong.message(), unknown.message(), "відповідь не підказує, чи існує логін");
            assertInstanceOf(LoginResponse.class, c.login("admin", "secret1"), "після помилки можна увійти");
        }
    }

    @Test
    void requestsBeforeLoginAreRefused() throws IOException {
        try (TestClient c = new TestClient(server.port())) {
            c.send(new CommandRequest(7, "dir"));
            ErrorResponse e = assertInstanceOf(ErrorResponse.class, c.receive());
            assertEquals(7, e.requestId());
            assertEquals(ErrorCode.NOT_AUTHENTICATED, e.code());
            c.send(new CancelRequest(8, 7));
            assertEquals(ErrorCode.NOT_AUTHENTICATED, ((ErrorResponse) c.receive()).code());
            assertTrue(handledBy.isEmpty(), "обробник не викликався");
        }
    }

    @Test
    void tooManyFailedLoginsCloseConnection() throws IOException {
        try (TestClient c = new TestClient(server.port())) {
            for (int i = 1; i < ClientConnection.MAX_FAILED_LOGINS; i++) {
                assertEquals(ErrorCode.AUTH_FAILED, ((ErrorResponse) c.login("admin", "bad" + i)).code());
            }
            ErrorResponse last = (ErrorResponse) c.login("admin", "bad-last");
            assertTrue(last.message().contains("з'єднання закрито"), last.message());
            assertNull(c.receive(), "сервер закрив з'єднання");
        }
    }

    @Test
    void invalidMessageGetsErrorButConnectionStays() throws IOException {
        try (TestClient c = new TestClient(server.port())) {
            c.sendRaw("це не JSON");
            ErrorResponse e = assertInstanceOf(ErrorResponse.class, c.receive());
            assertEquals(ErrorCode.BAD_MESSAGE, e.code());
            c.sendRaw("{\"type\":\"login-ok\",\"requestId\":1,\"login\":\"admin\"}");
            assertEquals(ErrorCode.BAD_MESSAGE, ((ErrorResponse) c.receive()).code());
            assertInstanceOf(LoginResponse.class, c.login("admin", "secret1"));
        }
    }

    @Test
    void handlerFailureBecomesInternalError() throws IOException {
        try (TestClient c = new TestClient(server.port())) {
            c.login("admin", "secret1");
            c.send(new CommandRequest(c.nextId(), "crash"));
            assertEquals(ErrorCode.INTERNAL_ERROR, ((ErrorResponse) c.receive()).code());
            c.send(new CommandRequest(c.nextId(), "dir"));
            assertInstanceOf(TextResponse.class, c.receive(), "з'єднання працює далі");
        }
    }

    @Test
    void secondLoginInSameConnectionIsRefused() throws IOException {
        try (TestClient c = new TestClient(server.port())) {
            c.login("admin", "secret1");
            ErrorResponse e = assertInstanceOf(ErrorResponse.class, c.login("Марія", "secret2"));
            assertEquals(ErrorCode.INVALID_ARGUMENT, e.code());
        }
    }

    @Test
    void servesManyClientsAtOnce() throws Exception {
        int clients = 20;
        CountDownLatch allLoggedIn = new CountDownLatch(clients);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(clients);
        List<Future<String>> results = new ArrayList<>();
        for (int i = 0; i < clients; i++) {
            boolean maria = i % 2 == 0;
            results.add(pool.submit(() -> {
                try (TestClient c = new TestClient(server.port())) {
                    ServerMessage login = maria ? c.login("марія", "secret2") : c.login("admin", "secret1");
                    allLoggedIn.countDown();
                    release.await(5, TimeUnit.SECONDS);  // усі клієнти підключені одночасно
                    c.send(new CommandRequest(c.nextId(), "dir"));
                    return ((LoginResponse) login).login() + "|" + ((TextResponse) c.receive()).text();
                }
            }));
        }
        assertTrue(allLoggedIn.await(10, TimeUnit.SECONDS));
        assertEquals(clients, server.sessionCount());
        release.countDown();
        for (int i = 0; i < clients; i++) {
            String r = results.get(i).get(10, TimeUnit.SECONDS);
            String login = i % 2 == 0 ? "Марія" : "admin";
            assertTrue(r.startsWith(login + "|" + login + ": "), r);
        }
        pool.shutdown();
        assertEquals(Set.of("admin", "Марія"), handledBy);
    }

    @Test
    void closedConnectionsAreForgottenAndHandlerNotified() throws Exception {
        try (TestClient c = new TestClient(server.port())) {
            c.login("admin", "secret1");
        }
        long deadline = System.currentTimeMillis() + 5_000;
        while (server.connectionCount() > 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertEquals(0, server.connectionCount());
        assertEquals(1, closedSessions.size());
    }

    @Test
    void longLineBeforeLoginIsRefusedButAcceptedAfter() throws IOException {
        String text = "x".repeat(ClientConnection.MAX_LENGTH_BEFORE_LOGIN + 10);
        try (TestClient c = new TestClient(server.port())) {
            c.send(new CommandRequest(1, text));
            assertEquals(ErrorCode.BAD_MESSAGE, assertInstanceOf(ErrorResponse.class, c.receive()).code());
            assertInstanceOf(LoginResponse.class, c.login("admin", "secret1"));
            c.send(new CommandRequest(9, text));
            assertEquals(9, assertInstanceOf(TextResponse.class, c.receive()).requestId());
        }
    }

    @Test
    void answerToBadMessageDoesNotRepeatIt() throws IOException {
        try (TestClient c = new TestClient(server.port())) {
            c.sendRaw("{\"type\":\"" + "t".repeat(20_000) + "\"}");
            assertTrue(assertInstanceOf(ErrorResponse.class, c.receive()).message().length() < 400);
        }
    }

    @Test
    void tooLongAnswerBecomesError() throws Exception {
        try (ShellServer big = newServer((session, request) -> session.send(
                new TextResponse(request.id(), "x".repeat(Protocol.MAX_MESSAGE_LENGTH))), Duration.ofSeconds(30));
             TestClient c = new TestClient(big.port())) {
            c.login("admin", "secret1");
            c.send(new CommandRequest(5, "help"));
            ErrorResponse error = assertInstanceOf(ErrorResponse.class, c.receive());
            assertEquals(5, error.requestId());
            assertTrue(error.message().contains("завелика"), error.message());
        }
    }

    @Test
    @Timeout(30)
    void clientThatDoesNotReadIsDisconnected() throws Exception {
        CountDownLatch released = new CountDownLatch(1);
        String megabyte = "x".repeat(1 << 20);
        RequestHandler flood = new RequestHandler() {
            @Override
            public void handle(Session session, ClientMessage request) throws IOException {
                for (int i = 0; i < 256; i++) {
                    session.send(new TextResponse(request.id(), megabyte));
                }
            }

            @Override
            public void sessionClosed(Session session) {
                released.countDown();
            }
        };
        try (ShellServer watched = newServer(flood, Duration.ofMillis(700));
             TestClient c = new TestClient(watched.port())) {
            c.login("admin", "secret1");
            c.send(new CommandRequest(5, "flood"));  // відповідей не читаємо
            assertTrue(released.await(15, TimeUnit.SECONDS), "сеанс клієнта, що не читає, завершено");
        }
    }

    @Test
    @Timeout(30)
    void lostClientIsNotServerFailure() throws Exception {
        List<LogRecord> severe = new CopyOnWriteArrayList<>();
        Handler capture = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel() == Level.SEVERE) {
                    severe.add(record);
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        CountDownLatch closed = new CountDownLatch(1);
        RequestHandler goneClient = new RequestHandler() {
            @Override
            public void handle(Session session, ClientMessage request) {
                throw new UncheckedIOException(new SocketException("Connection reset by peer"));
            }

            @Override
            public void sessionClosed(Session session) {
                closed.countDown();
            }
        };
        Logger logger = Logger.getLogger(ClientConnection.class.getName());
        logger.addHandler(capture);
        try (ShellServer s = newServer(goneClient, Duration.ofSeconds(30)); TestClient c = new TestClient(s.port())) {
            c.login("admin", "secret1");
            c.send(new CommandRequest(5, "dir"));
            assertTrue(closed.await(10, TimeUnit.SECONDS));
            assertNull(c.receive(), "на розрив не відповідають");
            assertEquals(List.of(), severe);
        } finally {
            logger.removeHandler(capture);
        }
    }

    @Test
    void connectionsCheckWhetherPeerIsAlive() throws IOException {
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), server.port())) {
            ShellServer.configure(socket);
            assertTrue(socket.getKeepAlive());
            if (socket.supportedOptions().contains(ExtendedSocketOptions.TCP_KEEPIDLE)) {
                assertEquals(60, socket.getOption(ExtendedSocketOptions.TCP_KEEPIDLE));
            }
        }
    }

    private ShellServer newServer(RequestHandler handler, Duration writeTimeout) throws IOException {
        UserAccounts accounts = new UserAccounts(new JdbcUserDao(Database.open(dir.resolve("shell.db"))),
                new PasswordHasher(1_000));
        ShellServer s = new ShellServer(0, accounts, handler, writeTimeout);
        s.start();
        return s;
    }

    @Test
    void stoppingServerDisconnectsClients() throws IOException {
        try (TestClient c = new TestClient(server.port())) {
            c.login("admin", "secret1");
            server.close();
            assertNull(c.receive(), "з'єднання закрито сервером");
        }
    }
}
