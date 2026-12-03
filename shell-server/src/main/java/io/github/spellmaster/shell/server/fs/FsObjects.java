package io.github.spellmaster.shell.server.fs;

import io.github.spellmaster.shell.common.model.DriveType;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributes;

/**
 * Створення об'єктів файлової системи: файлів, каталогів і дисків. Шлях спершу стає повним
 * і нормалізованим, далі властивості читаються так, як потрібно для кожного виду об'єкта:
 * для файлу — розмір, час зміни й ознака «прихований», для каталогу — час і ознака,
 * для диска — мітка, тип і обсяг сховища ({@link FileStore}).
 */
public final class FsObjects {

    private FsObjects() {
    }

    /**
     * Об'єкт за шляхом: корінь диска, каталог або файл; властивості читаються з диска.
     *
     * @throws IOException якщо об'єкта немає або його властивості недоступні
     */
    public static FsObject of(Path path) throws IOException {
        Path p = normalize(path);
        if (p.getParent() == null) {
            return drive(p);
        }
        return Files.isDirectory(p) ? directory(p, null) : file(p, null);
    }

    /**
     * Об'єкт за шляхом і вже прочитаними атрибутами. Під час перегляду каталогу атрибути всіх
     * об'єктів надходять разом з іменами, і повторно читати їх для кожного файлу було б у багато
     * разів повільніше (НФВ-01).
     */
    public static FsObject of(Path path, BasicFileAttributes attrs) throws IOException {
        return attrs.isDirectory() ? directory(path, attrs) : file(path, attrs);
    }

    /**
     * Файл.
     *
     * @param known атрибути, якщо їх уже прочитано, інакше {@code null}
     */
    public static FileObject file(Path path, BasicFileAttributes known) throws IOException {
        Path p = normalize(path);
        BasicFileAttributes attrs = known != null ? known : attributes(p);
        return new FileObject(p, name(p), attrs.size(), attrs.lastModifiedTime().toInstant(), hidden(p, attrs));
    }

    /**
     * Каталог; його розмір не обчислюється.
     *
     * @param known атрибути, якщо їх уже прочитано, інакше {@code null}
     */
    public static DirectoryObject directory(Path path, BasicFileAttributes known) throws IOException {
        Path p = normalize(path);
        BasicFileAttributes attrs = known != null ? known : attributes(p);
        return new DirectoryObject(p, name(p), attrs.lastModifiedTime().toInstant(), hidden(p, attrs));
    }

    /**
     * Диск, якому належить шлях. Якщо диск не готовий (у пристрої немає носія, мережевий ресурс
     * відключено), об'єкт усе одно створюється — з ознакою {@code ready = false}, щоб диск було
     * видно в переліку, а спроба відкрити його завершувалася зрозумілим повідомленням.
     */
    public static DriveObject drive(Path path) {
        Path p = normalize(path);
        Path root = p.getRoot() != null ? p.getRoot() : p;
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

    private static Path normalize(Path path) {
        return path.toAbsolutePath().normalize();
    }

    /** Атрибути файлу чи каталогу; у Windows — разом з ознакою «прихований». */
    private static BasicFileAttributes attributes(Path path) throws IOException {
        if (path.getFileSystem().supportedFileAttributeViews().contains("dos")) {
            return Files.readAttributes(path, DosFileAttributes.class);
        }
        return Files.readAttributes(path, BasicFileAttributes.class);
    }

    /** Ознака «прихований»: атрибут Windows або ім'я, що починається з крапки, в інших системах. */
    private static boolean hidden(Path path, BasicFileAttributes attrs) {
        if (attrs instanceof DosFileAttributes dos) {
            return dos.isHidden();
        }
        Path name = path.getFileName();
        return name != null && name.toString().startsWith(".");
    }

    /** Ім'я об'єкта — остання частина шляху. */
    private static String name(Path path) {
        Path name = path.getFileName();
        return name != null ? name.toString() : path.toString();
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
