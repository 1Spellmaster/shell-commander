package io.github.spellmaster.shell.common.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FileInfoTest {

    private static final Instant TIME = Instant.parse("2026-11-15T10:00:00Z");

    private static FileInfo file(String name) {
        return new FileInfo(name, "C:\\Temp\\" + name, false, 10, TIME, false);
    }

    @ParameterizedTest(name = "{0} → «{1}» + «{2}»")
    @CsvSource(delimiter = '|', emptyValue = "", value = {
            "report.txt      | report      | txt",
            "archive.tar.gz  | archive.tar | gz",
            "README          | README      | ''",
            ".gitignore      | .gitignore  | ''",
            "name.           | name.       | ''",
            "Звіт.DOCX       | Звіт        | DOCX",
    })
    void splitsNameAndExtension(String name, String base, String extension) {
        FileInfo f = file(name);
        assertEquals(extension, f.extension());
        assertEquals(base, f.baseName());
    }

    @Test
    void directoryHasNoExtension() {
        FileInfo dir = new FileInfo("project.v2", "D:\\project.v2", true, 0, TIME, false);
        assertEquals("", dir.extension());
        assertEquals("project.v2", dir.baseName());
    }

    @Test
    void rejectsInvalidSizes() {
        assertThrows(IllegalArgumentException.class, () -> new FileInfo("a", "C:\\a", false, -1, TIME, false));
        assertThrows(IllegalArgumentException.class, () -> new FileInfo("d", "C:\\d", true, 5, TIME, false));
    }

    @Test
    void driveUsedSpace() {
        DriveInfo c = new DriveInfo("C:\\", "System", DriveType.FIXED, "NTFS", 500, 120, true);
        assertEquals(380, c.usedSpace());
        assertThrows(IllegalArgumentException.class,
                () -> new DriveInfo("D:\\", "", DriveType.FIXED, "NTFS", 100, 200, true));
    }

    @Test
    void driveDefaultsForMissingValues() {
        DriveInfo e = new DriveInfo("E:\\", null, null, null, 0, 0, false);
        assertEquals("", e.label());
        assertEquals(DriveType.UNKNOWN, e.type());
        assertEquals("", e.fileSystem());
    }

    @Test
    void logEntryKeepsOnlyFinalStates() {
        assertThrows(IllegalArgumentException.class, () -> new LogEntry(1, TIME, "admin", OperationType.COPY,
                "C:\\a", "D:\\", OperationState.RUNNING, null));
    }
}
