package io.github.spellmaster.shell.client.console;

import io.github.spellmaster.shell.common.model.OperationType;

import java.util.Locale;
import java.util.Map;

/**
 * Що робити з відповіддю на введену команду. Синтаксис перевіряє лише сервер (інтерпретатор мови
 * оболонки); клієнт за першим словом визначає тільки, куди подіти результат: перехід показати в активній
 * панелі, операцію — у вікні ходу виконання з діалогами конфліктів, решту — вивести текстом.
 *
 * @param category  вид команди
 * @param operation тип файлової операції для {@link Category#OPERATION} і {@link Category#FIND}, інакше {@code null}
 */
public record CommandKind(Category category, OperationType operation) {

    public enum Category {
        /** {@code cd}, {@code bookmark go}: активна панель переходить до каталогу. */
        NAVIGATE,
        /** Файлова операція з ходом виконання й запитаннями. */
        OPERATION,
        /** Пошук: знайдене виводиться частинами. */
        FIND,
        /** Решта ({@code dir}, {@code drives}, {@code log}, {@code help}, закладки, невідома команда): вивести відповідь. */
        OUTPUT
    }

    private static final Map<String, OperationType> OPERATIONS = Map.of(
            "copy", OperationType.COPY,
            "move", OperationType.MOVE,
            "ren", OperationType.RENAME, "rename", OperationType.RENAME,
            "del", OperationType.DELETE, "erase", OperationType.DELETE, "rd", OperationType.DELETE,
            "mkdir", OperationType.MKDIR, "md", OperationType.MKDIR);

    /** Вид команди за першим словом (і другим — для закладок); регістр не має значення. */
    public static CommandKind of(String command) {
        String[] words = words(command, 2);
        String first = words[0];
        OperationType type = OPERATIONS.get(first);
        if (type != null) {
            return new CommandKind(Category.OPERATION, type);
        }
        if (first.equals("find")) {
            return new CommandKind(Category.FIND, OperationType.FIND);
        }
        if (first.equals("cd") || first.equals("chdir")
                || ((first.equals("bookmark") || first.equals("bm")) && words[1].equals("go"))) {
            return new CommandKind(Category.NAVIGATE, null);
        }
        return new CommandKind(Category.OUTPUT, null);
    }

    /** Перші {@code count} слів у нижньому регістрі; слова розділяють лише пробіл і табуляція. */
    private static String[] words(String command, int count) {
        String[] result = new String[count];
        java.util.Arrays.fill(result, "");
        int i = 0;
        for (int w = 0; w < count; w++) {
            while (i < command.length() && isSpace(command.charAt(i))) {
                i++;
            }
            int start = i;
            while (i < command.length() && !isSpace(command.charAt(i))) {
                i++;
            }
            result[w] = command.substring(start, i).toLowerCase(Locale.ROOT);
        }
        return result;
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t';
    }
}
