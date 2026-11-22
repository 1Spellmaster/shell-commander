package io.github.spellmaster.shell.server.operation;

import com.sun.nio.file.ExtendedOpenOption;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

import static io.github.spellmaster.shell.server.operation.OperationFixture.read;
import static io.github.spellmaster.shell.server.operation.OperationFixture.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Сценарій 2: після помилки об'єкта користувач вирішує, продовжувати чи скасувати. */
@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class FailurePauseTest {

    @TempDir
    Path tmp;
    private final OperationFixture f = new OperationFixture();

    /** Джерела a, b, c, d; однойменні каталоги призначення файлами не замінити — це помилки a, b, c. */
    private List<Path> threeFailuresThenSuccess() throws IOException {
        List<Path> sources = new ArrayList<>();
        for (String name : List.of("a", "b", "c", "d")) {
            sources.add(write(tmp.resolve("src/" + name), "нове " + name));
            if (!name.equals("d")) {
                Files.createDirectories(tmp.resolve("dst/" + name));
            }
        }
        return sources;
    }

    private OperationResponse copy(List<Path> sources) {
        return new CopyOperation(sources, tmp.resolve("dst"), f.context(ConflictAction.REPLACE)).execute();
    }

    @Test
    void everyFailureWaitsAndContinueGoesOn() throws IOException {
        List<Path> sources = threeFailuresThenSuccess();
        OperationResponse r = copy(sources);

        assertEquals(3, f.pauses.size());
        assertEquals(7, f.pauses.getFirst().requestId());
        assertEquals(r.failures(), f.pauses.stream().map(p -> p.failure()).toList());
        assertEquals(OperationState.FAILED, r.state());
        assertEquals("нове d", read(tmp.resolve("dst/d")));
    }

    @Test
    void continueForAllAsksOnceButListsEveryFailure() throws IOException {
        List<Path> sources = threeFailuresThenSuccess();
        f.continueForAll = true;
        OperationResponse r = copy(sources);

        assertEquals(1, f.pauses.size());
        assertEquals(3, r.failures().size());
        assertEquals("нове d", read(tmp.resolve("dst/d")));
    }

    @Test
    void cancelStopsAtFailedObject() throws IOException {
        List<Path> sources = threeFailuresThenSuccess();
        f.cancelOnFailure = true;
        OperationResponse r = copy(sources);

        assertEquals(1, f.pauses.size());
        assertEquals(1, r.failures().size());
        assertEquals(OperationState.CANCELLED, r.state());
        assertEquals(OperationState.CANCELLED, f.log.getFirst().result());
        assertFalse(Files.exists(tmp.resolve("dst/d")));
    }

    @Test
    void moveAlsoWaitsAndCancelKeepsRemainingSources() throws IOException {
        List<Path> sources = threeFailuresThenSuccess();
        f.cancelOnFailure = true;
        OperationResponse r = new MoveOperation(sources, tmp.resolve("dst"),
                f.context(ConflictAction.REPLACE)).execute();

        assertEquals(1, f.pauses.size());
        assertEquals(OperationState.CANCELLED, r.state());
        assertTrue(sources.stream().allMatch(Files::exists));
    }

    @Test
    void invalidParametersEndWithoutQuestion() throws IOException {
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        OperationResponse r = new CopyOperation(List.of(tmp.resolve("немає")), dst, f.context()).execute();
        assertEquals(OperationState.FAILED, r.state());
        assertTrue(f.pauses.isEmpty(), "продовжувати нічого");
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void deniedDestinationIsNamedAndTemporaryFileIsGoneDuringPause() throws IOException {
        Path a = write(tmp.resolve("src/a.txt"), "нове");
        Path existing = write(tmp.resolve("dst/a.txt"), "старе");
        Files.setAttribute(existing, "dos:readonly", true);
        List<String> seen = new ArrayList<>();
        f.duringPause = () -> seen.addAll(names(existing.getParent()));
        try {
            OperationResponse r = new CopyOperation(List.of(a), existing.getParent(),
                    f.context(ConflictAction.REPLACE)).execute();
            assertEquals(OperationState.FAILED, r.state());
            assertEquals(a.toString(), f.pauses.getFirst().failure().path());
            assertEquals("Немає доступу до «" + existing + "»", f.pauses.getFirst().failure().reason());
            assertEquals(List.of("a.txt"), seen);
            assertEquals("старе", read(existing));
        } finally {
            Files.setAttribute(existing, "dos:readonly", false);
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void deniedMoveNamesBothPaths() throws IOException {
        Path a = write(tmp.resolve("src/a.txt"), "нове");
        Path existing = write(tmp.resolve("dst/a.txt"), "старе");
        Files.setAttribute(existing, "dos:readonly", true);
        try {
            new MoveOperation(List.of(a), existing.getParent(), f.context(ConflictAction.REPLACE)).execute();
            String reason = f.pauses.getFirst().failure().reason();
            assertTrue(reason.contains(a.toString()) && reason.contains(existing.toString()), reason);
            assertTrue(Files.exists(a));
        } finally {
            Files.setAttribute(existing, "dos:readonly", false);
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void cancelInsideDirectoryStopsTheWalk() throws IOException {
        for (String name : List.of("a", "b", "c")) {
            write(tmp.resolve("src/data/" + name), name);
        }
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        Path locked = tmp.resolve("src/data/b");
        f.cancelOnFailure = true;
        try (FileChannel channel = FileChannel.open(locked, StandardOpenOption.WRITE);
             FileLock ignored = channel.lock()) {
            OperationResponse r = new CopyOperation(List.of(tmp.resolve("src/data")), dst, f.context()).execute();
            assertEquals(OperationState.CANCELLED, r.state());
            assertTrue(f.pauses.getFirst().failure().reason().contains(locked.toString()), "помилка читання — джерело");
            assertEquals(List.of("a"), names(dst.resolve("data")), "оброблене лишається, решта не копіюється");
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void deleteOnlyListsFailures() throws IOException {
        Path busy = write(tmp.resolve("dir/busy.log"), "зайнято");
        try (SeekableByteChannel ignored = Files.newByteChannel(busy, StandardOpenOption.READ,
                ExtendedOpenOption.NOSHARE_DELETE)) {
            OperationResponse r = new DeleteOperation(List.of(tmp.resolve("dir")), f.context()).execute();
            assertEquals(1, r.failures().size());
            assertTrue(f.pauses.isEmpty(), "сценарій 3: пропуск і перелік наприкінці");
        }
    }

    private static List<String> names(Path dir) {
        try (var entries = Files.list(dir)) {
            return entries.map(p -> p.getFileName().toString()).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
