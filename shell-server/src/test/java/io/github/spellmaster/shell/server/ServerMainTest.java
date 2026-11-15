package io.github.spellmaster.shell.server;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerMainTest {

    @TempDir
    Path dir;

    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private final PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8);

    private String output() {
        return buffer.toString(StandardCharsets.UTF_8);
    }

    @Test
    void firstStartCreatesDatabaseAndHintsHowToAddUser() {
        Path config = dir.resolve("server.properties");
        int code = ServerMain.run(new String[]{"--config", config.toString()}, out);
        assertEquals(0, code);
        assertTrue(Files.isRegularFile(dir.resolve("shell.db")));
        assertTrue(output().contains("користувачів: 0"), output());
        assertTrue(output().contains("--add-user"), output());
    }

    @Test
    void listUsersOnEmptyDatabase() {
        int code = ServerMain.run(new String[]{"--config", dir.resolve("server.properties").toString(), "--list-users"}, out);
        assertEquals(0, code);
        assertTrue(output().contains("Користувачів немає"), output());
    }

    @Test
    void badArgumentsPrintUsage() {
        assertEquals(2, ServerMain.run(new String[]{"--unknown"}, out));
        assertTrue(output().contains("Невідомий ключ") && output().contains("--add-user <логін>"), output());
        buffer.reset();
        assertEquals(0, ServerMain.run(new String[]{"--help"}, out));
        assertTrue(output().startsWith("Використання:"), output());
    }

    @Test
    void invalidConfigIsReported() throws Exception {
        Path config = dir.resolve("server.properties");
        Files.writeString(config, "port=0\n");
        assertEquals(1, ServerMain.run(new String[]{"--config", config.toString()}, out));
        assertTrue(output().contains("Порт має бути"), output());
    }
}
