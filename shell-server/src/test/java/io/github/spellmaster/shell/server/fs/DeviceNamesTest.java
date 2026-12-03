package io.github.spellmaster.shell.server.fs;

import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Імена пристроїв Windows (CON, NUL, COM1…): шлях із таким ім'ям веде до пристрою, тож «створений» каталог
 * не з'явиться, а записаний файл зникне. Сервер такі шляхи відхиляє, як і імена з крапкою чи пробілом у кінці.
 */
class DeviceNamesTest {

    @TempDir
    Path tmp;

    @ParameterizedTest
    @ValueSource(strings = {"CON", "con", "Prn", "aux", "NUL", "nul.txt", "nul.tar.gz", "con .txt", "COM1", "com9.log",
            "LPT1", "lpt0", "COM¹", "conin$", "CONOUT$"})
    void deviceNamesAreRecognised(String name) {
        assertTrue(PathNames.isDevice(name), name);
        assertTrue(PathNames.explanation(name).contains("пристрою"), PathNames.explanation(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"console", "nul2", "connect.txt", "com", "com10", "lpt", "auxiliary", "a.con", "my nul"})
    void ordinaryNamesAreAllowed(String name) {
        assertFalse(PathNames.isDevice(name), name);
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void deviceNameAnywhereInPathIsRefused() {
        FileSystemService fs = new FileSystemService();
        FsException e = assertThrows(FsException.class, () -> fs.path(tmp.resolve("CON").toString()));
        assertEquals(ErrorCode.INVALID_ARGUMENT, e.code());
        assertTrue(e.getMessage().contains("«CON»"), e.getMessage());
        assertThrows(FsException.class, () -> fs.path(tmp.resolve("nul.txt").resolve("x").toString()));
        assertDoesNotThrow(() -> fs.path(tmp.resolve("console").toString()));
    }
}
