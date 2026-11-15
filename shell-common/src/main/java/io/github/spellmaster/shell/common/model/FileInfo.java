package io.github.spellmaster.shell.common.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Об'єкт файлової системи (файл або каталог) у тому вигляді, у якому сервер передає його клієнту.
 *
 * @param name      ім'я разом із розширенням
 * @param path      повний шлях на сервері
 * @param directory {@code true} для каталогу
 * @param size      розмір файлу в байтах; для каталогу завжди 0
 * @param modified  час останньої зміни
 * @param hidden    прихований об'єкт
 */
public record FileInfo(String name, String path, boolean directory, long size, Instant modified, boolean hidden) {

    public FileInfo {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(modified, "modified");
        if (size < 0) {
            throw new IllegalArgumentException("Розмір не може бути від'ємним: " + size);
        }
        if (directory && size != 0) {
            throw new IllegalArgumentException("Розмір каталогу має дорівнювати 0");
        }
    }

    /**
     * Розширення файлу без крапки: {@code report.txt → txt}, {@code archive.tar.gz → gz}.
     * Для каталогів, файлів без крапки та імен на зразок {@code .gitignore} — порожній рядок.
     */
    public String extension() {
        if (directory) {
            return "";
        }
        int dot = name.lastIndexOf('.');
        return dot > 0 && dot < name.length() - 1 ? name.substring(dot + 1) : "";
    }

    /** Ім'я без розширення: {@code report.txt → report}. */
    public String baseName() {
        String ext = extension();
        return ext.isEmpty() ? name : name.substring(0, name.length() - ext.length() - 1);
    }
}
