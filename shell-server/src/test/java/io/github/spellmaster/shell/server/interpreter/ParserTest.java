package io.github.spellmaster.shell.server.interpreter;

import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.server.interpreter.Commands.BookmarkAdd;
import io.github.spellmaster.shell.server.interpreter.Commands.BookmarkDelete;
import io.github.spellmaster.shell.server.interpreter.Commands.BookmarkGo;
import io.github.spellmaster.shell.server.interpreter.Commands.BookmarkList;
import io.github.spellmaster.shell.server.interpreter.Commands.Cd;
import io.github.spellmaster.shell.server.interpreter.Commands.Copy;
import io.github.spellmaster.shell.server.interpreter.Commands.Delete;
import io.github.spellmaster.shell.server.interpreter.Commands.Dir;
import io.github.spellmaster.shell.server.interpreter.Commands.Drives;
import io.github.spellmaster.shell.server.interpreter.Commands.Find;
import io.github.spellmaster.shell.server.interpreter.Commands.Help;
import io.github.spellmaster.shell.server.interpreter.Commands.Log;
import io.github.spellmaster.shell.server.interpreter.Commands.Mkdir;
import io.github.spellmaster.shell.server.interpreter.Commands.Move;
import io.github.spellmaster.shell.server.interpreter.Commands.Rename;
import io.github.spellmaster.shell.server.interpreter.Terms.DateTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.MaskTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.NameTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.NumberTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.PathTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.SizeTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.TypesTerm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ParserTest {

    private static PathTerm p(String text) {
        return new PathTerm(text);
    }

    @Test
    void navigationCommands() throws CommandException {
        assertEquals(new Cd(p("C:\\Мої документи")), Parser.parse("cd \"C:\\Мої документи\""));
        assertEquals(new Cd(p("..")), Parser.parse("CD .."));
        assertEquals(new Cd(p("D:")), Parser.parse("chdir D:"));
        assertEquals(new Dir(null), Parser.parse("dir"));
        assertEquals(new Dir(p("src")), Parser.parse("dir src"));
        assertEquals(new Drives(), Parser.parse("drives"));
    }

    @Test
    void fileOperationCommands() throws CommandException {
        assertEquals(new Copy(List.of(p("a.txt"), p("photos")), p("D:\\Backup")),
                Parser.parse("copy a.txt photos D:\\Backup"));
        assertEquals(new Move(List.of(p("C:\\old.log")), p("D:\\Archive")), Parser.parse("move C:\\old.log D:\\Archive"));
        assertEquals(new Rename(p("draft.txt"), new NameTerm("фінал.txt")), Parser.parse("ren draft.txt фінал.txt"));
        assertEquals(new Rename(p("a"), new NameTerm("b c")), Parser.parse("rename a \"b c\""));
        assertEquals(new Delete(List.of(p("temp.txt"), p("cache"))), Parser.parse("del temp.txt cache"));
        assertEquals(new Mkdir(p("Нова папка")), Parser.parse("md \"Нова папка\""));
    }

    @Test
    void findWithAllOptions() throws CommandException {
        assertEquals(new Find(new MaskTerm("*.java"), p("D:\\Projects"), new SizeTerm("1k"), new SizeTerm("1m"),
                        new DateTerm("01.09.2026"), null, false),
                Parser.parse("find *.java in D:\\Projects -size 1k..1m -date 01.09.2026.. -norec"));
        assertEquals(new Find(new MaskTerm("*.txt;*.md"), null, null, new SizeTerm("10m"), null, null, true),
                Parser.parse("FIND \"*.txt;*.md\" -SIZE ..10m"));
    }

    @Test
    void bookmarkCommands() throws CommandException {
        assertEquals(new BookmarkList(), Parser.parse("bookmark"));
        assertEquals(new BookmarkList(), Parser.parse("bm list"));
        assertEquals(new BookmarkAdd(new NameTerm("Проєкти"), p("D:\\Projects")),
                Parser.parse("bookmark add Проєкти D:\\Projects"));
        assertEquals(new BookmarkAdd(new NameTerm("тут"), null), Parser.parse("bookmark add тут"));
        assertEquals(new BookmarkGo(new NameTerm("Проєкти")), Parser.parse("bookmark go Проєкти"));
        assertEquals(new BookmarkDelete(new NameTerm("Проєкти")), Parser.parse("bookmark del Проєкти"));
    }

    @Test
    void logAndHelp() throws CommandException {
        assertEquals(new Log(null, null, null, null), Parser.parse("log"));
        assertEquals(new Log(new DateTerm("01.11.2026"), new DateTerm("15.11.2026"), new TypesTerm("copy,del"),
                new NumberTerm("20")), Parser.parse("log -limit 20 -type copy,del -to 15.11.2026 -from 01.11.2026"));
        assertEquals(new Help(null), Parser.parse("help"));
        assertEquals(new Help("find"), Parser.parse("? find"));
    }

    @ParameterizedTest(name = "«{0}» → {1}")
    @CsvSource(delimiter = '|', value = {
            "''                        | Порожня команда (позиція 1)",
            "format C:                 | Невідома команда «format». Введіть help, щоб побачити перелік команд (позиція 1)",
            "\"cd\" C:\\               | Невідома команда «cd». Введіть help, щоб побачити перелік команд (позиція 1)",
            "cd                        | Після «cd» потрібно вказати шлях (позиція 3)",
            "cd C:\\ D:\\              | Зайвий аргумент «D:\\» (позиція 8)",
            "copy a.txt                | Після «copy» потрібно вказати джерело та каталог призначення (позиція 11)",
            "del                       | Після «del» потрібно вказати що видалити (позиція 4)",
            "ren a.txt                 | Після «ren» потрібно вказати нове ім’я (позиція 10)",
            "find                      | Після «find» потрібно вказати маска імені (позиція 5)",
            "find *.txt -size 10       | Діапазон записується як від..до, наприклад 1k..10m (позиція 18)",
            "find *.txt -size ..       | У діапазоні не задано жодної межі (позиція 18)",
            "find *.txt -fast          | Невідомий параметр пошуку «-fast» (in, -size, -date, -norec) (позиція 12)",
            "find *.txt in C:\\ in D:\\ | Каталог пошуку вже задано (позиція 19)",
            "bookmark rename a b       | Невідома дія із закладками «rename» (list, add, go, del) (позиція 10)",
            "log -from                 | Після «-from» потрібно вказати дата (позиція 10)",
            "log -user admin           | Невідомий параметр журналу «-user» (-from, -to, -type, -limit) (позиція 5)",
    })
    void syntaxErrorsHavePosition(String text, String message) {
        CommandException e = assertThrows(CommandException.class, () -> Parser.parse(text));
        assertEquals(ErrorCode.SYNTAX_ERROR, e.code());
        assertEquals(message, e.getMessage());
    }
}
