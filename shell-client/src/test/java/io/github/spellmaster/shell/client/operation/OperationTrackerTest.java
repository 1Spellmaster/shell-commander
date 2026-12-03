package io.github.spellmaster.shell.client.operation;

import io.github.spellmaster.shell.client.connection.Connection;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.model.SearchCriteria;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import io.github.spellmaster.shell.common.protocol.message.FailuresResponse;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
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
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Відстеження файлових операцій клієнтом зі справжнім сервером: запитання, відповіді, результат. */
@Timeout(60)
class OperationTrackerTest {

    @TempDir
    Path tmp;
    private ShellServer server;
    private SessionOperations operations;
    private final ExecutorService ui = Executors.newSingleThreadExecutor();  // як потік JavaFX
    private Connection connection;
    private Path work;

    @BeforeEach
    void setUp() throws Exception {
        Database db = Database.open(tmp.resolve("shell.db"));
        UserAccounts accounts = new UserAccounts(new JdbcUserDao(db), new PasswordHasher(1_000));
        accounts.addUser("admin", "secret1".toCharArray());
        JdbcOperationLogDao log = new JdbcOperationLogDao(db);
        operations = new SessionOperations(log);
        server = new ShellServer(0, accounts,
                new CommandProcessor(new FileSystemService(), new JdbcBookmarkDao(db), log, operations));
        server.start();
        connection = new Connection(ui);
        connection.connect("127.0.0.1", server.port());
        connection.login("admin", "secret1".toCharArray());
        work = Files.createDirectory(tmp.resolve("work"));
    }

    @AfterEach
    void tearDown() {
        connection.close();
        server.close();
        operations.close();
        ui.shutdownNow();
    }

    @Test
    void conflictAnsweredOnceWithRename() throws Exception {
        Path src = Files.createDirectory(work.resolve("src"));
        Path dst = Files.createDirectory(work.resolve("dst"));
        Files.writeString(src.resolve("звіт.txt"), "новий");
        Files.writeString(dst.resolve("звіт.txt"), "старий");

        Events events = new Events();
        OperationTracker tracker = OperationTracker.start(connection,
                CommandText.copy(List.of(src.resolve("звіт.txt").toString()), dst.toString()), null, events);
        Asked asked = events.question();
        assertInstanceOf(ConflictResponse.class, asked.subject());
        assertTrue(asked.question().decide(ConflictAction.RENAME, false));
        assertFalse(asked.question().decide(ConflictAction.REPLACE, false), "друга відповідь не надсилається");
        assertFalse(asked.question().cancel());

        OperationTracker.Result result = events.result();
        assertEquals(OperationState.COMPLETED, result.state());
        assertTrue(result.clean());
        assertEquals("старий", Files.readString(dst.resolve("звіт.txt")));
        assertEquals("новий", Files.readString(dst.resolve("звіт (2).txt")));
        assertTrue(tracker.isFinished());
        assertFalse(tracker.cancel(), "завершену операцію не скасовують");
    }

    @Test
    void cancelWhileQuestionIsOpenClosesIt() throws Exception {
        Path src = Files.createDirectory(work.resolve("src"));
        Path dst = Files.createDirectory(work.resolve("dst"));
        Files.writeString(src.resolve("a.txt"), "1");
        Files.writeString(dst.resolve("a.txt"), "2");

        Events events = new Events();
        OperationTracker tracker = OperationTracker.start(connection,
                CommandText.move(List.of(src.resolve("a.txt").toString()), dst.toString()), null, events);
        Asked asked = events.question();
        assertTrue(tracker.cancel());
        assertTrue(tracker.isCancelling());
        assertFalse(asked.question().isOpen());
        assertFalse(asked.question().decide(ConflictAction.REPLACE, true), "після скасування рішення не надсилається");
        assertFalse(tracker.cancel(), "скасування надсилається один раз");

        assertEquals(OperationState.CANCELLED, events.result().state());
        assertEquals("1", Files.readString(src.resolve("a.txt")), "джерело не переміщено");
        assertEquals("2", Files.readString(dst.resolve("a.txt")), "наявний файл не замінено");
    }

    /** Файл, заблокований іншим процесом, не прочитати: копіювання зупиняється й чекає на рішення. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void failureProceedKeepsGoingAndListsObject() throws Exception {
        Path src = Files.createDirectory(work.resolve("src"));
        Path dst = Files.createDirectory(work.resolve("dst"));
        Path locked = src.resolve("1-locked.bin");
        Files.write(locked, new byte[4096]);
        Files.writeString(src.resolve("2-free.txt"), "ok");

        Events events = new Events();
        try (FileChannel channel = FileChannel.open(locked, StandardOpenOption.WRITE);
             FileLock ignored = channel.lock()) {
            OperationTracker.start(connection, CommandText.copy(List.of(src.toString()), dst.toString()), null, events);
            Asked asked = events.question();
            Failure failure = assertInstanceOf(Failure.class, asked.subject());
            assertTrue(failure.path().endsWith("1-locked.bin"), failure.path());
            assertTrue(asked.question().proceed(false));
            assertFalse(asked.question().proceed(true));

            OperationTracker.Result result = events.result();
            assertFalse(result.clean());
            assertEquals(1, result.failures().size());
            assertTrue(result.failures().getFirst().path().endsWith("1-locked.bin"));
        }
        assertEquals("ok", Files.readString(dst.resolve("src").resolve("2-free.txt")));
        assertFalse(Files.exists(dst.resolve("src").resolve("1-locked.bin")), "обрізаного файлу не лишилося");
    }

    @Test
    void invalidTargetFailsWithExplanation() throws Exception {
        Path file = Files.writeString(work.resolve("a.txt"), "1");
        Events events = new Events();
        OperationTracker.start(connection,
                CommandText.copy(List.of(file.toString()), work.resolve("немає").toString()), null, events);
        OperationTracker.Result result = events.result();
        assertEquals(OperationState.FAILED, result.state());
        assertFalse(result.clean());
        assertTrue(result.message().contains("не знайдено"), result.message());
    }

    @Test
    void errorResponseEndsOperationAsRejected() throws Exception {
        Events events = new Events();
        OperationTracker.start(connection, "copy \"" + work + "\"", null, events);  // немає призначення
        OperationTracker.Result result = events.result();
        assertTrue(result.rejected());
        assertEquals(OperationState.FAILED, result.state());
        assertNotNull(result.message());
    }

    @Test
    void mkdirRelativeToPanelDirectoryThenDelete() throws Exception {
        Events made = new Events();
        OperationTracker.start(connection, CommandText.mkdir(" Нова папка\\вкладена"), work.toString(), made);
        assertTrue(made.result().clean());
        Path created = work.resolve(" Нова папка");
        assertTrue(Files.isDirectory(created.resolve("вкладена")), "пробіл на початку імені збережено");

        Files.writeString(work.resolve("b.txt"), "x");
        Events deleted = new Events();
        OperationTracker.start(connection,
                CommandText.delete(List.of(created.toString(), work.resolve("b.txt").toString())), null, deleted);
        OperationTracker.Result result = deleted.result();
        assertTrue(result.clean(), result.message());
        assertFalse(Files.exists(created));
        assertFalse(Files.exists(work.resolve("b.txt")));
    }

    @Test
    void renameRaisesConflictForTakenName() throws Exception {
        Path a = Files.writeString(work.resolve("a.txt"), "a");
        Files.writeString(work.resolve("b.txt"), "b");
        Events events = new Events();
        OperationTracker.start(connection, CommandText.rename(a.toString(), "b.txt"), null, events);
        assertTrue(events.question().question().decide(ConflictAction.SKIP, false));
        events.result();
        assertEquals("a", Files.readString(a), "пропущено: нічого не змінилося");
        assertEquals("b", Files.readString(work.resolve("b.txt")));
    }

    @Test
    void searchResultsArriveBeforeResult() throws Exception {
        Path sub = Files.createDirectories(work.resolve("a").resolve("b"));
        Files.writeString(work.resolve("1.txt"), "1");
        Files.writeString(sub.resolve("2.txt"), "2");
        Files.writeString(sub.resolve("3.log"), "3");
        Events events = new Events();
        OperationTracker.start(connection, "find *.txt", work.toString(), events);
        OperationTracker.Result result = events.result();
        assertEquals(OperationState.COMPLETED, result.state(), result.message());
        assertEquals(List.of("1.txt", "2.txt"), events.found.stream().map(FileInfo::name).sorted().toList());
        assertEquals(2, result.processed());
    }

    @Test
    void searchFromCriteriaHonoursSizeDateAndDepth() throws Exception {
        Path sub = Files.createDirectories(work.resolve("вкладений"));
        Path small = Files.write(work.resolve("малий.txt"), new byte[100]);
        Path big = Files.write(work.resolve("великий.txt"), new byte[5000]);
        Path deep = Files.write(sub.resolve("глибокий.txt"), new byte[5000]);
        Path old = Files.write(work.resolve("старий.txt"), new byte[5000]);
        Files.setLastModifiedTime(old, java.nio.file.attribute.FileTime.from(java.time.Instant.parse("2020-06-01T12:00:00Z")));

        SearchCriteria c = new SearchCriteria();
        c.setStartDirectory(work.toString());
        c.setMask("*.txt");
        c.setMinSize(1024L);
        c.setModifiedFrom(java.time.LocalDate.of(2021, 1, 1));
        Events events = new Events();
        OperationTracker.start(connection, CommandText.find(c), null, events);
        assertEquals(OperationState.COMPLETED, events.result().state());
        assertEquals(List.of("великий.txt", "глибокий.txt"), events.found.stream().map(FileInfo::name).sorted().toList(),
                "не малий (розмір) і не старий (дата)");

        SearchCriteria flat = c.copy();
        flat.setRecursive(false);
        Events shallow = new Events();
        OperationTracker.start(connection, CommandText.find(flat), null, shallow);
        shallow.result();
        assertEquals(List.of("великий.txt"), shallow.found.stream().map(FileInfo::name).toList(), "-norec");
        assertTrue(Files.exists(small) && Files.exists(big) && Files.exists(deep));
    }

    /** Команди вікон журналу й закладок виконуються сервером так, як їх формує клієнт. */
    @Test
    void logAndBookmarkCommandsRoundTrip() throws Exception {
        Path dir = Files.createDirectory(work.resolve("Проєкти"));
        Events made = new Events();
        OperationTracker.start(connection, CommandText.mkdir(work.resolve("новий").toString()), null, made);
        made.result();

        BlockingQueue<io.github.spellmaster.shell.common.protocol.message.ServerMessage> replies = new LinkedBlockingQueue<>();
        connection.send(CommandText.log(java.time.LocalDate.now().minusDays(1), null,
                java.util.EnumSet.of(OperationType.MKDIR), 100), null, replies::add);
        var log = assertInstanceOf(io.github.spellmaster.shell.common.protocol.message.LogResponse.class,
                replies.poll(20, TimeUnit.SECONDS));
        assertEquals(1, log.entries().size());
        assertEquals(OperationType.MKDIR, log.entries().getFirst().operation());

        connection.send(CommandText.bookmarkAdd("Мої проєкти", dir.toString()), null, replies::add);
        var added = assertInstanceOf(io.github.spellmaster.shell.common.protocol.message.BookmarksResponse.class,
                replies.poll(20, TimeUnit.SECONDS));
        assertEquals("Мої проєкти", added.bookmarks().getFirst().name());
        connection.send(CommandText.bookmarkGo("Мої проєкти"), null, replies::add);
        var go = assertInstanceOf(io.github.spellmaster.shell.common.protocol.message.DirectoryResponse.class,
                replies.poll(20, TimeUnit.SECONDS));
        assertEquals(dir.toString(), go.path());
        connection.send(CommandText.bookmarkDelete("Мої проєкти"), null, replies::add);
        var deleted = assertInstanceOf(io.github.spellmaster.shell.common.protocol.message.BookmarksResponse.class,
                replies.poll(20, TimeUnit.SECONDS));
        assertTrue(deleted.bookmarks().isEmpty());
    }

    /** Довгий перелік помилок приходить частинами: повний — це всі частини й остання в результаті. */
    @Test
    void failurePartsAreJoinedInOrder() throws Exception {
        Events events = new Events();
        OperationTracker tracker = OperationTracker.start(connection, "drives", null, events);  // відповідь ігнорується
        long id = tracker.requestId();
        tracker.onMessage(new FailuresResponse(id, List.of(new Failure("C:\\1", "a"), new Failure("C:\\2", "b"))));
        tracker.onMessage(new OperationResponse(id, OperationType.DELETE, OperationState.COMPLETED, 5,
                List.of(new Failure("C:\\3", "c")), "Видалено 5 об'єктів"));
        OperationTracker.Result result = events.result();
        assertEquals(List.of("C:\\1", "C:\\2", "C:\\3"), result.failures().stream().map(Failure::path).toList());
        assertFalse(result.clean());
        assertEquals(5, result.processed());
    }

    // ------------------------------------------------------------------ допоміжне

    private record Asked(Object subject, OperationTracker.Question question) {
    }

    private static final class Events implements OperationTracker.View {
        private final BlockingQueue<Asked> questions = new LinkedBlockingQueue<>();
        private final BlockingQueue<OperationTracker.Result> results = new LinkedBlockingQueue<>();
        private final List<FileInfo> found = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public void found(List<FileInfo> part) {
            found.addAll(part);
        }

        @Override
        public void conflict(ConflictResponse conflict, OperationTracker.Question question) {
            questions.add(new Asked(conflict, question));
        }

        @Override
        public void failure(Failure failure, OperationTracker.Question question) {
            questions.add(new Asked(failure, question));
        }

        @Override
        public void finished(OperationTracker.Result result) {
            results.add(result);
        }

        @Override
        public void connectionLost(String reason) {
            // лише під час tearDown, коли клієнт відключається
        }

        Asked question() throws InterruptedException {
            Asked asked = questions.poll(20, TimeUnit.SECONDS);
            assertNotNull(asked, "операція не поставила запитання");
            return asked;
        }

        OperationTracker.Result result() throws InterruptedException, IOException {
            OperationTracker.Result result = results.poll(20, TimeUnit.SECONDS);
            assertNotNull(result, "операція не завершилася");
            return result;
        }
    }
}
