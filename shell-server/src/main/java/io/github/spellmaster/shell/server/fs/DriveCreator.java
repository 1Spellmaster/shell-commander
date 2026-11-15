package io.github.spellmaster.shell.server.fs;

import io.github.spellmaster.shell.common.model.DriveType;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

/**
 * Творець дисків: отримує від сховища файлів ({@link FileStore}) мітку, файлову систему, тип і обсяг.
 * Якщо диск не готовий (у пристрої немає носія, мережевий ресурс відключено), об'єкт усе одно
 * створюється — з ознакою {@code ready = false}, щоб диск було видно в переліку.
 */
public final class DriveCreator extends FsObjectCreator {

    @Override
    protected FsObject createObject(Path path, BasicFileAttributes attrs) {
        Path root = path.getRoot() != null ? path.getRoot() : path;
        String name = root.toString();
        try {
            FileStore store = Files.getFileStore(root);
            long total = store.getTotalSpace();
            long free = Math.min(store.getUnallocatedSpace(), total);
            return new DriveObject(root, name, store.name(), type(root, store), store.type(), total, free, true);
        } catch (IOException | SecurityException e) {
            return new DriveObject(root, name, "", type(root, null), "", 0, 0, false);
        }
    }

    /**
     * Тип диска. Знімні й оптичні диски розпізнаються за атрибутами тому Windows, мережеві —
     * за шляхом виду {@code \\сервер\ресурс}; в інших випадках диск вважається локальним.
     */
    private static DriveType type(Path root, FileStore store) {
        if (root.toString().startsWith("\\\\")) {
            return DriveType.NETWORK;
        }
        if (store == null) {
            return DriveType.UNKNOWN;
        }
        if (flag(store, "volume:isCdrom")) {
            return DriveType.CD_ROM;
        }
        if (flag(store, "volume:isRemovable")) {
            return DriveType.REMOVABLE;
        }
        return DriveType.FIXED;
    }

    private static boolean flag(FileStore store, String attribute) {
        try {
            return Boolean.TRUE.equals(store.getAttribute(attribute));
        } catch (IOException | UnsupportedOperationException e) {
            return false;  // атрибут є лише у Windows
        }
    }
}
