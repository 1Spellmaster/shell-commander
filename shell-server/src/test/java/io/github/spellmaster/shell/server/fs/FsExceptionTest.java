package io.github.spellmaster.shell.server.fs;

import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Пояснення помилок, які система повідомляє лише текстом (НФВ-02). */
class FsExceptionTest {

    private final Path path = Path.of("звіт.txt");

    @ParameterizedTest
    @ValueSource(strings = {
            "There is not enough space on the disk",
            "The disk is full",
            "No space left on device",
            "Недостатньо місця на диску",
            "Недостаточно места на диске"})
    void lackOfSpaceIsExplained(String systemText) {
        // запис у потік дає IOException, дії з файлами — FileSystemException
        for (IOException e : new IOException[]{
                new IOException(systemText), new FileSystemException("звіт.txt", null, systemText)}) {
            FsException explained = FsException.from(e, path);
            assertEquals(ErrorCode.IO_ERROR, explained.code());
            assertEquals("Бракує місця на диску для «звіт.txt»", explained.getMessage());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "The process cannot access the file because it is being used by another process",
            "The process cannot access the file because another process has locked a portion of the file",
            "Файл використовується іншим процесом",
            "Файл занят другим процессом"})
    void fileInUseIsExplained(String systemText) {
        for (IOException e : new IOException[]{
                new IOException(systemText), new FileSystemException("звіт.txt", null, systemText)}) {
            assertEquals("«звіт.txt» використовується іншою програмою", FsException.from(e, path).getMessage());
        }
    }

    @Test
    void otherReasonsKeepSystemText() {
        assertEquals("Помилка доступу до «звіт.txt»: The device is not ready",
                FsException.from(new IOException("The device is not ready"), path).getMessage());
    }
}
