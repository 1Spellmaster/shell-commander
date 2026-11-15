package io.github.spellmaster.shell.server.dao;

import io.github.spellmaster.shell.common.model.Bookmark;

import java.util.List;
import java.util.Optional;

/** Доступ до закладок користувачів (таблиця {@code bookmarks}). */
public interface BookmarkDao {

    /** Закладки користувача, впорядковані за назвою. */
    List<Bookmark> findByUser(long userId);

    /** Закладка користувача за назвою (без урахування регістру). */
    Optional<Bookmark> findByName(long userId, String name);

    /**
     * Додає закладку.
     *
     * @throws io.github.spellmaster.shell.server.db.DuplicateKeyException якщо в користувача вже є закладка з такою назвою
     */
    Bookmark add(long userId, String name, String path);

    /**
     * Видаляє закладку користувача; чужу закладку видалити не можна.
     *
     * @return {@code false}, якщо закладки з таким ідентифікатором у користувача немає
     */
    boolean delete(long userId, long bookmarkId);
}
