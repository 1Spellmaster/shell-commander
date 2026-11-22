package io.github.spellmaster.shell.server.interpreter;

import java.util.ArrayList;
import java.util.List;

/**
 * Лексичний аналізатор мови оболонки: ділить рядок команди на лексеми.
 *
 * <ul>
 *   <li>лексеми розділяються лише пробілами й табуляціями: решта пробільних символів (наприклад, U+3000)
 *       трапляється в іменах файлів;</li>
 *   <li>лапки охоплюють лексему повністю: якби {@code C:\Temp\"New folder"} ділилося на дві,
 *       {@code del} видалила б увесь {@code C:\Temp};</li>
 *   <li>текст у подвійних лапках — одна лексема, тож шляхи можуть містити пробіли:
 *       {@code "C:\Мої документи"}; лапки в іменах файлів Windows неможливі, тому
 *       екранування не потрібне;</li>
 *   <li>зворотна скісна риска — звичайний символ (роздільник каталогів Windows).</li>
 * </ul>
 */
public final class Lexer {

    private static final String PARTLY_QUOTED =
            "Лапки мають охоплювати аргумент повністю, наприклад \"C:\\Мої документи\"";

    private Lexer() {
    }

    /**
     * @throws CommandException якщо лапку не закрито або в лапках лише частина аргументу
     */
    public static List<Token> tokenize(String text) throws CommandException {
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        int n = text.length();
        while (i < n) {
            char c = text.charAt(i);
            if (isSeparator(c)) {
                i++;
            } else if (c == '"') {
                int close = text.indexOf('"', i + 1);
                if (close < 0) {
                    throw CommandException.syntax("Незакрита лапка", i + 1);
                }
                tokens.add(new Token(text.substring(i + 1, close), true, i + 1));
                i = close + 1;
                if (i < n && !isSeparator(text.charAt(i))) {
                    throw CommandException.syntax(PARTLY_QUOTED, i + 1);
                }
            } else {
                int start = i;
                while (i < n && !isSeparator(text.charAt(i))) {
                    if (text.charAt(i) == '"') {
                        throw CommandException.syntax(PARTLY_QUOTED, i + 1);
                    }
                    i++;
                }
                tokens.add(new Token(text.substring(start, i), false, start + 1));
            }
        }
        return tokens;
    }

    private static boolean isSeparator(char c) {
        return c == ' ' || c == '\t';
    }
}
