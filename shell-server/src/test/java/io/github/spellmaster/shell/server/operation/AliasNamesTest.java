package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.SearchCriteria;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.SearchResponse;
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
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Каталог «x.» поруч із каталогом «x». Такі імена створюють WSL і мережеві клієнти, а звичайний шлях
 * Windows до «x.» веде у «x», тож обхід дерева не має його чіпати.
 */
@EnabledOnOs(OS.WINDOWS)
@Timeout(30)
class AliasNamesTest {

    @TempDir
    Path tmp;
    private Path tree;
    private String alias;
    private final OperationFixture f = new OperationFixture();

    @BeforeEach
    void setUp() throws Exception {
        tree = Files.createDirectory(tmp.resolve("tree"));
        OperationFixture.write(tree.resolve("x").resolve("real.txt"), "справжній");
        alias = "\\\\?\\" + tree.toRealPath() + "\\x.";
        cmd("mkdir", alias);
        cmd("mkdir", alias + "\\inner");
    }

    /** Звичайним шляхом ці каталоги не прибрати; видаляються лише два створені, і лише порожні. */
    @AfterEach
    void tearDown() throws Exception {
        cmd("rmdir", alias + "\\inner");
        cmd("rmdir", alias);
    }

    @Test
    void copyReportsNameInsteadOfCopyingNeighbour() throws IOException {
        Path dst = Files.createDirectory(tmp.resolve("dst"));

        OperationResponse r = new CopyOperation(List.of(tree), dst, f.context()).execute();

        assertEquals(1, r.failures().size(), r.failures().toString());
        assertTrue(r.failures().getFirst().path().endsWith("x."));
        assertTrue(r.failures().getFirst().reason().contains("крапкою"), r.failures().getFirst().reason());
        assertEquals("справжній", OperationFixture.read(dst.resolve("tree").resolve("x").resolve("real.txt")));
        assertTrue(Files.notExists(dst.resolve("tree").resolve("x").resolve("inner")));
    }

    @Test
    void deleteReportsNameAndDoesNotActThroughIt() throws IOException {
        OperationResponse r = new DeleteOperation(List.of(tree), f.context()).execute();

        assertEquals(List.of(tree + "\\x."), r.failures().stream().map(Failure::path).toList());
        assertEquals(List.of("x."), children(tree), "решту вмісту видалено, «x.» лишився");
    }

    /** У дереві «x» обробляється раніше за «x.», тому тут «x.» названо прямо, поки сусід ще на місці. */
    @Test
    void deletingNameDoesNotDeleteNeighbour() throws IOException {
        OperationResponse r = new DeleteOperation(List.of(tree.resolve("x.")), f.context()).execute();

        assertEquals("справжній", OperationFixture.read(tree.resolve("x").resolve("real.txt")));
        assertEquals(1, r.failures().size(), r.failures().toString());
    }

    @Test
    void movingNameDoesNotMoveNeighbour() throws IOException {
        Path dst = Files.createDirectory(tmp.resolve("dst"));

        OperationResponse r = new MoveOperation(List.of(tree.resolve("x.")), dst, f.context()).execute();

        assertEquals("справжній", OperationFixture.read(tree.resolve("x").resolve("real.txt")));
        assertEquals(List.of(), children(dst));
        assertEquals(1, r.failures().size(), r.failures().toString());
    }

    @Test
    void mergingMoveLeavesNameInSource() throws IOException {
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        Files.createDirectory(dst.resolve("tree"));

        OperationResponse r = new MoveOperation(List.of(tree), dst, f.context()).execute();

        assertEquals(List.of(tree + "\\x."), r.failures().stream().map(Failure::path).toList());
        assertEquals(List.of("x."), children(tree));
        assertEquals(List.of("x"), children(dst.resolve("tree")));
        assertEquals(List.of("real.txt"), children(dst.resolve("tree").resolve("x")));
    }

    private static List<String> children(Path dir) throws IOException {
        try (Stream<Path> entries = Files.list(dir)) {
            return entries.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void searchFindsNameButDoesNotEnterIt() {
        SearchCriteria criteria = new SearchCriteria();
        criteria.setStartDirectory(tree.toString());

        OperationResponse r = new SearchOperation(criteria, f.context()).execute();

        List<String> names = f.messages.stream().filter(m -> m instanceof SearchResponse)
                .flatMap(m -> ((SearchResponse) m).found().stream()).map(FileInfo::name).sorted().toList();
        assertEquals(List.of("real.txt", "x", "x."), names);
        assertTrue(r.message().contains("пропущено: 1"), r.message());
    }

    private static void cmd(String command, String path) throws Exception {
        Process p = new ProcessBuilder("cmd", "/d", "/c", command, path).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        p.waitFor();
    }
}
