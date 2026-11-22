package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.model.SearchCriteria;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.SearchResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.dao.LogRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Пошук файлів і каталогів (ФВ-11, сценарій 4). */
@Timeout(30)
class SearchOperationTest {

    @TempDir
    Path tmp;

    private final OperationFixture f = new OperationFixture();

    @Test
    void findsFilesAndDirectoriesInWholeTree() throws IOException {
        OperationFixture.write(tmp.resolve("а.txt"), "1");
        OperationFixture.write(tmp.resolve("рівень 1/б.TXT"), "22");
        OperationFixture.write(tmp.resolve("рівень 1/рівень 2/в.txt"), "333");
        OperationFixture.write(tmp.resolve("рівень 1/рівень 2/г.md"), "4");
        Files.createDirectories(tmp.resolve("рівень 1/каталог.txt"));

        OperationResponse r = search(criteria(tmp, "*.txt"));

        assertEquals(OperationState.COMPLETED, r.state());
        assertEquals(4, r.processed());
        assertEquals(Set.of("а.txt", "б.TXT", "в.txt", "каталог.txt"), names());
        assertEquals("За маскою «*.txt» знайдено 4 об’єкти", r.message());
    }

    @Test
    void resultsDescribeObjects() throws IOException {
        Path file = OperationFixture.write(tmp.resolve("sub/звіт.txt"), "12345");
        Files.setLastModifiedTime(file, FileTime.from(Instant.parse("2026-03-10T10:15:30Z")));

        search(criteria(tmp, "звіт*;sub"));

        FileInfo info = found().stream().filter(i -> !i.directory()).findFirst().orElseThrow();
        assertEquals(new FileInfo("звіт.txt", file.toString(), false, 5, Instant.parse("2026-03-10T10:15:30Z"), false),
                info);
        FileInfo dir = found().stream().filter(FileInfo::directory).findFirst().orElseThrow();
        assertEquals(file.getParent().toString(), dir.path());
        assertEquals(0, dir.size());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void hiddenObjectsAreFoundAndMarked() throws IOException {
        Path file = OperationFixture.write(tmp.resolve("sub/прихований.txt"), "1");
        Files.setAttribute(file, "dos:hidden", true);

        search(criteria(tmp, "*.txt"));

        assertTrue(found().getFirst().hidden());
    }

    @Test
    void searchDirectoryIsNotItsOwnResult() throws IOException {
        Path start = Files.createDirectory(tmp.resolve("data"));
        Files.createDirectory(start.resolve("data"));

        search(criteria(start, "data"));

        assertEquals(List.of(start.resolve("data").toString()), found().stream().map(FileInfo::path).toList());
    }

    @Test
    void withoutSubdirectoriesOnlyDirectChildrenAreChecked() throws IOException {
        OperationFixture.write(tmp.resolve("а.txt"), "1");
        OperationFixture.write(tmp.resolve("каталог.txt/б.txt"), "2");
        SearchCriteria criteria = criteria(tmp, "*.txt");
        criteria.setRecursive(false);

        search(criteria);

        assertEquals(Set.of("а.txt", "каталог.txt"), names());
        assertTrue(found().stream().anyMatch(i -> i.directory() && i.name().equals("каталог.txt")));
    }

    @Test
    void sizeRangeIncludesBoundsAndExcludesDirectories() throws IOException {
        for (int size : new int[]{0, 9, 10, 20, 21}) {
            OperationFixture.write(tmp.resolve("f" + size), "x".repeat(size));
        }
        Files.createDirectory(tmp.resolve("каталог"));
        SearchCriteria criteria = criteria(tmp, "*");
        criteria.setMinSize(10L);
        criteria.setMaxSize(20L);

        search(criteria);

        assertEquals(Set.of("f10", "f20"), names());
    }

    @Test
    void datesAreWholeDaysInGivenTimeZone() throws IOException {
        ZoneId kyiv = ZoneId.of("Europe/Kyiv");  // у березні +2 години
        timed("вчора", "2026-03-10T21:59:59Z");
        timed("початок доби", "2026-03-10T22:00:00Z");
        timed("кінець доби", "2026-03-11T21:59:59Z");
        timed("завтра", "2026-03-11T22:00:00Z");
        SearchCriteria criteria = criteria(tmp, "*");
        criteria.setModifiedFrom(LocalDate.of(2026, 3, 11));
        criteria.setModifiedTo(LocalDate.of(2026, 3, 11));
        List<ServerMessage> sent = new ArrayList<>();

        new SearchOperation(criteria, new OperationContext(7, 1, sent::add, null, Clock.system(kyiv), Duration.ZERO))
                .execute();

        assertEquals(Set.of("початок доби", "кінець доби"),
                found(sent).stream().map(FileInfo::name).collect(Collectors.toSet()));
    }

    @Test
    void resultsComeInParts() throws IOException {
        files(250);
        List<ServerMessage> sent = new ArrayList<>();
        // пауза між частинами настільки довга, що далі вирішує лише розмір частини
        OperationContext context = new OperationContext(7, 1, sent::add, null, Clock.systemUTC(), Duration.ofHours(1));

        OperationResponse r = new SearchOperation(criteria(tmp, "*"), context).execute();

        List<Integer> sizes = sent.stream().filter(m -> m instanceof SearchResponse)
                .map(m -> ((SearchResponse) m).found().size()).toList();
        assertEquals(List.of(1, SearchOperation.PART_SIZE, SearchOperation.PART_SIZE, 49), sizes,
                "перше знайдене — одразу, далі — частинами, решта — наприкінці");
        assertEquals(250, r.processed());
        assertEquals(250, found(sent).stream().map(FileInfo::path).distinct().count());
    }

    @Test
    void unfinishedPartIsSentWhenIntervalPasses() throws IOException {
        files(5);

        search(criteria(tmp, "*"));  // у тестовому середовищі проміжок нульовий

        assertEquals(5, f.messages.stream().filter(m -> m instanceof SearchResponse).count());
    }

    @Test
    void cancelKeepsWhatWasFound() throws IOException {
        files(90);
        List<ServerMessage> sent = new ArrayList<>();
        OperationContext[] self = new OperationContext[1];
        // годинник скасовує пошук посередині, коли знайдене ще лежить у неповній частині
        Clock cancelling = new CountingClock(60, () -> self[0].cancel());
        self[0] = new OperationContext(7, 1, sent::add, null, cancelling, Duration.ofHours(1));

        OperationResponse r = new SearchOperation(criteria(tmp, "*"), self[0]).execute();

        assertEquals(OperationState.CANCELLED, r.state());
        assertTrue(r.processed() > 1 && r.processed() < 90, "знайдено " + r.processed());
        assertEquals(r.processed(), found(sent).size(), "усе знайдене надіслано");
        assertTrue(r.message().endsWith("операцію скасовано"), r.message());
    }

    @Test
    void searchCancelledBeforeStartFindsNothing() throws IOException {
        files(3);
        OperationContext context = f.context();
        context.cancel();

        OperationResponse r = new SearchOperation(criteria(tmp, "*"), context).execute();

        assertEquals(OperationState.CANCELLED, r.state());
        assertTrue(found().isEmpty());
        assertEquals(OperationState.CANCELLED, f.log.getFirst().result());
    }

    @Test
    void nothingFoundIsNotFailure() {
        OperationResponse r = search(criteria(tmp, "*.немає"));

        assertEquals(OperationState.COMPLETED, r.state());
        assertEquals("За маскою «*.немає» знайдено 0 об’єктів", r.message());
        assertTrue(f.messages.stream().noneMatch(m -> m instanceof SearchResponse));
    }

    @Test
    void totalIsUnknownDuringSearch() throws IOException {
        files(3);

        search(criteria(tmp, "*"));

        assertFalse(f.progress().isEmpty());
        assertTrue(f.progress().stream().allMatch(p -> p.totalItems() == -1 && p.percent() == -1));
        assertEquals(3, f.progress().getLast().processedItems());
    }

    @Test
    void missingDirectoryFails() {
        OperationResponse r = search(criteria(tmp.resolve("немає"), "*"));

        assertEquals(OperationState.FAILED, r.state());
        assertTrue(r.message().endsWith("не знайдено"), r.message());
    }

    @Test
    void fileInsteadOfDirectoryFails() throws IOException {
        OperationResponse r = search(criteria(OperationFixture.write(tmp.resolve("файл"), "1"), "*"));

        assertEquals(OperationState.FAILED, r.state());
        assertTrue(r.message().endsWith("не є каталогом"), r.message());
    }

    @Test
    void searchIsLogged() {
        OperationResponse r = search(criteria(tmp, "*.txt"));

        LogRecord record = f.log.getFirst();
        assertEquals(OperationType.FIND, record.operation());
        assertEquals(tmp.toString(), record.source());
        assertNull(record.target());
        assertEquals(OperationState.COMPLETED, record.result());
        assertEquals(r.message(), record.details());
    }

    @Test
    void requestKeepsOwnCopyOfCriteria() {
        SearchCriteria criteria = criteria(tmp, "*.java");
        OperationRequest request = OperationRequest.search(criteria);

        criteria.setMask("*.md");

        assertEquals("*.java", request.criteria().getMask());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void junctionsAreFoundButNotEntered() throws Exception {
        Path tree = Files.createDirectories(tmp.resolve("дерево"));
        OperationFixture.write(tree.resolve("f.txt"), "1");
        OperationFixture.write(tmp.resolve("зовні/чужий.txt"), "2");
        junction(tree.resolve("цикл"), tree);
        junction(tree.resolve("назовні"), tmp.resolve("зовні"));
        junction(tree.resolve("обірване"), tmp.resolve("зникло"));

        OperationResponse r = search(criteria(tree, "*"));

        assertEquals(OperationState.COMPLETED, r.state());
        assertEquals(4, r.processed());
        assertEquals(Set.of("f.txt", "цикл", "назовні", "обірване"), names());
        assertFalse(r.message().contains("недоступних"), "посилання не є недоступним каталогом: " + r.message());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void junctionAsSearchDirectoryIsEntered() throws Exception {
        OperationFixture.write(tmp.resolve("справжній/sub/f.txt"), "1");
        Path link = junction(tmp.resolve("посилання"), tmp.resolve("справжній"));

        search(criteria(link, "*.txt"));

        assertEquals(List.of(link.resolve("sub").resolve("f.txt").toString()),
                found().stream().map(FileInfo::path).toList());
    }

    /** Символічне посилання без прав адміністратора не створити, тому береться системне, лише для читання. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void symbolicLinkAsSearchDirectoryIsEntered() throws IOException {
        Path link = Path.of(System.getenv("SystemDrive") + "\\", "Users", "All Users");
        assumeTrue(Files.isSymbolicLink(link), "немає системного посилання All Users");
        Set<String> children;
        try (Stream<Path> entries = Files.list(link)) {
            children = entries.map(Path::toString).collect(Collectors.toSet());
        }
        SearchCriteria criteria = criteria(link, "*");
        criteria.setRecursive(false);

        OperationResponse r = search(criteria);

        assertEquals(OperationState.COMPLETED, r.state());
        assertEquals(children, found().stream().map(FileInfo::path).collect(Collectors.toSet()),
                "шляхи — через посилання, яке назвав користувач");
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void symbolicLinkToDirectoryIsFoundAsDirectory() {
        Path users = Path.of(System.getenv("SystemDrive") + "\\", "Users");
        assumeTrue(Files.isSymbolicLink(users.resolve("All Users")), "немає системного посилання All Users");
        SearchCriteria criteria = criteria(users, "All Users");
        criteria.setRecursive(false);

        search(criteria);

        assertEquals(1, found().size());
        assertTrue(found().getFirst().directory());
    }

    /** Права каталогів тест не змінює: береться системний каталог, закритий для звичайного користувача. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void inaccessibleDirectoriesAreSkipped() {
        Path profiles = Path.of(System.getenv("SystemRoot"), "ServiceProfiles");
        Path closed = profiles.resolve("LocalService");
        assumeTrue(canList(profiles) && !canList(closed), "немає закритого системного каталогу");

        OperationResponse r = search(criteria(profiles, "LocalService"));

        assertEquals(OperationState.COMPLETED, r.state());
        assertTrue(r.failures().isEmpty());
        assertTrue(names().contains("LocalService"), "сам недоступний каталог знайти можна");
        assertTrue(r.message().contains("недоступних каталогів пропущено"), r.message());
        assertTrue(f.pauses.isEmpty(), "пошук на помилках не зупиняється");
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void inaccessibleSearchDirectoryFails() {
        Path closed = Path.of(System.getenv("SystemRoot"), "ServiceProfiles", "LocalService");
        assumeTrue(Files.exists(closed) && !canList(closed), "немає закритого системного каталогу");

        OperationResponse r = search(criteria(closed, "*"));

        assertEquals(OperationState.FAILED, r.state());
        assertTrue(r.message().startsWith("Немає доступу"), r.message());
    }

    private OperationResponse search(SearchCriteria criteria) {
        return new OperationCreator.SearchCreator().run(OperationRequest.search(criteria), f.context());
    }

    private static SearchCriteria criteria(Path start, String mask) {
        SearchCriteria criteria = new SearchCriteria();
        criteria.setStartDirectory(start.toString());
        criteria.setMask(mask);
        return criteria;
    }

    private void files(int count) throws IOException {
        for (int i = 0; i < count; i++) {
            OperationFixture.write(tmp.resolve("f" + i), "");
        }
    }

    private void timed(String name, String time) throws IOException {
        Files.setLastModifiedTime(OperationFixture.write(tmp.resolve(name), ""), FileTime.from(Instant.parse(time)));
    }

    private List<FileInfo> found() {
        return found(f.messages);
    }

    private static List<FileInfo> found(List<ServerMessage> messages) {
        return messages.stream().filter(m -> m instanceof SearchResponse)
                .flatMap(m -> ((SearchResponse) m).found().stream()).toList();
    }

    private Set<String> names() {
        return found().stream().map(FileInfo::name).collect(Collectors.toSet());
    }

    private static boolean canList(Path dir) {
        try (DirectoryStream<Path> ignored = Files.newDirectoryStream(dir)) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static Path junction(Path link, Path goal) throws IOException, InterruptedException {
        Process p = new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), goal.toString())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertEquals(0, p.waitFor(), "mklink /J");
        return link;
    }

    /** Годинник, що виконує дію під час заданого за номером звертання. */
    private static final class CountingClock extends Clock {

        private final int at;
        private final Runnable action;
        private final Clock time = Clock.systemUTC();
        private int calls;

        CountingClock(int at, Runnable action) {
            this.at = at;
            this.action = action;
        }

        @Override
        public ZoneId getZone() {
            return time.getZone();
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return time.withZone(zone);
        }

        @Override
        public Instant instant() {
            if (++calls == at) {
                action.run();
            }
            return time.instant();
        }
    }
}
