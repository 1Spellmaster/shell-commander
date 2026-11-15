package io.github.spellmaster.shell.common.model;

import java.util.Objects;

/**
 * Диск (кореневий каталог) файлової системи сервера.
 *
 * @param root       кореневий шлях, наприклад {@code C:\}
 * @param label      мітка тому; може бути порожньою
 * @param type       тип диска
 * @param fileSystem файлова система, наприклад {@code NTFS}; порожньо, якщо диск не готовий
 * @param totalSpace загальний обсяг у байтах
 * @param freeSpace  вільний обсяг у байтах
 * @param ready      диск доступний (є носій, мережевий ресурс підключено)
 */
public record DriveInfo(String root, String label, DriveType type, String fileSystem,
                        long totalSpace, long freeSpace, boolean ready) {

    public DriveInfo {
        Objects.requireNonNull(root, "root");
        label = label == null ? "" : label;
        type = type == null ? DriveType.UNKNOWN : type;
        fileSystem = fileSystem == null ? "" : fileSystem;
        if (totalSpace < 0 || freeSpace < 0 || freeSpace > totalSpace) {
            throw new IllegalArgumentException("Некоректний обсяг диска " + root + ": " + freeSpace + " з " + totalSpace);
        }
    }

    /** Зайнятий обсяг у байтах. */
    public long usedSpace() {
        return totalSpace - freeSpace;
    }
}
