package io.github.spellmaster.shell.common;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Де лежать налаштування: робочий каталог або папка даних користувача встановленої програми. */
class AppPathsTest {

    @AfterEach
    void tearDown() {
        System.clearProperty(AppPaths.USER_DATA_PROPERTY);
    }

    @Test
    void withoutPropertyFilesAreInWorkingDirectory() {
        assertEquals(Path.of("server.properties"), AppPaths.defaultFile("server.properties"));
        System.setProperty(AppPaths.USER_DATA_PROPERTY, "  ");
        assertEquals(Path.of("client.properties"), AppPaths.defaultFile("client.properties"));
    }

    @Test
    void installedProgramUsesAppData() {
        assertEquals(Path.of("C:\\Users\\Олена\\AppData\\Roaming", "Shell"),
                AppPaths.userDataDir("Shell", "C:\\Users\\Олена\\AppData\\Roaming", "C:\\Users\\Олена"));
        assertEquals(Path.of("C:\\Users\\Олена", "AppData", "Roaming", "Shell"),
                AppPaths.userDataDir("Shell", null, "C:\\Users\\Олена"), "без APPDATA — стандартне місце");

        System.setProperty(AppPaths.USER_DATA_PROPERTY, "Shell");
        Path file = AppPaths.defaultFile("client.properties");
        assertEquals("client.properties", file.getFileName().toString());
        assertEquals("Shell", file.getParent().getFileName().toString());
        assertEquals(true, file.isAbsolute());
    }
}
