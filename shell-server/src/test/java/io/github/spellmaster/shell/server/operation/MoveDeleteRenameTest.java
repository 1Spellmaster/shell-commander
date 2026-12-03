package io.github.spellmaster.shell.server.operation;

import com.sun.nio.file.ExtendedOpenOption;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

import static io.github.spellmaster.shell.server.operation.OperationFixture.read;
import static io.github.spellmaster.shell.server.operation.OperationFixture.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MoveDeleteRenameTest {

    @TempDir
    Path tmp;
    private final OperationFixture f = new OperationFixture();

    // ------------------------------------------------------------------ переміщення

    @Test
    void movesFilesAndTreesWithinDrive() throws IOException {
        Path a = write(tmp.resolve("src/a.txt"), "a");
        write(tmp.resolve("src/tree/x/y.txt"), "y");
        Path dst = Files.createDirectory(tmp.resolve("dst"));

        OperationResponse r = new MoveOperation(List.of(a, tmp.resolve("src/tree")), dst, f.context()).execute();
        assertEquals(OperationState.COMPLETED, r.state(), r.message());
        assertEquals(4, r.processed(), "файл + каталоги tree і x + файл y");
        assertEquals("a", read(dst.resolve("a.txt")));
        assertEquals("y", read(dst.resolve("tree/x/y.txt")));
        assertFalse(Files.exists(a));
        assertFalse(Files.exists(tmp.resolve("src/tree")));
        assertTrue(r.message().startsWith("Переміщено 4 об’єкти"), r.message());
        assertEquals(OperationType.MOVE, f.log.getFirst().operation());
    }

    @Test
    void moveConflictsAndMerging() throws IOException {
        Path a = write(tmp.resolve("src/a.txt"), "нове");
        write(tmp.resolve("src/docs/new.txt"), "new");
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        write(dst.resolve("a.txt"), "старе");
        write(dst.resolve("docs/old.txt"), "old");

        OperationResponse skip = new MoveOperation(List.of(a), dst, f.context(ConflictAction.SKIP)).execute();
        assertEquals(OperationState.COMPLETED, skip.state());
        assertTrue(Files.exists(a), "пропущений файл лишається на місці");

        OperationResponse replace = new MoveOperation(List.of(a), dst, f.context(ConflictAction.REPLACE)).execute();
        assertEquals(OperationState.COMPLETED, replace.state(), replace.message());
        assertEquals("нове", read(dst.resolve("a.txt")));
        assertFalse(Files.exists(a));

        OperationResponse merge = new MoveOperation(List.of(tmp.resolve("src/docs")), dst, f.context()).execute();
        assertEquals(OperationState.COMPLETED, merge.state(), merge.message());
        assertTrue(Files.exists(dst.resolve("docs/new.txt")) && Files.exists(dst.resolve("docs/old.txt")));
        assertFalse(Files.exists(tmp.resolve("src/docs")));
    }

    @Test
    void cannotMoveDirectoryIntoItself() throws IOException {
        Path inner = Files.createDirectories(tmp.resolve("dir/inner"));
        OperationResponse r = new MoveOperation(List.of(tmp.resolve("dir")), inner, f.context()).execute();
        assertEquals(OperationState.FAILED, r.state());
        assertTrue(r.message().contains("перемістити каталог") && r.message().contains("у самого себе"), r.message());
        assertTrue(Files.exists(inner));
    }

    // ------------------------------------------------------------------ видалення

    @Test
    void deletesFilesAndTrees() throws IOException {
        Path a = write(tmp.resolve("a.txt"), "12345");
        write(tmp.resolve("tree/x/y.txt"), "y");
        Files.createDirectories(tmp.resolve("tree/empty"));

        OperationResponse r = new DeleteOperation(List.of(a, tmp.resolve("tree")), f.context()).execute();
        assertEquals(OperationState.COMPLETED, r.state(), r.message());
        assertEquals(5, r.processed());
        assertFalse(Files.exists(a));
        assertFalse(Files.exists(tmp.resolve("tree")));
        assertEquals("Видалено 5 об’єктів (6 Б)", r.message());
        assertEquals(OperationType.DELETE, f.log.getFirst().operation());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void readOnlyFileIsDeleted() throws IOException {
        Path ro = write(tmp.resolve("ro.txt"), "x");
        Files.setAttribute(ro, "dos:readonly", true);
        OperationResponse r = new DeleteOperation(List.of(ro), f.context()).execute();
        assertEquals(OperationState.COMPLETED, r.state(), r.message());
        assertFalse(Files.exists(ro));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void fileInUseIsSkippedAndListed() throws IOException {
        Path busy = write(tmp.resolve("dir/busy.log"), "використовується");
        write(tmp.resolve("dir/a.txt"), "a");
        write(tmp.resolve("dir/b.txt"), "b");
        // інша «програма» тримає файл відкритим і не дозволяє його видалити
        try (SeekableByteChannel ignored = Files.newByteChannel(busy, StandardOpenOption.READ,
                ExtendedOpenOption.NOSHARE_DELETE)) {
            OperationResponse r = new DeleteOperation(List.of(tmp.resolve("dir")), f.context()).execute();
            assertEquals(OperationState.FAILED, r.state(), r.message());
            assertEquals(1, r.failures().size(), "каталог, що лишився через зайнятий файл, окремо не називається");
            assertEquals(busy.toString(), r.failures().getFirst().path());
            assertFalse(Files.exists(tmp.resolve("dir/a.txt")));
            assertFalse(Files.exists(tmp.resolve("dir/b.txt")));
            assertTrue(Files.exists(busy));
            assertTrue(r.message().startsWith("Видалено 2 об’єкти") && r.message().endsWith("не вдалося обробити: 1"),
                    r.message());
        }
    }

    @Test
    void deleteValidation() throws IOException {
        OperationResponse missing = new DeleteOperation(List.of(tmp.resolve("немає")), f.context()).execute();
        assertEquals(OperationState.FAILED, missing.state());
        OperationResponse root = new DeleteOperation(List.of(tmp.getRoot()), f.context()).execute();
        assertTrue(root.message().startsWith("Не можна видалити весь диск"), root.message());
    }

    // ------------------------------------------------------------------ перейменування й створення каталогу

    @Test
    void renamesObject() throws IOException {
        Path a = write(tmp.resolve("draft.txt"), "d");
        OperationResponse ok = new RenameOperation(a, "final.txt", f.context()).execute();
        assertEquals(OperationState.COMPLETED, ok.state());
        assertEquals("«draft.txt» перейменовано на «final.txt»", ok.message());
        assertEquals("d", read(tmp.resolve("final.txt")));
        assertEquals(tmp.resolve("final.txt").toString(), f.log.getFirst().target());
    }

    /** Перейменування на ім'я пристрою відправило б файл у пристрій: воно відхиляється до будь-якої дії. */
    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
    void renameToDeviceNameIsRefused() throws IOException {
        Path a = write(tmp.resolve("дані.txt"), "цінне");
        for (String device : List.of("nul", "NUL.txt", "con", "com1.log")) {
            OperationResponse r = new RenameOperation(a, device, f.context()).execute();
            assertEquals(OperationState.FAILED, r.state(), device);
            assertTrue(r.message().contains("пристрою"), r.message());
            assertEquals("цінне", read(a), device + ": файл лишився на місці");
        }
    }

    @Test
    void takenNameIsConflictResolvedByUser() throws IOException {
        Path a = write(tmp.resolve("a.txt"), "a");
        Path taken = write(tmp.resolve("taken.txt"), "t");

        OperationResponse skip = new RenameOperation(a, "taken.txt", f.context(ConflictAction.SKIP)).execute();
        assertEquals(OperationState.COMPLETED, skip.state());
        assertEquals("«a.txt» не перейменовано; пропущено 1 об’єкт (уже існують)", skip.message());
        assertEquals("t", read(taken));

        OperationResponse cancel = new RenameOperation(a, "taken.txt", f.context(null)).execute();
        assertEquals(OperationState.CANCELLED, cancel.state());
        assertTrue(Files.exists(a));

        OperationResponse rename = new RenameOperation(a, "taken.txt", f.context(ConflictAction.RENAME)).execute();
        assertEquals("«a.txt» перейменовано на «taken (2).txt»", rename.message());
        assertEquals(tmp.resolve("taken (2).txt").toString(), f.log.getLast().target());

        Path second = tmp.resolve("taken (2).txt");
        OperationResponse replace =
                new RenameOperation(second, "taken.txt", f.context(ConflictAction.REPLACE)).execute();
        assertEquals(OperationState.COMPLETED, replace.state(), replace.failures().toString());
        assertEquals("a", read(taken));
        assertFalse(Files.exists(second));
        assertEquals(4, f.conflicts.size());
    }

    @Test
    void directoryIsNeverReplacedByRename() throws IOException {
        Path dir = Files.createDirectory(tmp.resolve("empty"));
        Path other = Files.createDirectory(tmp.resolve("other"));
        OperationResponse r = new RenameOperation(dir, "other", f.context(ConflictAction.REPLACE)).execute();
        assertEquals(OperationState.FAILED, r.state());
        assertTrue(Files.isDirectory(dir) && Files.isDirectory(other));
        assertEquals(OperationState.FAILED,
                new RenameOperation(dir, "empty.", f.context()).execute().state(), "крапка наприкінці імені");
    }

    @Test
    void hardLinkToSameFileIsConflictAndNotLost() throws IOException {
        Path a = write(tmp.resolve("a.txt"), "вміст");
        Path link = Files.createLink(tmp.resolve("b.txt"), a);
        OperationResponse r = new RenameOperation(a, "b.txt", f.context(ConflictAction.REPLACE)).execute();
        assertEquals(OperationState.FAILED, r.state());
        assertTrue(Files.exists(a) && Files.exists(link), "обидва імені лишаються");
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void changingOnlyCaseIsAllowedOnWindows() throws IOException {
        Path a = write(tmp.resolve("readme.txt"), "r");
        assertEquals(OperationState.COMPLETED, new RenameOperation(a, "README.txt", f.context()).execute().state());
        try (var names = Files.list(tmp)) {
            assertEquals(List.of("README.txt"), names.map(p -> p.getFileName().toString()).toList());
        }
    }

    @Test
    void mkdirCreatesNestedDirectoriesOnce() {
        Path nested = tmp.resolve("Нова папка/вкладена");
        OperationResponse r = new MkdirOperation(nested, f.context()).execute();
        assertEquals(OperationState.COMPLETED, r.state());
        assertEquals("Створено каталог «вкладена»", r.message());
        assertTrue(Files.isDirectory(nested));
        OperationResponse again = new MkdirOperation(nested, f.context()).execute();
        assertEquals(OperationState.FAILED, again.state());
        assertEquals("«вкладена» уже існує", again.message());
        assertEquals(OperationState.FAILED,
                new MkdirOperation(tmp.resolve("bad."), f.context()).execute().state());
    }

    // ------------------------------------------------------------------ творці операцій

    @Test
    void creatorsMakeOperationOfTheirType() throws IOException {
        Path a = write(tmp.resolve("a.txt"), "a");
        Path dst = Files.createDirectory(tmp.resolve("dst"));
        OperationContext ctx = f.context();
        var creators = OperationCreator.standard();
        assertEquals(java.util.EnumSet.allOf(OperationType.class), creators.keySet());

        OperationRequest copy = new OperationRequest(OperationType.COPY, List.of(a), dst, null);
        assertInstanceOf(CopyOperation.class, creators.get(OperationType.COPY).createOperation(copy, ctx));
        assertInstanceOf(MoveOperation.class, creators.get(OperationType.MOVE).createOperation(copy, ctx));
        assertInstanceOf(DeleteOperation.class, creators.get(OperationType.DELETE).createOperation(copy, ctx));
        assertInstanceOf(MkdirOperation.class, creators.get(OperationType.MKDIR).createOperation(copy, ctx));
        assertInstanceOf(RenameOperation.class, creators.get(OperationType.RENAME)
                .createOperation(new OperationRequest(OperationType.RENAME, List.of(a), null, "b.txt"), ctx));
        var criteria = new io.github.spellmaster.shell.common.model.SearchCriteria();
        criteria.setStartDirectory(tmp.toString());
        assertInstanceOf(SearchOperation.class, creators.get(OperationType.FIND)
                .createOperation(OperationRequest.search(criteria), ctx));

        OperationResponse r = creators.get(OperationType.COPY).run(copy, ctx);
        assertEquals(OperationState.COMPLETED, r.state());
        assertTrue(Files.exists(dst.resolve("a.txt")));
    }
}
