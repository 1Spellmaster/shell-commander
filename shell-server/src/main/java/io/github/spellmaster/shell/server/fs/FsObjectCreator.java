package io.github.spellmaster.shell.server.fs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributes;

/**
 * Творець об'єктів файлової системи — шаблон Factory Method.
 *
 * <p>Метод {@link #create(Path)} — спільна для всіх творців операція: вона перевіряє шлях
 * і викликає фабричний метод {@link #createObject}, який у кожному нащадку створює
 * об'єкт свого виду й по-своєму отримує його властивості ({@link FileCreator} — розмір і дату файлу,
 * {@link DirectoryCreator} — дату каталогу, {@link DriveCreator} — тип і обсяг диска).
 * Код, що працює з об'єктами (перегляд каталогу, перелік дисків, пошук, файлові операції),
 * залежить лише від цього класу та інтерфейсу {@link FsObject}.
 */
public abstract class FsObjectCreator {

    /**
     * Створює об'єкт файлової системи за шляхом; властивості об'єкта читаються з диска.
     *
     * @throws IOException якщо об'єкта немає або його властивості недоступні
     */
    public final FsObject create(Path path) throws IOException {
        return createObject(path.toAbsolutePath().normalize(), null);
    }

    /**
     * Створює об'єкт за шляхом і вже прочитаними атрибутами. Під час перегляду каталогу
     * атрибути всіх об'єктів надходять разом з іменами, і повторно читати їх для кожного
     * файлу було б у багато разів повільніше (НФВ-01).
     */
    public final FsObject create(Path path, BasicFileAttributes attrs) throws IOException {
        return createObject(path.toAbsolutePath().normalize(), attrs);
    }

    /**
     * Фабричний метод: створює об'єкт конкретного виду.
     *
     * @param attrs атрибути, якщо їх уже прочитано, інакше {@code null}
     */
    protected abstract FsObject createObject(Path path, BasicFileAttributes attrs) throws IOException;

    /** Атрибути файлу чи каталогу; у Windows — разом з ознакою «прихований». */
    protected static BasicFileAttributes attributes(Path path) throws IOException {
        if (path.getFileSystem().supportedFileAttributeViews().contains("dos")) {
            return Files.readAttributes(path, DosFileAttributes.class);
        }
        return Files.readAttributes(path, BasicFileAttributes.class);
    }

    /** Ознака «прихований»: атрибут Windows або ім'я, що починається з крапки, в інших системах. */
    protected static boolean hidden(Path path, BasicFileAttributes attrs) {
        if (attrs instanceof DosFileAttributes dos) {
            return dos.isHidden();
        }
        Path name = path.getFileName();
        return name != null && name.toString().startsWith(".");
    }

    /** Ім'я об'єкта — остання частина шляху. */
    protected static String name(Path path) {
        Path name = path.getFileName();
        return name != null ? name.toString() : path.toString();
    }
}
