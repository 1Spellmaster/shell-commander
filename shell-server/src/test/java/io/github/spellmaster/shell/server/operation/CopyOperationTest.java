package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.server.dao.LogRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.Random;

import static io.github.spellmaster.shell.server.operation.OperationFixture.read;
import static io.github.spellmaster.shell.server.operation.OperationFixture.write;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CopyOperationTest {

    @TempDir
    Path tmp;
    private Path src;
    private Path dst;
    private final OperationFixture f = new OperationFixture();

    @BeforeEach
    void setUp() throws IOException {
        src = Files.createDirectory(tmp.resolve("джерело"));
        dst = Files.createDirectory(tmp.resolve("призначення"));
    }

    private OperationResponse copy(List<Path> sources, Path target, ConflictAction action) {
        return new CopyOperation(sources, target, f.context(action)).execute();
    }

    @Test
    void copiesFileWithContentAndTime() throws IOException {
        Path a = write(src.resolve("звіт.txt"), "вміст");
        Instant time = Instant.parse("2026-01-02T03:04:05Z");
        Files.setLastModifiedTime(a, FileTime.from(time));

        OperationResponse r = copy(List.of(a), dst, ConflictAction.SKIP);
        assertEquals(OperationState.COMPLETED, r.state(), r.message());
        assertEquals(OperationType.COPY, r.operation());
        assertEquals(7, r.requestId());
        assertEquals(1, r.processed());
        assertEquals("вміст", read(dst.resolve("звіт.txt")));
        assertEquals(time, Files.getLastModifiedTime(dst.resolve("звіт.txt")).toInstant());
        assertTrue(Files.exists(a), "джерело лишається");
        assertTrue(r.message().startsWith("Скопійовано 1 об’єкт (10 Б)"), r.message());

        LogRecord log = f.log.getFirst();
        assertEquals(OperationType.COPY, log.operation());
        assertEquals(a.toString(), log.source());
        assertEquals(dst.toString(), log.target());
        assertEquals(OperationState.COMPLETED, log.result());
    }

    @Test
    void copiesDirectoryTree() throws IOException {
        write(src.resolve("project/src/Main.java"), "class Main {}");
        write(src.resolve("project/README.md"), "# Проєкт");
        Files.createDirectories(src.resolve("project/empty"));

        OperationResponse r = copy(List.of(src.resolve("project")), dst, ConflictAction.SKIP);
        assertEquals(OperationState.COMPLETED, r.state(), r.message());
        assertEquals(5, r.processed(), "3 каталоги + 2 файли");
        assertEquals("class Main {}", read(dst.resolve("project/src/Main.java")));
        assertEquals("# Проєкт", read(dst.resolve("project/README.md")));
        assertTrue(Files.isDirectory(dst.resolve("project/empty")));

        assertEquals(-1, f.progress().getFirst().totalItems(), "поки обсяг підраховується");
        ProgressResponse first = f.progress().stream().filter(p -> p.totalItems() >= 0).findFirst().orElseThrow();
        assertEquals(5, first.totalItems());
        assertEquals(0, first.processedItems());
        assertEquals(r.processed(), f.progress().getLast().processedItems());
    }

    @Test
    void largeFileIsCopiedInChunksWithProgress() throws IOException {
        byte[] data = new byte[3 * 1024 * 1024 + 123];
        new Random(42).nextBytes(data);
        Path big = Files.write(src.resolve("big.bin"), data);

        OperationResponse r = copy(List.of(big), dst, ConflictAction.SKIP);
        assertEquals(OperationState.COMPLETED, r.state());
        assertArrayEquals(data, Files.readAllBytes(dst.resolve("big.bin")));
        assertTrue(f.progress().stream().anyMatch(p -> p.processedBytes() > 0 && p.processedBytes() < data.length),
                "хід виконання всередині великого файлу");
        assertEquals(data.length, f.progress().getLast().processedBytes());
    }

    @Test
    void conflictSkipKeepsExistingFile() throws IOException {
        Path a = write(src.resolve("a.txt"), "нове");
        write(dst.resolve("a.txt"), "старе");
        OperationResponse r = copy(List.of(a), dst, ConflictAction.SKIP);
        assertEquals(OperationState.COMPLETED, r.state());
        assertEquals("старе", read(dst.resolve("a.txt")));
        assertEquals(List.of(a), f.conflicts);
        assertTrue(r.message().startsWith("Скопійовано 0 об’єктів (0 Б)"), r.message());
        assertTrue(r.message().contains("пропущено 1 об’єкт (уже існують)"), r.message());
    }

    @Test
    void conflictReplaceOverwrites() throws IOException {
        Path a = write(src.resolve("a.txt"), "нове");
        write(dst.resolve("a.txt"), "старе, довше за нове");
        assertEquals(OperationState.COMPLETED, copy(List.of(a), dst, ConflictAction.REPLACE).state());
        assertEquals("нове", read(dst.resolve("a.txt")));
    }

    @Test
    void conflictRenameKeepsBoth() throws IOException {
        Path a = write(src.resolve("a.txt"), "нове");
        write(dst.resolve("a.txt"), "старе");
        write(dst.resolve("a (2).txt"), "ще старіше");
        assertEquals(OperationState.COMPLETED, copy(List.of(a), dst, ConflictAction.RENAME).state());
        assertEquals("старе", read(dst.resolve("a.txt")));
        assertEquals("нове", read(dst.resolve("a (3).txt")));
    }

    @Test
    void sameNamedDirectoriesAreMerged() throws IOException {
        write(src.resolve("docs/new.txt"), "new");
        write(dst.resolve("docs/old.txt"), "old");
        OperationResponse r = copy(List.of(src.resolve("docs")), dst, ConflictAction.SKIP);
        assertEquals(OperationState.COMPLETED, r.state(), r.message());
        assertTrue(Files.exists(dst.resolve("docs/new.txt")) && Files.exists(dst.resolve("docs/old.txt")));
        assertTrue(f.conflicts.isEmpty(), "однойменний каталог — не конфлікт");
    }

    @Test
    void cancellingOnConflictStopsOperation() throws IOException {
        Path a = write(src.resolve("a.txt"), "1");
        Path b = write(src.resolve("b.txt"), "2");
        write(dst.resolve("a.txt"), "old");
        OperationResponse r = copy(List.of(a, b), dst, null);
        assertEquals(OperationState.CANCELLED, r.state());
        assertFalse(Files.exists(dst.resolve("b.txt")), "після скасування наступні об’єкти не обробляються");
    }

    @Test
    void cancelledBeforeStartCopiesNothing() throws IOException {
        Path a = write(src.resolve("a.txt"), "1");
        OperationContext ctx = f.context();
        ctx.cancel();
        OperationResponse r = new CopyOperation(List.of(a), dst, ctx).execute();
        assertEquals(OperationState.CANCELLED, r.state());
        assertFalse(Files.exists(dst.resolve("a.txt")));
        assertEquals(OperationState.CANCELLED, f.log.getFirst().result());
    }

    @Test
    void invalidParametersFailWithExplanation() throws IOException {
        Path dir = Files.createDirectories(src.resolve("dir/inner"));
        write(src.resolve("x.txt"), "x");
        assertFail(List.of(src.resolve("немає.txt")), dst, "немає.txt» не знайдено");
        assertFail(List.of(src.resolve("x.txt")), dst.resolve("нема"), "не знайдено");
        assertFail(List.of(src.resolve("x.txt")), src.resolve("x.txt"), "не є каталогом");
        assertFail(List.of(src.resolve("dir")), dir, "у самого себе");
        assertFail(List.of(src.resolve("x.txt")), src, "уже знаходиться в каталозі");
        assertEquals(5, f.log.size(), "невдалі спроби теж записуються в журнал");
        assertTrue(f.log.stream().allMatch(l -> l.result() == OperationState.FAILED));
    }

    private void assertFail(List<Path> sources, Path target, String fragment) {
        OperationResponse r = copy(sources, target, ConflictAction.SKIP);
        assertEquals(OperationState.FAILED, r.state());
        assertTrue(r.message().contains(fragment), r.message());
        assertEquals(0, r.processed());
    }

    /**
     * НФВ-02: системний файл, чиїх властивостей не прочитати (SAM), — це не «не знайдено»: користувач має
     * побачити справжню причину. Файл лише читається.
     */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void inaccessibleSourceIsNotReportedAsMissing() throws IOException {
        Path sam = Path.of(System.getenv("SystemRoot"), "System32", "config", "SAM");
        Path dst = java.nio.file.Files.createDirectories(tmp.resolve("sam-dst"));

        OperationResponse r = new CopyOperation(List.of(sam), dst, f.context()).execute();

        assertEquals(OperationState.FAILED, r.state());
        assertFalse(r.message().contains("не знайдено"), r.message());
        assertTrue(r.message().contains("SAM"), r.message());
        assertTrue(Files.notExists(dst.resolve("SAM")));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void unreadableFileIsReportedAndOthersCopied() throws IOException {
        Path locked = write(src.resolve("data/locked.db"), "секрет");
        write(src.resolve("data/free.txt"), "вільний");
        try (FileChannel ch = FileChannel.open(locked, StandardOpenOption.WRITE);
             FileLock ignored = ch.lock()) {
            OperationResponse r = copy(List.of(src.resolve("data")), dst, ConflictAction.SKIP);
            assertEquals(OperationState.FAILED, r.state(), r.message());
            assertEquals(1, r.failures().size());
            assertEquals(locked.toString(), r.failures().getFirst().path());
            assertTrue(r.message().contains("не вдалося обробити: 1"), r.message());
            assertEquals("вільний", read(dst.resolve("data/free.txt")));
            assertFalse(Files.exists(dst.resolve("data/locked.db")), "частково скопійований файл видаляється");
        }
    }
}
