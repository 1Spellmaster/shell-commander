package io.github.spellmaster.shell.server.config;

import io.github.spellmaster.shell.common.protocol.Protocol;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ServerConfigTest {

    @TempDir
    Path dir;

    @Test
    void defaultsWhenFileIsMissing() throws Exception {
        ServerConfig c = ServerConfig.load(dir.resolve("server.properties"));
        assertEquals(Protocol.DEFAULT_PORT, c.port());
        assertEquals(dir.resolve("shell.db").toAbsolutePath().normalize(), c.database());
    }

    @Test
    void readsPortAndRelativeDatabasePath() throws Exception {
        Path file = dir.resolve("server.properties");
        Files.writeString(file, "# налаштування\nport = 9001\ndatabase = data/мій.db\n", StandardCharsets.UTF_8);
        ServerConfig c = ServerConfig.load(file);
        assertEquals(9001, c.port());
        assertEquals(dir.resolve("data").resolve("мій.db").toAbsolutePath().normalize(), c.database());
    }

    @Test
    void absoluteDatabasePathIsKept() throws Exception {
        Path db = dir.resolve("elsewhere").resolve("x.db").toAbsolutePath();
        Path file = dir.resolve("server.properties");
        Files.writeString(file, "database=" + db.toString().replace("\\", "\\\\") + "\n", StandardCharsets.UTF_8);
        assertEquals(db, ServerConfig.load(file).database());
    }

    @Test
    void invalidPortIsRejected() throws Exception {
        Path file = dir.resolve("server.properties");
        Files.writeString(file, "port=abc\n");
        assertThrows(IllegalArgumentException.class, () -> ServerConfig.load(file));
        Files.writeString(file, "port=70000\n");
        assertThrows(IllegalArgumentException.class, () -> ServerConfig.load(file));
    }
}
