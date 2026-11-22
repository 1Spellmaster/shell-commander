package io.github.spellmaster.shell.server.operation;

import com.sun.nio.file.ExtendedOpenOption;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.FailureResponse;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static io.github.spellmaster.shell.server.operation.OperationFixture.read;
import static io.github.spellmaster.shell.server.operation.OperationFixture.write;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Жодна операція не знищує даних, яких користувач не просив видаляти чи замінювати. */
class TransferSafetyTest {

    @TempDir
    Path tmp;
    private final OperationFixture f = new OperationFixture();

    @Test
    void cancellingReplacementKeepsExistingFile() throws IOException {
        byte[] data = new byte[4 * 1024 * 1024];
        Path big = write(tmp.resolve("src/big.bin"), "");
        Files.write(big, data);
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        write(dst.resolve("big.bin"), "цінний старий файл");

        OperationResponse r = new CopyOperation(List.of(big), dst,
                f.cancellingAfterFirstBytes(ConflictAction.REPLACE)).execute();
        assertEquals(OperationState.CANCELLED, r.state());
        assertEquals("цінний старий файл", read(dst.resolve("big.bin")));
        assertEquals(List.of("big.bin"), names(dst), "тимчасовий файл прибрано");
        assertEquals(0, r.processed());
        assertTrue(r.message().contains("(0 Б)"), r.message());
    }

    @Test
    void cancellingNewCopyLeavesNoPartialFile() throws IOException {
        Path big = write(tmp.resolve("src/big.bin"), "");
        Files.write(big, new byte[4 * 1024 * 1024]);
        Path dst = Files.createDirectory(tmp.resolve("dst"));

        OperationResponse r = new CopyOperation(List.of(big), dst,
                f.cancellingAfterFirstBytes(ConflictAction.SKIP)).execute();
        assertEquals(OperationState.CANCELLED, r.state());
        assertEquals(List.of(), names(dst));
    }

    @Test
    void failureInEarlierDirectoryDoesNotDeleteLaterSource() throws IOException {
        write(tmp.resolve("src/one/f"), "1");
        Path only = write(tmp.resolve("src/two/g"), "єдина копія");
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        write(dst.resolve("one/f/keep"), "k");
        write(dst.resolve("two/g/keep"), "k");

        OperationResponse r = new MoveOperation(List.of(tmp.resolve("src/one"), tmp.resolve("src/two")), dst,
                f.context(ConflictAction.REPLACE)).execute();
        assertEquals(OperationState.FAILED, r.state());
        assertEquals(2, r.failures().size());
        assertEquals("єдина копія", read(only));
    }

    @Test
    void mergingMoveLeavesOnlySkippedObjects() throws IOException {
        write(tmp.resolve("src/docs/new.txt"), "new");
        write(tmp.resolve("src/docs/same.txt"), "моє");
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        write(dst.resolve("docs/same.txt"), "чуже");

        new MoveOperation(List.of(tmp.resolve("src/docs")), dst, f.context(ConflictAction.SKIP)).execute();
        assertEquals(List.of("same.txt"), names(tmp.resolve("src/docs")), "переміщене не дублюється");
        assertEquals("new", read(dst.resolve("docs/new.txt")));
        assertEquals("чуже", read(dst.resolve("docs/same.txt")));
    }

    @Test
    void directoryConflictingWithFileCanBeRenamed() throws IOException {
        write(tmp.resolve("src/data.v2/a.txt"), "a");
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        write(dst.resolve("data.v2"), "це файл");

        OperationResponse r = new CopyOperation(List.of(tmp.resolve("src/data.v2")), dst,
                f.context(ConflictAction.RENAME)).execute();
        assertEquals(OperationState.COMPLETED, r.state(), r.message());
        assertEquals("a", read(dst.resolve("data.v2 (2)/a.txt")), "крапка в імені каталогу — не розширення");
        assertEquals("це файл", read(dst.resolve("data.v2")));
    }

    @Test
    void movesBetweenFileStores() throws IOException {
        byte[] data = new byte[2 * 1024 * 1024 + 7];
        data[data.length - 1] = 42;
        Path dir = Files.createDirectories(tmp.resolve("src/tree"));
        Files.write(dir.resolve("data.bin"), data);
        write(dir.resolve("sub/new.txt"), "нове");

        // архів ZIP — окреме сховище файлів, як інший диск
        try (FileSystem zip = FileSystems.newFileSystem(tmp.resolve("disk.zip"), Map.of("create", "true"))) {
            Path dst = Files.createDirectory(zip.getPath("/dst"));
            OperationResponse r = new MoveOperation(List.of(dir), dst, f.context()).execute();
            assertEquals(OperationState.COMPLETED, r.state(), r.failures().toString());
            assertEquals(4, r.processed());
            assertArrayEquals(data, Files.readAllBytes(dst.resolve("tree/data.bin")));
            assertEquals("нове", read(dst.resolve("tree/sub/new.txt")));
            assertFalse(Files.exists(dir));
        }
    }

    @Test
    void replacingBetweenFileStoresAsksOnlyOnce() throws IOException {
        Path a = write(tmp.resolve("src/a.txt"), "нове");
        try (FileSystem zip = FileSystems.newFileSystem(tmp.resolve("disk.zip"), Map.of("create", "true"))) {
            Path dst = Files.createDirectory(zip.getPath("/dst"));
            Files.writeString(dst.resolve("a.txt"), "старе");
            OperationResponse r = new MoveOperation(List.of(a), dst, f.context(ConflictAction.REPLACE)).execute();
            assertEquals(OperationState.COMPLETED, r.state(), r.failures().toString());
            assertEquals("нове", read(dst.resolve("a.txt")));
            assertFalse(Files.exists(a));
            assertEquals(1, f.conflicts.size());
        }
    }

    /** Поки файл копіюється, інший клієнт створює в призначенні файл із таким самим іменем. */
    @Test
    @Timeout(30)
    void nameTakenDuringCopyIsOrdinaryConflict() throws IOException {
        Path a = write(tmp.resolve("src/a.bin"), "");
        Files.write(a, new byte[4 * 1024 * 1024]);
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        OperationContext[] self = new OperationContext[1];
        int[] asked = {0};
        self[0] = new OperationContext(7, 1, message -> {
            if (message instanceof ProgressResponse p && p.processedBytes() > 0 && !Files.exists(dst.resolve("a.bin"))) {
                try {
                    Files.writeString(dst.resolve("a.bin"), "файл іншого клієнта");
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            } else if (message instanceof ConflictResponse) {
                asked[0]++;
                self[0].decide(ConflictAction.RENAME, false);
            } else if (message instanceof FailureResponse) {
                self[0].proceed(false);
            }
        }, null, Clock.systemUTC(), Duration.ZERO);

        OperationResponse r = new CopyOperation(List.of(a), dst, self[0]).execute();

        assertEquals(OperationState.COMPLETED, r.state(), r.failures().toString());
        assertEquals(1, asked[0]);
        assertEquals("файл іншого клієнта", read(dst.resolve("a.bin")));
        assertEquals(List.of("a (2).bin", "a.bin"), names(dst));
    }

    /** Поки файл копіюється на інший диск, інший клієнт записує в нього нове. */
    @Test
    @Timeout(30)
    void moveDoesNotDeleteSourceChangedByAnotherClient() throws IOException {
        Path a = write(tmp.resolve("src/a.bin"), "");
        Files.write(a, new byte[4 * 1024 * 1024]);
        try (FileSystem zip = FileSystems.newFileSystem(tmp.resolve("disk.zip"), Map.of("create", "true"))) {
            Path dst = Files.createDirectory(zip.getPath("/dst"));
            OperationContext[] self = new OperationContext[1];
            boolean[] changed = {false};
            self[0] = new OperationContext(7, 1, message -> {
                if (message instanceof ProgressResponse p && p.processedBytes() > 0 && !changed[0]) {
                    changed[0] = true;
                    try {
                        Files.writeString(a, "зміни іншого клієнта");
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                } else if (message instanceof FailureResponse) {
                    self[0].proceed(false);
                }
            }, null, Clock.systemUTC(), Duration.ZERO);

            OperationResponse r = new MoveOperation(List.of(a), dst, self[0]).execute();

            assertTrue(changed[0]);
            assertTrue(Files.exists(a), "змінене джерело не видалено");
            assertEquals("зміни іншого клієнта", read(a));
            assertEquals(OperationState.FAILED, r.state());
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void failedMoveDoesNotDeleteFileBeingReplaced() throws IOException {
        Path a = write(tmp.resolve("src/a.txt"), "нове");
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        write(dst.resolve("a.txt"), "старе");
        // інша «програма» не дозволяє перемістити джерело
        try (SeekableByteChannel ignored = Files.newByteChannel(a, StandardOpenOption.READ,
                ExtendedOpenOption.NOSHARE_DELETE)) {
            OperationResponse r = new MoveOperation(List.of(a), dst, f.context(ConflictAction.REPLACE)).execute();
            assertEquals(OperationState.FAILED, r.state());
            assertEquals("старе", read(dst.resolve("a.txt")));
            assertEquals("нове", read(a));
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void deletingJunctionKeepsItsTarget() throws Exception {
        Path victim = write(tmp.resolve("outside/important.txt"), "не видаляти");
        Path del = Files.createDirectory(tmp.resolve("del"));
        Path link = junction(del.resolve("link"), tmp.resolve("outside"));

        OperationResponse r = new DeleteOperation(List.of(del), f.context()).execute();
        assertEquals(OperationState.COMPLETED, r.state(), r.failures().toString());
        assertEquals(2, r.processed(), "каталог і саме посилання");
        assertFalse(Files.exists(link, LinkOption.NOFOLLOW_LINKS));
        assertEquals("не видаляти", read(victim));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void junctionToMissingDirectoryCanBeDeleted() throws Exception {
        Path goal = Files.createDirectory(tmp.resolve("goal"));
        Path link = junction(tmp.resolve("link"), goal);
        Files.delete(goal);

        OperationResponse r = new DeleteOperation(List.of(link), f.context()).execute();
        assertEquals(OperationState.COMPLETED, r.state(), r.failures().toString());
        assertFalse(Files.exists(link, LinkOption.NOFOLLOW_LINKS));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void copyDoesNotFollowJunctions() throws Exception {
        Path tree = Files.createDirectory(tmp.resolve("tree"));
        write(tree.resolve("a.txt"), "a");
        junction(tree.resolve("loop"), tree);
        Path dst = Files.createDirectory(tmp.resolve("dst"));

        OperationResponse r = new CopyOperation(List.of(tree), dst, f.context()).execute();
        assertEquals(OperationState.FAILED, r.state());
        assertEquals(1, r.failures().size());
        assertEquals("a", read(dst.resolve("tree/a.txt")));
        assertFalse(Files.exists(dst.resolve("tree/loop")));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void movingJunctionMovesOnlyTheLink() throws Exception {
        Path victim = write(tmp.resolve("outside/important.txt"), "не чіпати");
        Path src = Files.createDirectory(tmp.resolve("src"));
        Path link = junction(src.resolve("link"), tmp.resolve("outside"));
        Path dst = Files.createDirectory(tmp.resolve("dst"));

        OperationResponse r = new MoveOperation(List.of(link), dst, f.context()).execute();
        assertEquals(OperationState.COMPLETED, r.state(), r.failures().toString());
        assertEquals("не чіпати", read(victim));
        assertEquals("не чіпати", read(dst.resolve("link/important.txt")));
        assertFalse(Files.exists(link, LinkOption.NOFOLLOW_LINKS));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void copyingThroughAliasCannotDestroySource() throws Exception {
        Path file = write(tmp.resolve("real/a.txt"), "вміст");
        Path alias = junction(tmp.resolve("alias"), tmp.resolve("real"));

        OperationResponse r = new CopyOperation(List.of(file), alias, f.context(ConflictAction.REPLACE)).execute();
        assertEquals(OperationState.FAILED, r.state());
        assertTrue(r.message().contains("уже знаходиться"), r.message());
        assertEquals("вміст", read(file));
    }

    /** З'єднання каталогів (junction) не потребує прав адміністратора. */
    private static Path junction(Path link, Path goal) throws IOException, InterruptedException {
        Process p = new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), goal.toString())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertEquals(0, p.waitFor(), "mklink /J");
        return link;
    }

    private static List<String> names(Path dir) throws IOException {
        try (var entries = Files.list(dir)) {
            return entries.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }
}
