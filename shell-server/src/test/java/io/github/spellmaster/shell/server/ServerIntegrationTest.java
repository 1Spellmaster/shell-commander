package io.github.spellmaster.shell.server;

import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.LogEntry;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.BookmarksResponse;
import io.github.spellmaster.shell.common.protocol.message.CancelRequest;
import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictDecision;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.ContinueRequest;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.DrivesResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import io.github.spellmaster.shell.common.protocol.message.FailureResponse;
import io.github.spellmaster.shell.common.protocol.message.LogResponse;
import io.github.spellmaster.shell.common.protocol.message.LoginResponse;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.SearchResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.account.UserAccounts;
import io.github.spellmaster.shell.server.command.CommandProcessor;
import io.github.spellmaster.shell.server.command.SessionOperations;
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
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Інтеграція сервера (крок 13): повний ланцюжок «рядок команди → інтерпретатор → операція → потік
 * JSON-відповідей» через справжній сокет для кількох клієнтів одночасно, розриви з'єднання.
 */
@Timeout(90)
class ServerIntegrationTest {

    private static final int CLIENTS = 8;

    @TempDir
    Path tmp;
    private ShellServer server;
    private SessionOperations operations;
    private JdbcOperationLogDao log;
    private long adminId;
    private long guestId;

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
    }

    @AfterEach
    void tearDown() {
        server.close();
        operations.close();
    }

    // ------------------------------------------------------------------ сценарії

    /** Сценарії 1, 2 і 4 поспіль в одному з'єднанні: диски, перехід, копіювання, пошук, журнал, закладка. */
    @Test
    void userWorksThroughWholeChain() throws Exception {
        Path docs = Files.createDirectories(tmp.resolve("Мої документи").resolve("Звіти"));
        Files.writeString(docs.resolve("звіт.txt"), "вміст звіту");
        Files.writeString(docs.resolve("дані.csv"), "1;2;3");
        Path backup = Files.createDirectory(tmp.resolve("Резервні копії"));

        try (Client c = admin()) {
            assertFalse(assertInstanceOf(DrivesResponse.class, c.reply("drives", null)).drives().isEmpty());
            DirectoryResponse listing = assertInstanceOf(DirectoryResponse.class,
                    c.reply("cd \"" + docs.getParent() + "\"", null));
            assertEquals(List.of("Звіти"), listing.entries().stream().map(FileInfo::name).toList());

            Flow copy = c.operation("copy Звіти \"" + backup + "\"", docs.getParent(), ConflictAction.SKIP);
            assertEquals(OperationState.COMPLETED, copy.result().state(), copy.result().message());
            assertEquals(3, copy.result().processed());
            assertFalse(copy.progress().isEmpty());
            ProgressResponse last = copy.progress().getLast();
            assertEquals(100, last.percent(), "останній хід виконання — 100 %");
            assertEquals("вміст звіту", Files.readString(backup.resolve("Звіти").resolve("звіт.txt")));

            Flow find = c.operation("find *.txt", backup, ConflictAction.SKIP);
            assertEquals(List.of(backup.resolve("Звіти").resolve("звіт.txt").toString()),
                    find.found().stream().map(FileInfo::path).toList());

            assertEquals(List.of(OperationType.FIND, OperationType.COPY),
                    assertInstanceOf(LogResponse.class, c.reply("log", null)).entries().stream()
                            .map(LogEntry::operation).toList());
            assertEquals(1, assertInstanceOf(BookmarksResponse.class,
                    c.reply("bookmark add Копії", backup)).bookmarks().size());
            assertEquals(backup.toString(),
                    assertInstanceOf(DirectoryResponse.class, c.reply("bookmark go копії", null)).path());
        }
    }

    /** Сценарій 2, виняток: конфлікт одного клієнта не затримує копіювання й пошук іншого. */
    @Test
    void waitingClientDoesNotDelayOthers() throws Exception {
        Path src = Files.createDirectory(tmp.resolve("src"));
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        Files.writeString(src.resolve("a.txt"), "нове");
        Files.writeString(dst.resolve("a.txt"), "старе");
        Path other = Files.createDirectory(tmp.resolve("other"));

        try (Client waiting = admin(); Client busy = guest()) {
            long id = waiting.send("copy a.txt \"" + dst + "\"", src);
            assertInstanceOf(ConflictResponse.class, waiting.next());

            assertEquals(OperationState.COMPLETED,
                    busy.operation("copy a.txt \"" + other + "\"", src, ConflictAction.SKIP).result().state());
            assertEquals(2, busy.operation("find a.txt in \"" + src + "\" -norec", null, ConflictAction.SKIP)
                    .found().size() + busy.operation("find a.txt", other, ConflictAction.SKIP).found().size());

            waiting.client.send(new ConflictDecision(waiting.client.nextId(), id, ConflictAction.REPLACE, false));
            assertEquals(OperationState.COMPLETED, assertInstanceOf(OperationResponse.class, waiting.next()).state());
            assertEquals("нове", Files.readString(dst.resolve("a.txt")));
        }
    }

    /** Відповіді кількох операцій одного з'єднання чергуються, але кожна має номер свого запиту. */
    @Test
    void severalOperationsShareOneConnection() throws Exception {
        try (Client c = admin()) {
            Set<Long> waiting = new HashSet<>();
            for (int i = 0; i < 30; i++) {
                waiting.add(c.send("mkdir d" + i, tmp));
            }
            while (!waiting.isEmpty()) {
                OperationResponse r = assertInstanceOf(OperationResponse.class, c.next());
                assertEquals(OperationState.COMPLETED, r.state(), r.message());
                assertTrue(waiting.remove(r.requestId()), "одне останнє повідомлення на запит");
            }
        }
        for (int i = 0; i < 30; i++) {
            assertTrue(Files.isDirectory(tmp.resolve("d" + i)));
        }
    }

    @Test
    void commandErrorsDoNotBreakConnection() throws Exception {
        try (Client c = admin()) {
            for (String bad : List.of("format C:", "copy", "mkdir \"\"", "cd \"незакрита", "dir C:\\a\"b\"",
                    "find a:b", "log -limit 0")) {
                assertInstanceOf(ErrorResponse.class, c.reply(bad, tmp), bad);
            }
            assertEquals(tmp.toString(), assertInstanceOf(DirectoryResponse.class, c.reply("dir", tmp)).path());
        }
        assertTrue(log.find(adminId, LogFilter.latest()).isEmpty(), "жодну операцію не запущено");
    }

    // ------------------------------------------------------------------ кілька клієнтів

    @Test
    void manyClientsRunDifferentOperations() throws Exception {
        List<List<OperationState>> states = simultaneously(index -> {
            Path mine = Files.createDirectory(tmp.resolve("клієнт " + index));
            Files.writeString(mine.resolve("seed.txt"), "дані " + index);
            List<OperationState> result = new ArrayList<>();
            try (Client c = index % 2 == 0 ? admin() : guest()) {
                for (String command : List.of("mkdir робота", "copy seed.txt робота",
                        "ren робота\\seed.txt копія.txt", "find *.txt", "move робота\\копія.txt .",
                        "del робота")) {
                    result.add(c.operation(command, mine, ConflictAction.SKIP).result().state());
                }
            }
            assertEquals("дані " + index, Files.readString(mine.resolve("копія.txt")));
            assertFalse(Files.exists(mine.resolve("робота")));
            return result;
        });

        for (List<OperationState> one : states) {
            assertEquals(List.of(OperationState.COMPLETED, OperationState.COMPLETED, OperationState.COMPLETED,
                    OperationState.COMPLETED, OperationState.COMPLETED, OperationState.COMPLETED), one);
        }
        assertEquals(CLIENTS / 2 * 6, log.find(adminId, LogFilter.latest()).size(), "журнал admin повний");
        assertEquals(CLIENTS / 2 * 6, log.find(guestId, LogFilter.latest()).size(), "журнал guest повний");
    }

    @Test
    void sameTreeCopiedByEveryoneAtOnceIsMerged() throws Exception {
        Path tree = Files.createDirectory(tmp.resolve("tree"));
        for (int i = 0; i < 30; i++) {
            Files.createDirectories(tree.resolve("каталог " + i).resolve("вкладений"));
        }
        Path dst = Files.createDirectory(tmp.resolve("dst"));

        List<Flow> flows = simultaneously(index -> {
            try (Client c = admin()) {
                return c.operation("copy tree dst", tmp, ConflictAction.SKIP);
            }
        });

        for (Flow flow : flows) {
            assertEquals(List.of(), flow.result().failures());
            assertFalse(flow.result().message().contains("пропущено"),
                    "однойменний каталог — об'єднання, а не конфлікт: " + flow.result().message());
        }
        try (Stream<Path> copied = Files.walk(dst.resolve("tree"))) {
            assertEquals(1 + 2 * 30, copied.count());
        }
    }

    /** Однакові імена з різним вмістом: файли не псуються, тимчасових не лишається. */
    @ParameterizedTest(name = "{0}")
    @EnumSource(ConflictAction.class)
    void sameNamesCopiedByEveryoneAtOnceStayIntact(ConflictAction action) throws Exception {
        int files = 12;
        List<String> originals = new ArrayList<>();
        for (int c = 0; c < CLIENTS; c++) {
            Path mine = Files.createDirectories(tmp.resolve("джерело" + c).resolve("дані"));
            String content = ("вміст клієнта " + c + ";").repeat(2_000);
            originals.add(content);
            for (int f = 0; f < files; f++) {
                Files.writeString(mine.resolve("файл" + f + ".txt"), content);
            }
        }
        Path dst = Files.createDirectory(tmp.resolve("dst"));

        List<Flow> flows = simultaneously(index -> {
            try (Client c = admin()) {
                return c.operation("copy джерело" + index + "\\дані dst", tmp, action);
            }
        });

        List<Path> result;
        try (Stream<Path> entries = Files.list(dst.resolve("дані"))) {
            result = entries.toList();
        }
        Set<String> contents = new HashSet<>();
        for (Path file : result) {
            assertFalse(file.getFileName().toString().startsWith("~shell-"), "тимчасовий файл " + file);
            String content = Files.readString(file);
            assertTrue(originals.contains(content), "пошкоджено " + file);
            contents.add(content);
        }
        List<Failure> failures = flows.stream().flatMap(f -> f.result().failures().stream()).toList();
        switch (action) {
            case SKIP -> {
                assertEquals(files, result.size());
                assertEquals(List.of(), failures);
            }
            case RENAME -> {
                assertEquals(List.of(), failures);
                assertEquals(files * CLIENTS, result.size(), "кожна копія дістала своє ім'я");
                assertEquals(Set.copyOf(originals), contents);
            }
            case REPLACE -> {
                assertEquals(files, result.size());
                assertEquals(List.of(), failures);
            }
        }
    }

    @Test
    void largeDirectoryArrivesInPartsWithoutLoss() throws Exception {
        Path big = tmp.resolve("великий");
        for (int depth = 0; depth < 12; depth++) {
            big = big.resolve("довга назва каталогу ".repeat(11) + depth);  // кожен шлях — близько 2 800 символів
        }
        Files.createDirectories(big);
        Set<String> expected = new HashSet<>();
        String pad = "довге ім'я ".repeat(18);
        for (int i = 0; i < 800; i++) {
            String name = pad + i;
            Files.createFile(big.resolve(name));
            expected.add(name);
        }

        try (Client c = admin()) {
            long id = c.send("dir", big);
            List<DirectoryResponse> parts = new ArrayList<>();
            do {
                parts.add(assertInstanceOf(DirectoryResponse.class, c.next()));
            } while (parts.getLast().more());

            assertTrue(parts.size() > 1, "частин: " + parts.size());
            for (DirectoryResponse part : parts) {
                assertEquals(id, part.requestId());
                assertEquals(big.toString(), part.path());
            }
            List<FileInfo> all = parts.stream().flatMap(p -> p.entries().stream()).toList();
            assertEquals(expected.size(), all.size());
            assertEquals(expected, all.stream().map(FileInfo::name).collect(Collectors.toSet()));
        }
    }

    // ------------------------------------------------------------------ розриви й зупинка

    @Test
    void abruptDisconnectStopsCopyInProgress() throws Exception {
        Path src = Files.createDirectory(tmp.resolve("src"));
        byte[] data = new byte[8 * 1024];
        int count = 1_000;
        for (int i = 0; i < count; i++) {
            Files.write(src.resolve("f" + i), data);
        }
        Path dst = Files.createDirectory(tmp.resolve("dst"));

        Client leaving = admin();
        leaving.send("copy src dst", tmp);
        while (assertInstanceOf(ProgressResponse.class, leaving.client.receive()).totalItems() < 0) {
            // перше повідомлення надходить ще до підрахунку обсягу
        }
        leaving.client.abort();

        LogEntry entry = awaitLogged(adminId, 1).getFirst();
        assertEquals(OperationState.CANCELLED, entry.result(), entry.details());
        List<Path> copied;
        try (Stream<Path> all = Files.walk(dst)) {
            copied = all.filter(Files::isRegularFile).toList();
        }
        assertTrue(copied.size() < count, "копіювання зупинено");
        for (Path file : copied) {
            assertEquals(data.length, Files.size(file), "обрізаний або тимчасовий файл " + file);
        }
    }

    @Test
    void disconnectOfOneClientDoesNotTouchOperationsOfOthers() throws Exception {
        Path src = Files.createDirectory(tmp.resolve("src"));
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        Files.writeString(src.resolve("a"), "нове");
        Files.writeString(dst.resolve("a"), "старе");

        Client leaving = guest();
        leaving.send("copy a \"" + dst + "\"", src);
        assertInstanceOf(ConflictResponse.class, leaving.next());
        try (Client staying = admin()) {
            long id = staying.send("copy a \"" + dst + "\"", src);
            assertInstanceOf(ConflictResponse.class, staying.next());

            leaving.client.abort();
            assertEquals(OperationState.CANCELLED, awaitLogged(guestId, 1).getFirst().result());

            staying.client.send(new ConflictDecision(staying.client.nextId(), id, ConflictAction.REPLACE, false));
            assertEquals(OperationState.COMPLETED, assertInstanceOf(OperationResponse.class, staying.next()).state());
            assertEquals("нове", Files.readString(dst.resolve("a")));
        }
    }

    @Test
    void userCanReconnectAfterBreak() throws Exception {
        Client broken = admin();
        assertEquals(OperationState.COMPLETED,
                broken.operation("mkdir до-розриву", tmp, ConflictAction.SKIP).result().state());
        broken.client.abort();

        try (Client again = admin()) {
            assertEquals(1, assertInstanceOf(LogResponse.class, again.reply("log", null)).entries().size());
            ErrorResponse stale = assertInstanceOf(ErrorResponse.class, again.cancel(2));
            assertEquals(ErrorCode.INVALID_ARGUMENT, stale.code(), "операції попереднього з'єднання недосяжні");
        }
    }

    @Test
    void stoppingServerEndsOperationsOfAllClients() throws Exception {
        Path src = Files.createDirectory(tmp.resolve("src"));
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        Files.writeString(src.resolve("a"), "нове");
        Files.writeString(dst.resolve("a"), "старе");
        List<Client> clients = new ArrayList<>();
        try {
            for (int i = 0; i < CLIENTS; i++) {
                Client c = admin();
                clients.add(c);
                c.send("copy a \"" + dst + "\"", src);
                assertInstanceOf(ConflictResponse.class, c.next());
            }

            server.close();
            operations.close();

            List<LogEntry> entries = log.find(adminId, LogFilter.latest());
            assertEquals(CLIENTS, entries.size());
            assertTrue(entries.stream().allMatch(e -> e.result() == OperationState.CANCELLED));
            assertEquals("старе", Files.readString(dst.resolve("a")));
        } finally {
            for (Client c : clients) {
                c.close();
            }
        }
    }

    // ------------------------------------------------------------------ допоміжне

    private record Flow(OperationResponse result, List<ProgressResponse> progress, List<FileInfo> found) {
    }

    private interface ClientWork<T> {
        T run(int index) throws Exception;
    }

    /** Клієнти починають одночасно. */
    private <T> List<T> simultaneously(ClientWork<T> work) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(CLIENTS);
        try {
            CyclicBarrier start = new CyclicBarrier(CLIENTS);
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < CLIENTS; i++) {
                int index = i;
                futures.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return work.run(index);
                }));
            }
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private List<LogEntry> awaitLogged(long userId, int count) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 15_000;
        List<LogEntry> entries;
        while ((entries = log.find(userId, LogFilter.latest())).size() < count
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertEquals(count, entries.size(), "записів журналу");
        return entries;
    }

    private Client admin() throws IOException {
        return new Client("admin", "secret1");
    }

    private Client guest() throws IOException {
        return new Client("guest", "secret2");
    }

    /** Клієнт, що веде операцію до її останнього повідомлення, як це робитиме графічний клієнт. */
    private final class Client implements AutoCloseable {

        private final TestClient client;

        Client(String login, String password) throws IOException {
            client = new TestClient(server.port());
            assertInstanceOf(LoginResponse.class, client.login(login, password));
        }

        long send(String command, Path directory) throws IOException {
            long id = client.nextId();
            client.send(new CommandRequest(id, command, directory == null ? null : directory.toString()));
            return id;
        }

        /** Наступне повідомлення, крім ходу виконання. */
        ServerMessage next() throws IOException {
            while (true) {
                ServerMessage message = client.receive();
                if (!(message instanceof ProgressResponse)) {
                    return message;
                }
            }
        }

        ServerMessage reply(String command, Path directory) throws IOException {
            long id = send(command, directory);
            ServerMessage message = next();
            assertEquals(id, message.requestId());
            return message;
        }

        ServerMessage cancel(long targetId) throws IOException {
            client.send(new CancelRequest(client.nextId(), targetId));
            return next();
        }

        Flow operation(String command, Path directory, ConflictAction action) throws IOException {
            long id = send(command, directory);
            List<ProgressResponse> progress = new ArrayList<>();
            List<FileInfo> found = new ArrayList<>();
            while (true) {
                ServerMessage message = client.receive();
                assertEquals(id, message.requestId(), () -> "чуже повідомлення " + message);
                switch (message) {
                    case ProgressResponse p -> progress.add(p);
                    case SearchResponse s -> found.addAll(s.found());
                    case ConflictResponse ignored ->
                            client.send(new ConflictDecision(client.nextId(), id, action, true));
                    case FailureResponse ignored -> client.send(new ContinueRequest(client.nextId(), id, false));
                    case OperationResponse r -> {
                        return new Flow(r, progress, found);
                    }
                    default -> throw new AssertionError("Неочікуване повідомлення " + message);
                }
            }
        }

        @Override
        public void close() throws IOException {
            client.close();
        }
    }
}
