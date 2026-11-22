package io.github.spellmaster.shell.server.fs;

import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.server.util.TextKeys;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.CollationKey;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

/**
 * Доступ до файлової системи сервера засобами Java NIO: перелік дисків (ФВ-04),
 * вміст каталогу (ФВ-02), перевірка шляхів. Об'єкти створюються творцями
 * {@link FsObjectCreator} (шаблон Factory Method), тому сервіс не залежить від того,
 * як саме отримуються властивості файлів, каталогів і дисків.
 */
public final class FileSystemService {

    private final FileSystem fileSystem;
    private final FsObjectCreator fileCreator = new FileCreator();
    private final FsObjectCreator directoryCreator = new DirectoryCreator();
    private final FsObjectCreator driveCreator = new DriveCreator();

    public FileSystemService() {
        this(FileSystems.getDefault());
    }

    FileSystemService(FileSystem fileSystem) {
        this.fileSystem = fileSystem;
    }

    /**
     * Вміст каталогу.
     *
     * @param path    каталог
     * @param parent  батьківський каталог або {@code null} для кореня диска
     * @param entries підкаталоги (спочатку) й файли за абеткою
     */
    public record Listing(Path path, Path parent, List<FsObject> entries) {
    }

    /** Диски сервера в порядку літер; неготові диски теж входять до переліку. */
    public List<DriveObject> drives() {
        List<DriveObject> result = new ArrayList<>();
        for (Path root : fileSystem.getRootDirectories()) {
            try {
                result.add((DriveObject) driveCreator.create(root));
            } catch (IOException e) {
                // творець дисків не кидає винятків: неготовий диск має ready = false
            }
        }
        return result;
    }

    /**
     * Перетворює текст на повний нормалізований шлях. Текст береться дослівно, разом із пробілами.
     *
     * @throws FsException якщо шлях порожній, некоректний, неповний (без диска) або Windows
     *                     сприйняла б його як шлях до іншого об'єкта ({@link PathNames})
     */
    public Path path(String text) throws FsException {
        if (text == null || text.isBlank()) {
            throw new FsException(ErrorCode.INVALID_ARGUMENT, "Шлях не задано");
        }
        Path path;
        try {
            path = fileSystem.getPath(text);
        } catch (InvalidPathException e) {
            throw new FsException(ErrorCode.INVALID_ARGUMENT, "Некоректний шлях «" + text + "»", e);
        }
        if (!path.isAbsolute()) {
            throw new FsException(ErrorCode.INVALID_ARGUMENT,
                    "Шлях «" + text + "» має бути повним (починатися з диска)");
        }
        Path normal = path.normalize();
        Optional<String> alias = PathNames.aliasIn(normal);
        if (alias.isPresent()) {
            throw new FsException(ErrorCode.INVALID_ARGUMENT, PathNames.explanation(alias.get()));
        }
        return normal;
    }

    /**
     * Наявний об'єкт файлової системи: файл, каталог або диск.
     *
     * @throws FsException якщо об'єкта немає або він недоступний
     */
    public FsObject object(String text) throws FsException {
        Path path = path(text);
        try {
            FsObject object = creatorFor(path).create(path);
            if (object instanceof DriveObject drive && !drive.ready()) {
                throw new FsException(ErrorCode.IO_ERROR, "Диск " + drive.name() + " недоступний");
            }
            return object;
        } catch (IOException e) {
            throw FsException.from(e, path);
        }
    }

    /**
     * Вміст каталогу або кореня диска.
     *
     * @throws FsException якщо каталогу немає, це не каталог або до нього немає доступу
     */
    public Listing list(String text) throws FsException {
        Path dir = path(text);
        if (!Files.isDirectory(dir)) {
            if (dir.getParent() == null) {
                throw new FsException(ErrorCode.IO_ERROR, "Диск " + dir + " недоступний");
            }
            throw FsException.from(Files.exists(dir) ? new NotDirectoryException(dir.toString())
                    : new NoSuchFileException(dir.toString()), dir);
        }
        // Обхід на один рівень: атрибути об'єктів надходять разом з іменами (один прохід каталогу),
        // тому 10 000 об'єктів читаються за частки секунди (НФВ-01).
        List<Sorted> entries = new ArrayList<>();
        try {
            Files.walkFileTree(dir, EnumSet.of(FileVisitOption.FOLLOW_LINKS), 1, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path entry, BasicFileAttributes attrs) throws IOException {
                    FsObjectCreator creator = attrs.isDirectory() ? directoryCreator : fileCreator;
                    FsObject object = creator.create(entry, attrs);
                    entries.add(new Sorted(object, TextKeys.sortKey(object.name())));
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path entry, IOException e) throws IOException {
                    if (entry.equals(dir)) {
                        throw e;  // сам каталог недоступний
                    }
                    return FileVisitResult.CONTINUE;  // недоступний об'єкт пропускаємо, а не весь каталог
                }
            });
        } catch (IOException e) {
            throw FsException.from(e, dir);
        }
        entries.sort(Comparator.comparing((Sorted e) -> !e.object.isContainer()).thenComparing(Sorted::key));
        return new Listing(dir, dir.getParent(), entries.stream().map(Sorted::object).toList());
    }

    /** Об'єкт разом із ключем сортування за абеткою. */
    private record Sorted(FsObject object, CollationKey key) {
    }

    /**
     * Вибирає творця за видом об'єкта: корінь диска, каталог або файл.
     * Якщо об'єкта не існує, про це повідомить сам творець під час читання властивостей.
     */
    FsObjectCreator creatorFor(Path path) {
        if (path.getParent() == null) {
            return driveCreator;
        }
        return Files.isDirectory(path) ? directoryCreator : fileCreator;
    }

    /** Перевіряє, що шлях указує на наявний каталог (для команд переходу й призначення операцій). */
    public Path directory(String text) throws FsException {
        Path path = path(text);
        if (!Files.isDirectory(path)) {
            throw Files.exists(path)
                    ? FsException.from(new NotDirectoryException(path.toString()), path)
                    : FsException.from(new NoSuchFileException(path.toString()), path);
        }
        return path;
    }
}
