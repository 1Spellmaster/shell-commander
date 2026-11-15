package io.github.spellmaster.shell.server.interpreter;

import io.github.spellmaster.shell.server.interpreter.Commands.BookmarkAdd;
import io.github.spellmaster.shell.server.interpreter.Commands.BookmarkDelete;
import io.github.spellmaster.shell.server.interpreter.Commands.BookmarkGo;
import io.github.spellmaster.shell.server.interpreter.Commands.BookmarkList;
import io.github.spellmaster.shell.server.interpreter.Commands.Cd;
import io.github.spellmaster.shell.server.interpreter.Commands.Command;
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

import java.util.ArrayList;
import java.util.List;

/**
 * Синтаксичний аналізатор мови оболонки: будує з лексем дерево виразів (абстрактне синтаксичне дерево
 * шаблону Interpreter). Граматика (квадратні дужки — необов'язкова частина, «...» — повторення):
 *
 * <pre>
 * команда   ::= cd шлях | dir [шлях] | drives
 *             | copy шлях... шлях | move шлях... шлях | ren шлях ім'я | del шлях... | mkdir шлях
 *             | find маска [in шлях] [-size діапазон] [-date діапазон] [-norec]
 *             | bookmark [list | add ім'я [шлях] | go ім'я | del ім'я]
 *             | log [-from дата] [-to дата] [-type типи] [-limit число]
 *             | help [слово]
 * діапазон  ::= [значення] ".." [значення]
 * шлях, ім'я, маска ::= слово | "текст у лапках"
 * </pre>
 * Назви команд і параметрів не залежать від регістру. Парсер перевіряє лише будову команди;
 * значення (шляхи, розміри, дати) перевіряються під час інтерпретації.
 */
public final class Parser {

    private final String source;
    private final List<Token> tokens;
    private int pos;

    private Parser(String source, List<Token> tokens) {
        this.source = source;
        this.tokens = tokens;
    }

    /**
     * Розбирає команду.
     *
     * @throws CommandException із кодом SYNTAX_ERROR і позицією помилки
     */
    public static Command parse(String text) throws CommandException {
        Parser p = new Parser(text, Lexer.tokenize(text));
        Command command = p.command();
        if (p.pos < p.tokens.size()) {
            Token extra = p.tokens.get(p.pos);
            throw CommandException.syntax("Зайвий аргумент «" + extra.text() + "»", extra.position());
        }
        return command;
    }

    private Command command() throws CommandException {
        if (tokens.isEmpty()) {
            throw CommandException.syntax("Порожня команда", 1);
        }
        Token name = next();
        CommandCatalog kind = name.quoted() ? null : CommandCatalog.find(name.text()).orElse(null);
        if (kind == null) {
            throw CommandException.syntax("Невідома команда «" + name.text()
                    + "». Введіть help, щоб побачити перелік команд", name.position());
        }
        String cmd = name.text();
        return switch (kind) {
            case CD -> new Cd(path(cmd));
            case DIR -> new Dir(hasArgument() ? path(cmd) : null);
            case DRIVES -> new Drives();
            case COPY -> {
                List<PathTerm> all = paths(cmd, 2, "джерело та каталог призначення");
                yield new Copy(all.subList(0, all.size() - 1), all.getLast());
            }
            case MOVE -> {
                List<PathTerm> all = paths(cmd, 2, "джерело та каталог призначення");
                yield new Move(all.subList(0, all.size() - 1), all.getLast());
            }
            case RENAME -> new Rename(path(cmd), new NameTerm(argument(cmd, "нове ім’я").text()));
            case DELETE -> new Delete(paths(cmd, 1, "що видалити"));
            case MKDIR -> new Mkdir(path(cmd));
            case FIND -> find(cmd);
            case BOOKMARK -> bookmark();
            case LOG -> log();
            case HELP -> new Help(hasArgument() ? next().text() : null);
        };
    }

    private Find find(String cmd) throws CommandException {
        MaskTerm mask = new MaskTerm(argument(cmd, "маска імені").text());
        PathTerm in = null;
        Range size = null;
        Range date = null;
        boolean recursive = true;
        while (pos < tokens.size()) {
            Token t = next();
            if (t.is("in")) {
                in = in == null ? path("in") : fail("Каталог пошуку вже задано", t);
            } else if (t.is("-size")) {
                size = size == null ? range(t) : fail("Параметр -size повторюється", t);
            } else if (t.is("-date")) {
                date = date == null ? range(t) : fail("Параметр -date повторюється", t);
            } else if (t.is("-norec")) {
                recursive = false;
            } else {
                throw CommandException.syntax("Невідомий параметр пошуку «" + t.text()
                        + "» (in, -size, -date, -norec)", t.position());
            }
        }
        return new Find(mask, in,
                size != null && size.from != null ? new SizeTerm(size.from) : null,
                size != null && size.to != null ? new SizeTerm(size.to) : null,
                date != null && date.from != null ? new DateTerm(date.from) : null,
                date != null && date.to != null ? new DateTerm(date.to) : null,
                recursive);
    }

    private Command bookmark() throws CommandException {
        if (!hasArgument()) {
            return new BookmarkList();
        }
        Token sub = next();
        if (sub.is("list")) {
            return new BookmarkList();
        }
        if (sub.is("add")) {
            NameTerm name = new NameTerm(argument("bookmark add", "назва закладки").text());
            return new BookmarkAdd(name, hasArgument() ? path("bookmark add") : null);
        }
        if (sub.is("go")) {
            return new BookmarkGo(new NameTerm(argument("bookmark go", "назва закладки").text()));
        }
        if (sub.is("del")) {
            return new BookmarkDelete(new NameTerm(argument("bookmark del", "назва закладки").text()));
        }
        throw CommandException.syntax("Невідома дія із закладками «" + sub.text() + "» (list, add, go, del)",
                sub.position());
    }

    private Log log() throws CommandException {
        DateTerm from = null;
        DateTerm to = null;
        TypesTerm types = null;
        NumberTerm limit = null;
        while (pos < tokens.size()) {
            Token t = next();
            if (t.is("-from")) {
                from = from == null ? new DateTerm(argument("-from", "дата").text()) : fail("-from повторюється", t);
            } else if (t.is("-to")) {
                to = to == null ? new DateTerm(argument("-to", "дата").text()) : fail("-to повторюється", t);
            } else if (t.is("-type")) {
                types = types == null ? new TypesTerm(argument("-type", "типи операцій").text())
                        : fail("-type повторюється", t);
            } else if (t.is("-limit")) {
                limit = limit == null ? new NumberTerm(argument("-limit", "кількість записів").text())
                        : fail("-limit повторюється", t);
            } else {
                throw CommandException.syntax("Невідомий параметр журналу «" + t.text()
                        + "» (-from, -to, -type, -limit)", t.position());
            }
        }
        return new Log(from, to, types, limit);
    }

    // ------------------------------------------------------------------ допоміжні правила

    /** Межі діапазону {@code від..до}; будь-яка з меж може бути відсутня, але не обидві. */
    private record Range(String from, String to) {
    }

    private Range range(Token option) throws CommandException {
        Token t = argument(option.text(), "діапазон від..до");
        int dots = t.text().indexOf("..");
        if (dots < 0) {
            throw CommandException.syntax("Діапазон записується як від..до, наприклад 1k..10m", t.position());
        }
        String from = t.text().substring(0, dots).strip();
        String to = t.text().substring(dots + 2).strip();
        if (from.isEmpty() && to.isEmpty()) {
            throw CommandException.syntax("У діапазоні не задано жодної межі", t.position());
        }
        return new Range(from.isEmpty() ? null : from, to.isEmpty() ? null : to);
    }

    private List<PathTerm> paths(String cmd, int min, String what) throws CommandException {
        List<PathTerm> result = new ArrayList<>();
        while (hasArgument()) {
            result.add(new PathTerm(next().text()));
        }
        if (result.size() < min) {
            throw CommandException.syntax("Після «" + cmd + "» потрібно вказати " + what, endPosition());
        }
        return result;
    }

    private PathTerm path(String after) throws CommandException {
        return new PathTerm(argument(after, "шлях").text());
    }

    /** Наступна лексема, яка не є параметром виду {@code -size}. */
    private Token argument(String after, String what) throws CommandException {
        if (!hasArgument()) {
            throw CommandException.syntax("Після «" + after + "» потрібно вказати " + what,
                    pos < tokens.size() ? tokens.get(pos).position() : endPosition());
        }
        return next();
    }

    private boolean hasArgument() {
        return pos < tokens.size() && !tokens.get(pos).isOption();
    }

    private Token next() {
        return tokens.get(pos++);
    }

    private int endPosition() {
        return source.stripTrailing().length() + 1;
    }

    private static <T> T fail(String message, Token t) throws CommandException {
        throw CommandException.syntax(message, t.position());
    }
}
