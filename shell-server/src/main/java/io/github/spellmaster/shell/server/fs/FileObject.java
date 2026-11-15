package io.github.spellmaster.shell.server.fs;

import io.github.spellmaster.shell.common.model.FileInfo;

import java.nio.file.Path;
import java.time.Instant;

/**
 * Файл.
 *
 * @param path     повний шлях
 * @param name     ім'я з розширенням
 * @param size     розмір у байтах
 * @param modified час останньої зміни
 * @param hidden   прихований файл
 */
public record FileObject(Path path, String name, long size, Instant modified, boolean hidden) implements FsObject {

    @Override
    public boolean isContainer() {
        return false;
    }

    /** Подання для передавання клієнту. */
    public FileInfo toInfo() {
        return new FileInfo(name, path.toString(), false, size, modified, hidden);
    }
}
