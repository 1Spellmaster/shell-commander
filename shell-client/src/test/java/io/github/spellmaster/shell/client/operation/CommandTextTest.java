package io.github.spellmaster.shell.client.operation;

import io.github.spellmaster.shell.client.panel.Formats;
import io.github.spellmaster.shell.common.model.OperationType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Команди, які формують дії F5–F8. */
class CommandTextTest {

    @Test
    void everyArgumentIsQuotedWhole() {
        assertEquals("copy \"C:\\Мої документи\\звіт.txt\" \"C:\\Фото\" \"D:\\Backup\"",
                CommandText.copy(List.of("C:\\Мої документи\\звіт.txt", "C:\\Фото"), "D:\\Backup"));
        assertEquals("move \"C:\\a\" \"D:\\\"", CommandText.move(List.of("C:\\a"), "D:\\"));
        assertEquals("ren \"C:\\a.txt\" \"b c.txt\"", CommandText.rename("C:\\a.txt", "b c.txt"));
        assertEquals("del \"C:\\a\" \"C:\\b\"", CommandText.delete(List.of("C:\\a", "C:\\b")));
        assertEquals("mkdir \"Нова папка\"", CommandText.mkdir("Нова папка"));
    }

    @Test
    void spacesAreNeverTrimmed() {
        assertEquals("mkdir \"  два пробіли \u00a0\"", CommandText.mkdir("  два пробіли \u00a0"));
        assertEquals("ren \"C:\\a\" \" b\"", CommandText.rename("C:\\a", " b"));
    }

    @Test
    void emptyArgumentsAndQuotesAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> CommandText.mkdir(""));
        assertThrows(IllegalArgumentException.class, () -> CommandText.copy(List.of("C:\\a"), ""));
        assertThrows(IllegalArgumentException.class, () -> CommandText.copy(List.of(), "D:\\"));
        assertThrows(IllegalArgumentException.class, () -> CommandText.delete(List.of()));
        assertThrows(IllegalArgumentException.class, () -> CommandText.mkdir("a\" & del \"C:\\"));
    }

    @Test
    void newNameHasNoPath() {
        assertThrows(IllegalArgumentException.class, () -> CommandText.rename("C:\\a", "..\\b"));
        assertThrows(IllegalArgumentException.class, () -> CommandText.rename("C:\\a", "x/y"));
    }

    @Test
    void logAndBookmarkCommands() {
        assertEquals("log -limit 1000", CommandText.log(null, null, EnumSet.allOf(OperationType.class), 1000));
        assertEquals("log -from 2026-12-01 -to 2026-12-03 -type copy,del,find -limit 100",
                CommandText.log(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3),
                        EnumSet.of(OperationType.FIND, OperationType.COPY, OperationType.DELETE), 100));
        assertEquals("log -type ren,mkdir -limit 5", CommandText.log(null, null,
                EnumSet.of(OperationType.MKDIR, OperationType.RENAME), 5));
        assertThrows(IllegalArgumentException.class,
                () -> CommandText.log(null, null, EnumSet.noneOf(OperationType.class), 100));
        assertEquals("bookmark list", CommandText.bookmarkList());
        assertEquals("bookmark add \"Мої проєкти\" \"D:\\Projects\"", CommandText.bookmarkAdd("Мої проєкти", "D:\\Projects"));
        assertEquals("bookmark go \"Мої проєкти\"", CommandText.bookmarkGo("Мої проєкти"));
        assertEquals("bookmark del \"x\"", CommandText.bookmarkDelete("x"));
        assertThrows(IllegalArgumentException.class, () -> CommandText.bookmarkAdd("", "D:\\"));
    }

    @Test
    void objectCountAgreesWithNumber() {
        assertEquals("1 об'єкт", Formats.objects(1));
        assertEquals("3 об'єкти", Formats.objects(3));
        assertEquals("5 об'єктів", Formats.objects(5));
        assertEquals("11 об'єктів", Formats.objects(11));
        assertEquals("12 об'єктів", Formats.objects(12));
        assertEquals("21 об'єкт", Formats.objects(21));
        assertEquals("104 об'єкти", Formats.objects(104));
        assertEquals("0 об'єктів", Formats.objects(0));
    }
}
