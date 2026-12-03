package io.github.spellmaster.shell.client.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Назва нової закладки й батьківський каталог знайденого об'єкта. */
class BookmarksTest {

    @Test
    void defaultBookmarkNameIsDirectoryName() {
        assertEquals("Projects", Bookmarks.defaultName("D:\\Work\\Projects"));
        assertEquals("C", Bookmarks.defaultName("C:\\"));
        assertEquals("Мої документи", Bookmarks.defaultName("C:\\Users\\Мої документи\\"));
        assertEquals("", Bookmarks.defaultName(null));
    }

    @Test
    void parentOfFoundObject() {
        assertEquals("D:\\a", SearchWindow.parent("D:\\a\\b.txt"));
        assertEquals("D:\\", SearchWindow.parent("D:\\b.txt"));
        assertEquals("", SearchWindow.parent("b.txt"));
    }
}
