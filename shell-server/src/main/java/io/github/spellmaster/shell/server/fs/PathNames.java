package io.github.spellmaster.shell.server.fs;

import java.io.File;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Імена, з якими звичайний шлях Windows вказує не на той об'єкт. Крапки й пробіли в кінці імені система
 * мовчки відкидає: «звіт.» відкриє й видалить «звіт». Імена пристроїв (CON, NUL, COM1…) ведуть до пристрою,
 * а не до файлу: «створений» каталог CON не з'явиться, а скопійований у NUL файл зникне, хоча операція
 * повідомить про успіх. У Windows 10 пристроєм є й ім'я з розширенням («nul.txt»), тож відхиляється і воно.
 * Файли з такими іменами створюють WSL і мережеві клієнти, у переліку каталогу вони видні, але діяти
 * з ними сервер відмовляється.
 */
public final class PathNames {

    private static final boolean WINDOWS = File.separatorChar == '\\';
    /** Імена пристроїв Windows, зокрема з надрядковими цифрами (COM¹), які система теж вважає пристроями. */
    private static final Pattern DEVICE = Pattern.compile("(?iu)con|prn|aux|nul|com[0-9¹²³]|lpt[0-9¹²³]|conin\\$|conout\\$");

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
        if (isDevice(name)) {
            return "Ім’я «" + name + "» Windows зарезервувала для пристрою (CON, PRN, AUX, NUL, COM1…, LPT1…),"
                    + " тому дію не виконано";
        }
        return "Ім’я «" + name + "» закінчується крапкою або пробілом: Windows сприйняла б його як інше ім’я,"
                + " тому дію не виконано";
    }

    private static boolean onWindows(Path path) {
        return WINDOWS && path.getFileSystem() == FileSystems.getDefault();
    }

    /** Чи є ім'я (або його частина до першої крапки) іменем пристрою Windows. */
    static boolean isDevice(String name) {
        int dot = name.indexOf('.');
        String base = (dot >= 0 ? name.substring(0, dot) : name).stripTrailing();
        return DEVICE.matcher(base).matches();
    }

    /** Чи вказує ім'я на інший об'єкт; поза Windows таких імен немає. */
    public static boolean changes(String name) {
        return WINDOWS && changed(name);
    }

    private static boolean changed(String name) {
        return name.endsWith(".") || name.endsWith(" ") || isDevice(name);
    }
}
