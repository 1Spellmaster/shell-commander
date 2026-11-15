package io.github.spellmaster.shell.server.fs;

import io.github.spellmaster.shell.common.model.FileInfo;

import java.nio.file.Path;
import java.time.Instant;

/**
 * Каталог.
 *
 * @param path     повний шлях
 * @param name     ім'я каталогу
 * @param modified час останньої зміни
 * @param hidden   прихований каталог
 */
public record DirectoryObject(Path path, String name, Instant modified, boolean hidden) implements FsObject {

    @Override
    public boolean isContainer() {
        return true;
    }

    /** Подання для передавання клієнту (розмір каталогу не обчислюється й дорівнює 0). */
    public FileInfo toInfo() {
        return new FileInfo(name, path.toString(), true, 0, modified, hidden);
    }
}
