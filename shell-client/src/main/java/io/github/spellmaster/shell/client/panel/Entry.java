package io.github.spellmaster.shell.client.panel;

import io.github.spellmaster.shell.common.model.FileInfo;

/**
 * Рядок панелі: файл, каталог або перехід на рівень вище («..»).
 *
 * @param info відомості про об'єкт; для «..» — про батьківський каталог під ім'ям «..»
 * @param up   це рядок переходу на рівень вище
 */
public record Entry(FileInfo info, boolean up) {

    /** Назва в стовпці «Ім'я»: для файлів — без розширення, яке має власний стовпець. */
    public String displayName() {
        return up || info.directory() ? info.name() : info.baseName();
    }
}
