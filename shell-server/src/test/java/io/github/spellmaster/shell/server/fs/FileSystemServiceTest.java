package io.github.spellmaster.shell.server.fs;

import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileSystemServiceTest {

    @TempDir
    Path dir;
    private final FileSystemService fs = new FileSystemService();

    @BeforeEach
    void createTree() throws IOException {
        Files.createDirectory(dir.resolve("src"));
        Files.createDirectory(dir.resolve("Їжак"));
        Files.createDirectory(dir.resolve("Архів"));
        Files.writeString(dir.resolve("b.txt"), "bb");
        Files.writeString(dir.resolve("A.txt"), "a");
        Files.writeString(dir.resolve("ялинка.png"), "png");
        Files.writeString(dir.resolve("src").resolve("Main.java"), "class Main {}");
    }

    private static List<String> names(FileSystemService.Listing listing) {
        return listing.entries().stream().map(FsObject::name).toList();
    }

    @Test
    void listsDirectoriesFirstThenFilesAlphabetically() throws FsException {
        FileSystemService.Listing listing = fs.list(dir.toString());
        assertEquals(List.of("src", "Архів", "Їжак", "A.txt", "b.txt", "ялинка.png"), names(listing));
        assertEquals(dir.toAbsolutePath().normalize(), listing.path());
        assertEquals(dir.toAbsolutePath().getParent(), listing.parent());
        assertInstanceOf(DirectoryObject.class, listing.entries().get(0));
        FileObject a = assertInstanceOf(FileObject.class, listing.entries().get(3));
        assertEquals(1, a.size());
    }

    @Test
    void emptyDirectoryAndNestedPath() throws FsException {
        assertTrue(fs.list(dir.resolve("Архів").toString()).entries().isEmpty());
        assertEquals(List.of("Main.java"), names(fs.list(dir + "\\src\\..\\src")));
    }

    @Test
    void rootOfDriveHasNoParent() throws FsException {
        Path root = dir.toAbsolutePath().getRoot();
        FileSystemService.Listing listing = fs.list(root.toString());
        assertNull(listing.parent());
        assertFalse(listing.entries().isEmpty());
        assertInstanceOf(DriveObject.class, fs.object(root.toString()));
    }

    @Test
    void objectReturnsFileOrDirectory() throws FsException {
        assertInstanceOf(FileObject.class, fs.object(dir.resolve("b.txt").toString()));
        assertInstanceOf(DirectoryObject.class, fs.object(dir.resolve("src").toString()));
        assertEquals(dir.resolve("src").toAbsolutePath(), fs.directory(dir.resolve("src").toString()));
    }

    @Test
    void missingPathIsNotFound() {
        FsException e = assertThrows(FsException.class, () -> fs.list(dir.resolve("немає").toString()));
        assertEquals(ErrorCode.NOT_FOUND, e.code());
        assertTrue(e.getMessage().endsWith("немає» не знайдено"), e.getMessage());
        assertEquals(ErrorCode.NOT_FOUND,
                assertThrows(FsException.class, () -> fs.object(dir.resolve("x.txt").toString())).code());
        assertEquals(ErrorCode.NOT_FOUND,
                assertThrows(FsException.class, () -> fs.directory(dir.resolve("x").toString())).code());
    }

    @Test
    void fileIsNotADirectory() {
        FsException e = assertThrows(FsException.class, () -> fs.list(dir.resolve("b.txt").toString()));
        assertEquals(ErrorCode.INVALID_ARGUMENT, e.code());
        assertTrue(e.getMessage().contains("не є каталогом"), e.getMessage());
        assertEquals(ErrorCode.INVALID_ARGUMENT,
                assertThrows(FsException.class, () -> fs.directory(dir.resolve("b.txt").toString())).code());
    }

    @Test
    void emptyRelativeAndMalformedPathsAreRejected() {
        for (String bad : new String[]{"", "   ", "src\\Main.java", "docs"}) {
            assertEquals(ErrorCode.INVALID_ARGUMENT, assertThrows(FsException.class, () -> fs.path(bad)).code(), bad);
        }
        assertEquals(ErrorCode.INVALID_ARGUMENT, assertThrows(FsException.class, () -> fs.path(null)).code());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void windowsSpecificPathErrors() {
        assertEquals(ErrorCode.INVALID_ARGUMENT,
                assertThrows(FsException.class, () -> fs.path("C:\\bad<name>|?.txt")).code());
        FsException noDrive = assertThrows(FsException.class, () -> fs.path("C:docs"));
        assertTrue(noDrive.getMessage().contains("має бути повним"), noDrive.getMessage());
    }

    @Test
    void drivesIncludeDriveOfTempDirectory() {
        List<DriveObject> drives = fs.drives();
        assertFalse(drives.isEmpty());
        String root = dir.toAbsolutePath().getRoot().toString();
        DriveObject drive = drives.stream().filter(d -> d.name().equalsIgnoreCase(root)).findFirst().orElseThrow();
        assertTrue(drive.ready());
        assertTrue(drive.totalSpace() > 0);
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void missingDriveIsUnavailable() {
        Set<String> existing = new HashSet<>();
        fs.drives().forEach(d -> existing.add(d.name().toUpperCase()));
        String free = null;
        for (char c = 'Z'; c >= 'D'; c--) {
            if (!existing.contains(c + ":\\")) {
                free = c + ":\\";
                break;
            }
        }
        String root = free;
        FsException list = assertThrows(FsException.class, () -> fs.list(root));
        assertEquals(ErrorCode.IO_ERROR, list.code());
        assertEquals("Диск " + root + " недоступний", list.getMessage());
        assertEquals("Диск " + root + " недоступний",
                assertThrows(FsException.class, () -> fs.object(root)).getMessage());
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(FsException.class, () -> fs.list(root + "Docs")).code());
    }
}
