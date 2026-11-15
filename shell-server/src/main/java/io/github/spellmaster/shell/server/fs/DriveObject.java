package io.github.spellmaster.shell.server.fs;

import io.github.spellmaster.shell.common.model.DriveInfo;
import io.github.spellmaster.shell.common.model.DriveType;

import java.nio.file.Path;

/**
 * Диск — кореневий каталог файлової системи.
 *
 * @param path       корінь, наприклад {@code C:\}
 * @param name       корінь у вигляді рядка
 * @param label      мітка тому
 * @param type       тип диска
 * @param fileSystem файлова система (NTFS, FAT32 тощо)
 * @param totalSpace загальний обсяг у байтах
 * @param freeSpace  вільний обсяг у байтах
 * @param ready      диск доступний; якщо ні (немає носія, мережевий ресурс відключено) — обсяги дорівнюють 0
 */
public record DriveObject(Path path, String name, String label, DriveType type, String fileSystem,
                          long totalSpace, long freeSpace, boolean ready) implements FsObject {

    @Override
    public boolean isContainer() {
        return true;
    }

    /** Подання для передавання клієнту. */
    public DriveInfo toInfo() {
        return new DriveInfo(name, label, type, fileSystem, totalSpace, freeSpace, ready);
    }
}
