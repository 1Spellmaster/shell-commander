package io.github.spellmaster.shell.server.fs;

import io.github.spellmaster.shell.common.model.DriveInfo;
import io.github.spellmaster.shell.common.model.FileInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FsObjectsTest {

    private static final Instant TIME = Instant.parse("2026-10-01T12:00:00Z");

    @TempDir
    Path dir;

    @Test
    void fileReadsNameSizeAndTime() throws IOException {
        Path file = Files.writeString(dir.resolve("звіт 2026.txt"), "12345");
        Files.setLastModifiedTime(file, FileTime.from(TIME));

        FileObject f = assertInstanceOf(FileObject.class, FsObjects.of(file));
        assertEquals("звіт 2026.txt", f.name());
        assertEquals(file.toAbsolutePath(), f.path());
        assertEquals(5, f.size());
        assertEquals(TIME, f.modified());
        assertFalse(f.hidden());
        assertFalse(f.isContainer());

        FileInfo info = f.toInfo();
        assertEquals(new FileInfo("звіт 2026.txt", file.toAbsolutePath().toString(), false, 5, TIME, false), info);
        assertEquals("txt", info.extension());
    }

    @Test
    void directoryHasZeroSize() throws IOException {
        Path sub = Files.createDirectory(dir.resolve("Проєкти"));
        Files.writeString(sub.resolve("a.txt"), "вміст каталогу не впливає на розмір");

        DirectoryObject d = assertInstanceOf(DirectoryObject.class, FsObjects.of(sub));
        assertEquals("Проєкти", d.name());
        assertTrue(d.isContainer());
        FileInfo info = d.toInfo();
        assertTrue(info.directory());
        assertEquals(0, info.size());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void hiddenAttributeIsReadOnWindows() throws IOException {
        Path file = Files.writeString(dir.resolve("secret.txt"), "x");
        Files.setAttribute(file, "dos:hidden", true);
        assertTrue(((FileObject) FsObjects.of(file)).hidden());

        Path sub = Files.createDirectory(dir.resolve("cache"));
        Files.setAttribute(sub, "dos:hidden", true);
        assertTrue(((DirectoryObject) FsObjects.of(sub)).hidden());
    }

    @Test
    void missingObjectIsReported() {
        assertThrows(NoSuchFileException.class, () -> FsObjects.file(dir.resolve("немає.txt"), null));
        assertThrows(NoSuchFileException.class, () -> FsObjects.directory(dir.resolve("немає"), null));
    }

    @Test
    void relativePathBecomesAbsoluteAndNormalized() throws IOException {
        Path file = Files.writeString(dir.resolve("a.txt"), "x");
        Path odd = dir.resolve("sub").resolve("..").resolve("a.txt");
        assertEquals(file.toAbsolutePath().normalize(), FsObjects.of(odd).path());
    }

    @Test
    void driveDescribesDriveOfTempDirectory() throws IOException {
        DriveObject drive = FsObjects.drive(dir);
        assertEquals(dir.toAbsolutePath().getRoot(), drive.path());
        assertEquals(dir.toAbsolutePath().getRoot().toString(), drive.name());
        assertTrue(drive.ready());
        assertTrue(drive.totalSpace() > 0);
        assertTrue(drive.freeSpace() <= drive.totalSpace());
        assertNotNull(drive.type());
        assertFalse(drive.fileSystem().isBlank());

        DriveInfo info = drive.toInfo();
        assertEquals(drive.totalSpace() - drive.freeSpace(), info.usedSpace());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void missingDriveIsNotReady() throws IOException {
        Set<String> existing = new HashSet<>();
        dir.getFileSystem().getRootDirectories().forEach(r -> existing.add(r.toString().toUpperCase()));
        String free = null;
        for (char c = 'Z'; c >= 'D'; c--) {
            if (!existing.contains(c + ":\\")) {
                free = c + ":\\";
                break;
            }
        }
        assertNotNull(free, "немає вільної літери диска для перевірки");
        DriveObject drive = FsObjects.drive(Path.of(free));
        assertFalse(drive.ready());
        assertEquals(0, drive.totalSpace());
        assertEquals(free, drive.name());
    }

    @Test
    void ofChoosesKindByPathAndAttributes() throws IOException {
        Path file = Files.writeString(dir.resolve("a.txt"), "x");
        Path sub = Files.createDirectory(dir.resolve("sub"));
        assertInstanceOf(FileObject.class, FsObjects.of(file));
        assertInstanceOf(DirectoryObject.class, FsObjects.of(sub));
        assertInstanceOf(DriveObject.class, FsObjects.of(dir.toAbsolutePath().getRoot()));
        assertInstanceOf(DirectoryObject.class,
                FsObjects.of(sub, Files.readAttributes(sub, java.nio.file.attribute.BasicFileAttributes.class)));
    }
}
