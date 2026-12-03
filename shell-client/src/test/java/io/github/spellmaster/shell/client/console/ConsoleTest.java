package io.github.spellmaster.shell.client.console;

import io.github.spellmaster.shell.common.model.Bookmark;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.LogEntry;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Командний рядок: історія, вид команди, текстовий вивід. */
class ConsoleTest {

    private static final ZoneId KYIV = ZoneId.of("Europe/Kyiv");

    // ------------------------------------------------------------------ історія

    @Test
    void historyGoesBackAndReturnsToDraft() {
        CommandHistory h = new CommandHistory();
        h.add("dir");
        h.add("drives");
        h.add("help copy");
        assertEquals("help copy", h.previous("cd D"));
        assertEquals("drives", h.previous("help copy"));
        assertEquals("dir", h.previous("drives"));
        assertEquals("dir", h.previous("dir"), "старіших немає — лишається найстаріша");
        assertEquals("drives", h.next("dir"));
        assertEquals("help copy", h.next("drives"));
        assertEquals("cd D", h.next("help copy"), "після найновішої — те, що вводили до навігації");
        assertEquals("cd D", h.next("cd D"), "↓ без навігації нічого не змінює");
    }

    @Test
    void historySkipsBlankAndRepeatsAndIsLimited() {
        CommandHistory h = new CommandHistory();
        assertEquals("abc", h.previous("abc"), "порожня історія не змінює рядок");
        h.add("dir");
        h.add("dir");
        h.add("   ");
        assertEquals(List.of("dir"), h.commands());
        for (int i = 0; i < CommandHistory.LIMIT + 10; i++) {
            h.add("cmd " + i);
        }
        assertEquals(CommandHistory.LIMIT, h.commands().size());
        assertEquals("cmd 10", h.commands().getFirst());
        h.previous("");
        h.add(" повтор з пробілом ");
        assertEquals(" повтор з пробілом ", h.previous(""), "команда зберігається як є; навігація почалася знову");
    }

    // ------------------------------------------------------------------ вид команди

    @Test
    void kindIsDecidedByFirstWord() {
        assertEquals(new CommandKind(CommandKind.Category.OPERATION, OperationType.COPY), CommandKind.of("copy a b"));
        assertEquals(OperationType.MOVE, CommandKind.of("\tMOVE a b").operation());
        assertEquals(OperationType.RENAME, CommandKind.of("rename a b").operation());
        assertEquals(OperationType.DELETE, CommandKind.of("rd old").operation());
        assertEquals(OperationType.DELETE, CommandKind.of("erase x").operation());
        assertEquals(OperationType.MKDIR, CommandKind.of("md \"Нова папка\"").operation());
        assertEquals(CommandKind.Category.FIND, CommandKind.of("find *.java -norec").category());
        assertEquals(CommandKind.Category.NAVIGATE, CommandKind.of("cd ..").category());
        assertEquals(CommandKind.Category.NAVIGATE, CommandKind.of("CHDIR D:\\").category());
        assertEquals(CommandKind.Category.NAVIGATE, CommandKind.of("bm  GO Проєкти").category());
        assertEquals(CommandKind.Category.OUTPUT, CommandKind.of("bookmark add Проєкти").category());
        assertEquals(CommandKind.Category.OUTPUT, CommandKind.of("dir").category());
        assertEquals(CommandKind.Category.OUTPUT, CommandKind.of("copying a b").category(), "лише ціле слово");
        assertEquals(CommandKind.Category.OUTPUT, CommandKind.of("невідома").category());
        assertEquals(CommandKind.Category.OUTPUT, CommandKind.of("").category());
    }

    // ------------------------------------------------------------------ вивід

    @Test
    void listingShowsDirectoriesSizesAndTotals() {
        Instant t = Instant.parse("2026-12-03T10:15:00Z");
        String text = ConsoleFormat.listing("D:\\Дані", List.of(
                new FileInfo("Архів", "D:\\Дані\\Архів", true, 0, t, false),
                new FileInfo("звіт.docx", "D:\\Дані\\звіт.docx", false, 1_234_567, t, false),
                new FileInfo("a.txt", "D:\\Дані\\a.txt", false, 100, t, false)), KYIV);
        String[] lines = text.split("\n");
        assertEquals(" Вміст каталогу D:\\Дані", lines[0]);
        assertTrue(lines[1].startsWith("03.12.2026 12:15") && lines[1].endsWith("<Папка>  Архів"), lines[1]);
        assertTrue(lines[2].endsWith("  звіт.docx") && lines[2].contains("1"), lines[2]);
        assertEquals(lines[1].indexOf("Архів"), lines[2].indexOf("звіт.docx"), "імена в одному стовпці");
        assertEquals("  файлів: 2 (1,2 МБ), каталогів: 1", lines[4]);
    }

    @Test
    void bookmarksLogFoundAndFailures() {
        assertEquals("Закладок немає", ConsoleFormat.bookmarks(List.of()));
        assertEquals("Закладки:\n  Проєкти  →  D:\\Projects",
                ConsoleFormat.bookmarks(List.of(new Bookmark(1, "Проєкти", "D:\\Projects"))));

        String log = ConsoleFormat.log(List.of(new LogEntry(1, Instant.parse("2026-12-03T10:15:00Z"), "admin",
                OperationType.COPY, "D:\\a.txt", "E:\\", OperationState.COMPLETED, "Скопійовано 1 об'єкт")), KYIV);
        assertEquals("03.12.2026 12:15  admin  Копіювання — Завершена\n    D:\\a.txt\n    → E:\\\n"
                + "    Скопійовано 1 об'єкт\n  записів: 1", log);

        Instant t = Instant.EPOCH;
        assertEquals("D:\\x\\a.java\nD:\\x\\src\\", ConsoleFormat.found(List.of(
                new FileInfo("a.java", "D:\\x\\a.java", false, 1, t, false),
                new FileInfo("src", "D:\\x\\src", true, 0, t, false))));
        assertEquals("Не вдалося обробити: 1 об'єкт\n  D:\\x — Доступ заборонено",
                ConsoleFormat.failures(List.of(new Failure("D:\\x", "Доступ заборонено"))));
        assertEquals("D:\\Projects>", ConsoleFormat.prompt("D:\\Projects"));
        assertEquals(">", ConsoleFormat.prompt(null));
    }
}
