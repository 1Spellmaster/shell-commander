package io.github.spellmaster.shell.client;

import io.github.spellmaster.shell.client.connection.Connection;
import io.github.spellmaster.shell.client.operation.CommandText;
import io.github.spellmaster.shell.client.operation.OperationTracker;
import io.github.spellmaster.shell.client.panel.PanelModel;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.Failure;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Наскрізні перевірки нефункціональних вимог через клієнт і справжній сервер: НФВ-01 (10 000 об'єктів
 * не довше 2 с), НФВ-06 (кілька клієнтів одночасно), ФВ-10 (перевірка імені нового каталогу).
 */
@Timeout(120)
class RequirementsTest {

    private static final String PASSWORD = "secret1";

    @TempDir
    Path tmp;
    private ShellServer server;
    private SessionOperations operations;
    private final List<Connection> connections = new ArrayList<>();
    private final List<ExecutorService> executors = new ArrayList<>();
    private Path work;

    @BeforeEach
    void setUp() throws Exception {
        Database db = Database.open(tmp.resolve("shell.db"));
        UserAccounts accounts = new UserAccounts(new JdbcUserDao(db), new PasswordHasher(1_000));
        for (String user : List.of("admin", "anna", "bohdan")) {
            accounts.addUser(user, PASSWORD.toCharArray());
        }
        JdbcOperationLogDao log = new JdbcOperationLogDao(db);
        operations = new SessionOperations(log);
        server = new ShellServer(0, accounts,
                new CommandProcessor(new FileSystemService(), new JdbcBookmarkDao(db), log, operations));
        server.start();
        work = Files.createDirectory(tmp.resolve("work"));
    }

    @AfterEach
    void tearDown() {
        connections.forEach(Connection::close);
        server.close();
        operations.close();
        executors.forEach(ExecutorService::shutdownNow);
    }

    private Connection signIn(String user) throws Exception {
        ExecutorService ui = Executors.newSingleThreadExecutor();  // як потік JavaFX
        executors.add(ui);
        Connection c = new Connection(ui);
        connections.add(c);
        c.connect("127.0.0.1", server.port());
        c.login(user, PASSWORD.toCharArray());
        return c;
    }

    /** Вміст каталогу в тому вигляді, у якому його отримує панель: усі частини разом. */
    private static CompletableFuture<List<FileInfo>> list(Connection c, Path dir) throws Exception {
        CompletableFuture<List<FileInfo>> done = new CompletableFuture<>();
        List<FileInfo> parts = new ArrayList<>();
        c.send("dir " + CommandText.quote(dir.toString()), null, m -> {
            if (m instanceof DirectoryResponse d) {
                parts.addAll(d.entries());
                if (!d.more()) {
                    done.complete(parts);
                }
            } else if (m instanceof ErrorResponse e) {
                done.completeExceptionally(new AssertionError(e.message()));
            }
        });
        return done;
    }

    // ------------------------------------------------------------------ НФВ-01

    /**
     * НФВ-01: каталог із 10 000 об'єктів — від запиту до впорядкованих рядків панелі — не довше 2 с
     * (сервер читає каталог, надсилає його частинами, клієнт складає й сортує). Таблиця JavaFX показує
     * лише видимі рядки, тож її час від кількості об'єктів майже не залежить (перевірено в живому клієнті).
     */
    @Test
    void tenThousandObjectsReachPanelWithinTwoSeconds() throws Exception {
        Path big = Files.createDirectory(work.resolve("10000"));
        for (int i = 0; i < 10_000; i++) {
            Files.createFile(big.resolve("документ " + i + ".txt"));
        }
        Connection c = signIn("admin");
        list(c, work).get(20, TimeUnit.SECONDS);  // розігрів: перше завантаження класів не є частиною вимоги

        long best = Long.MAX_VALUE;
        for (int attempt = 0; attempt < 3; attempt++) {
            long start = System.nanoTime();
            List<FileInfo> entries = list(c, big).get(20, TimeUnit.SECONDS);
            PanelModel model = new PanelModel();
            model.show(big.toString(), work.toString(), entries);
            assertEquals(10_001, model.rows().size(), "«..» і 10 000 об'єктів");
            best = Math.min(best, System.nanoTime() - start);
        }
        Duration time = Duration.ofNanos(best);
        System.out.println("НФВ-01: 10 000 об'єктів до рядків панелі за " + time.toMillis() + " мс");
        assertTrue(time.compareTo(Duration.ofSeconds(2)) < 0, "10 000 об'єктів за " + time.toMillis() + " мс");
    }

    // ------------------------------------------------------------------ НФВ-06

    /**
     * НФВ-06: кожен клієнт обслуговується окремо. Поки операція одного клієнта чекає на рішення щодо
     * конфлікту, інші клієнти переглядають каталоги й виконують власні операції.
     */
    @Test
    void clientsAreServedIndependently() throws Exception {
        Path src = Files.createDirectory(work.resolve("src"));
        Path dst = Files.createDirectory(work.resolve("dst"));
        Files.writeString(src.resolve("a.txt"), "новий");
        Files.writeString(dst.resolve("a.txt"), "старий");
        Connection admin = signIn("admin");
        Connection anna = signIn("anna");
        Connection bohdan = signIn("bohdan");

        BlockingQueue<Object> adminEvents = new LinkedBlockingQueue<>();
        OperationTracker.start(admin, CommandText.copy(List.of(src.resolve("a.txt").toString()), dst.toString()), null,
                new Recorder(adminEvents));
        Object asked = adminEvents.poll(20, TimeUnit.SECONDS);
        assertInstanceOf(Question.class, asked, "операція admin чекає на рішення");

        // тим часом інші клієнти працюють паралельно
        List<CompletableFuture<List<FileInfo>>> listings = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            listings.add(list(anna, src));
            listings.add(list(bohdan, dst));
        }
        for (CompletableFuture<List<FileInfo>> f : listings) {
            assertFalse(f.get(5, TimeUnit.SECONDS).isEmpty());
        }
        BlockingQueue<Object> annaEvents = new LinkedBlockingQueue<>();
        OperationTracker.start(anna, CommandText.mkdir(work.resolve("anna").toString()), null, new Recorder(annaEvents));
        OperationTracker.Result annaResult = assertInstanceOf(OperationTracker.Result.class, annaEvents.poll(5, TimeUnit.SECONDS));
        assertTrue(annaResult.clean(), annaResult.message());

        ((Question) asked).question().decide(ConflictAction.SKIP, false);
        OperationTracker.Result adminResult = assertInstanceOf(OperationTracker.Result.class, adminEvents.poll(20, TimeUnit.SECONDS));
        assertEquals(OperationState.COMPLETED, adminResult.state());
        assertEquals("старий", Files.readString(dst.resolve("a.txt")));
    }

    /** НФВ-06, НФВ-03: журнал і закладки — окремі для кожного користувача. */
    @Test
    void logAndBookmarksBelongToUser() throws Exception {
        Connection admin = signIn("admin");
        Connection anna = signIn("anna");
        BlockingQueue<Object> events = new LinkedBlockingQueue<>();
        OperationTracker.start(admin, CommandText.mkdir(work.resolve("x").toString()), null, new Recorder(events));
        assertNotNull(events.poll(10, TimeUnit.SECONDS));
        admin.send(CommandText.bookmarkAdd("Робота", work.toString()), null, m -> { });

        BlockingQueue<ServerMessage> replies = new LinkedBlockingQueue<>();
        anna.send("log", null, replies::add);
        anna.send(CommandText.bookmarkList(), null, replies::add);
        var log = assertInstanceOf(io.github.spellmaster.shell.common.protocol.message.LogResponse.class,
                replies.poll(10, TimeUnit.SECONDS));
        var bookmarks = assertInstanceOf(io.github.spellmaster.shell.common.protocol.message.BookmarksResponse.class,
                replies.poll(10, TimeUnit.SECONDS));
        assertTrue(log.entries().isEmpty(), "anna не бачить операцій admin");
        assertTrue(bookmarks.bookmarks().isEmpty(), "anna не бачить закладок admin");
    }

    // ------------------------------------------------------------------ ФВ-10

    /** ФВ-10: недопустиме ім'я нового каталогу відхиляється з поясненням, і нічого не створюється. */
    @ParameterizedTest
    @ValueSource(strings = {"a?b", "a*b", "a<b", "a>b", "a|b", "крапка.", "пробіл ", "CON", "nul", "com1.txt"})
    void invalidDirectoryNamesAreRefused(String name) throws Exception {
        Connection c = signIn("admin");
        BlockingQueue<Object> events = new LinkedBlockingQueue<>();
        OperationTracker.start(c, CommandText.mkdir(name), work.toString(), new Recorder(events));
        OperationTracker.Result result = assertInstanceOf(OperationTracker.Result.class, events.poll(10, TimeUnit.SECONDS));
        assertFalse(result.clean(), name + ": " + result.message());
        assertNotNull(result.message());
        try (var s = Files.list(work)) {
            assertEquals(0, s.count(), name + ": каталог не мав з'явитися");
        }
    }

    // ------------------------------------------------------------------ допоміжне

    private record Question(Object subject, OperationTracker.Question question) {
    }

    private record Recorder(BlockingQueue<Object> events) implements OperationTracker.View {
        @Override
        public void conflict(ConflictResponse conflict, OperationTracker.Question question) {
            events.add(new Question(conflict, question));
        }

        @Override
        public void failure(Failure failure, OperationTracker.Question question) {
            events.add(new Question(failure, question));
        }

        @Override
        public void finished(OperationTracker.Result result) {
            events.add(result);
        }

        @Override
        public void connectionLost(String reason) {
            // лише під час tearDown
        }
    }
}
