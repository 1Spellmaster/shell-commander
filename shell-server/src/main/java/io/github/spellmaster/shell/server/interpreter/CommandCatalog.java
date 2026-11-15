package io.github.spellmaster.shell.server.interpreter;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Перелік команд мови оболонки: назви, синоніми, синтаксис і опис для довідки (команда {@code help}). */
public enum CommandCatalog {
    CD("cd", List.of("chdir"), "cd <каталог>", "перейти до каталогу (cd .. — на рівень вище)",
            "cd \"C:\\Мої документи\""),
    DIR("dir", List.of(), "dir [<каталог>]", "показати вміст каталогу (за замовчуванням — поточного)",
            "dir D:\\Projects"),
    DRIVES("drives", List.of(), "drives", "перелік дисків сервера з типом і обсягом", "drives"),
    COPY("copy", List.of(), "copy <джерело>... <призначення>", "копіювати файли й каталоги разом із вмістом",
            "copy report.txt photos D:\\Backup"),
    MOVE("move", List.of(), "move <джерело>... <призначення>", "перемістити файли й каталоги",
            "move old.log D:\\Archive"),
    RENAME("ren", List.of("rename"), "ren <об’єкт> <нове ім’я>", "перейменувати файл або каталог",
            "ren draft.txt final.txt"),
    DELETE("del", List.of("erase", "rd"), "del <об’єкт>...", "видалити файли й каталоги разом із вмістом",
            "del temp.txt cache"),
    MKDIR("mkdir", List.of("md"), "mkdir <каталог>", "створити каталог", "mkdir \"Нова папка\""),
    FIND("find", List.of(), "find <маска> [in <каталог>] [-size від..до] [-date від..до] [-norec]",
            "знайти файли й каталоги за маскою, розміром і датою зміни",
            "find *.java in D:\\Projects -size 1k..1m -date 01.09.2026.."),
    BOOKMARK("bookmark", List.of("bm"), "bookmark [list | add <назва> [<каталог>] | go <назва> | del <назва>]",
            "закладки на каталоги", "bookmark add Проєкти D:\\Projects"),
    LOG("log", List.of(), "log [-from <дата>] [-to <дата>] [-type copy,move,...] [-limit <n>]",
            "журнал виконаних операцій", "log -from 01.11.2026 -type copy,del"),
    HELP("help", List.of("?"), "help [<команда>]", "довідка про команди", "help find");

    private final String name;
    private final List<String> aliases;
    private final String syntax;
    private final String description;
    private final String example;

    CommandCatalog(String name, List<String> aliases, String syntax, String description, String example) {
        this.name = name;
        this.aliases = aliases;
        this.syntax = syntax;
        this.description = description;
        this.example = example;
    }

    public String commandName() {
        return name;
    }

    public List<String> aliases() {
        return aliases;
    }

    public String syntax() {
        return syntax;
    }

    public String description() {
        return description;
    }

    public String example() {
        return example;
    }

    /** Команда за назвою або синонімом (без урахування регістру). */
    public static Optional<CommandCatalog> find(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(c -> c.name.equals(w) || c.aliases.contains(w)).findFirst();
    }

    /** Загальна довідка: синтаксис і опис усіх команд. */
    public static String overview() {
        StringBuilder sb = new StringBuilder("Команди мови оболонки (help <команда> — докладніше):\n");
        for (CommandCatalog c : values()) {
            sb.append("  ").append(c.syntax).append("\n      ").append(c.description).append('\n');
        }
        sb.append("Шляхи з пробілами беруться в лапки; відносні шляхи — від поточного каталогу.");
        return sb.toString();
    }

    /** Довідка про одну команду. */
    public String details() {
        return syntax + "\n  " + description
                + (aliases.isEmpty() ? "" : "\n  Синоніми: " + String.join(", ", aliases))
                + "\n  Приклад: " + example;
    }
}
