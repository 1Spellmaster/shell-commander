package io.github.spellmaster.shell.server;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerLoggingTest {

    @TempDir
    Path dir;

    @Test
    void clientDataCannotAddLines() throws IOException {
        Path log = dir.resolve("shell-server.log");

        ServerLogging.append(log, "Невдала спроба входу «x\r\n2099-01-01 00:00:00 INFO    Вхід: admin y»");

        List<String> lines = Files.readAllLines(log);
        assertEquals(1, lines.size());
        assertTrue(lines.getFirst().contains("x??2099-01-01") && lines.getFirst().endsWith("admin?y»"), lines.getFirst());
    }

    @Test
    void hugeEventIsShortened() throws IOException {
        Path log = dir.resolve("shell-server.log");

        ServerLogging.append(log, "x".repeat(100_000));

        assertTrue(Files.size(log) < 3_000);
    }
}
