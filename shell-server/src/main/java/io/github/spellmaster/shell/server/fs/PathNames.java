package io.github.spellmaster.shell.server.fs;

import java.io.File;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Імена, з якими звичайний шлях Windows вказує не на той об'єкт. Крапки й пробіли в кінці імені система
 * мовчки відкидає: «звіт.» відкриє й видалить «звіт». Файли з такими іменами створюють WSL і мережеві
 * клієнти, у переліку каталогу вони видні, але діяти з ними сервер відмовляється.
 */
public final class PathNames {

    private static final boolean WINDOWS = File.separatorChar == '\\';

    private PathNames() {
    }

    /** Чи вказує шлях на інший об'єкт через останнє ім'я в ньому (решту перевірено під час обходу). */
    public static boolean isAlias(Path path) {
        Path name = path.getFileName();
        return name != null && onWindows(path) && changed(name.toString());
    }

    /** Перше таке ім'я в повному нормалізованому шляху. */
    static Optional<String> aliasIn(Path path) {
        if (onWindows(path)) {
            for (Path name : path) {
                if (changed(name.toString())) {
                    return Optional.of(name.toString());
                }
            }
        }
        return Optional.empty();
    }

    /** Пояснення для користувача. */
    public static String explanation(String name) {
        return "Ім’я «" + name + "» закінчується крапкою або пробілом: Windows сприйняла б його як інше ім’я,"
                + " тому дію не виконано";
    }

    private static boolean onWindows(Path path) {
        return WINDOWS && path.getFileSystem() == FileSystems.getDefault();
    }

    private static boolean changed(String name) {
        return name.endsWith(".") || name.endsWith(" ");
    }
}
