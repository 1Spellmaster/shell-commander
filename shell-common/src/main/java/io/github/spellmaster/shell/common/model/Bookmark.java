package io.github.spellmaster.shell.common.model;

import java.util.Objects;

/**
 * Закладка — збережений користувачем шлях до каталогу.
 *
 * @param id   ідентифікатор у базі даних
 * @param name назва, яку бачить користувач
 * @param path шлях до каталогу на сервері
 */
public record Bookmark(long id, String name, String path) {

    public Bookmark {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(path, "path");
    }
}
