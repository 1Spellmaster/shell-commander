package io.github.spellmaster.shell.common.protocol.message;

import io.github.spellmaster.shell.common.model.Bookmark;

import java.util.List;

/**
 * Закладки користувача (ФВ-15) — відповідь на команди перегляду, додавання й видалення закладок.
 *
 * @param requestId номер запиту
 * @param bookmarks актуальний перелік закладок
 */
public record BookmarksResponse(long requestId, List<Bookmark> bookmarks) implements ServerMessage {

    public BookmarksResponse {
        bookmarks = bookmarks == null ? List.of() : List.copyOf(bookmarks);
    }
}
