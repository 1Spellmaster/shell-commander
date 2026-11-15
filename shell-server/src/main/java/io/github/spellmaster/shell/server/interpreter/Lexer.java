package io.github.spellmaster.shell.server.interpreter;

import java.util.ArrayList;
import java.util.List;

/**
 * Лексичний аналізатор мови оболонки: ділить рядок команди на лексеми.
 *
 * <ul>
 *   <li>лексеми розділяються пробілами й табуляціями;</li>
 *   <li>текст у подвійних лапках — одна лексема, тож шляхи можуть містити пробіли:
 *       {@code "C:\Мої документи"}; лапки в іменах файлів Windows неможливі, тому
 *       екранування не потрібне;</li>
 *   <li>зворотна скісна риска — звичайний символ (роздільник каталогів Windows).</li>
 * </ul>
 */
public final class Lexer {

    private Lexer() {
    }

    /**
     * @throws CommandException якщо лапку не закрито
     */
    public static List<Token> tokenize(String text) throws CommandException {
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        int n = text.length();
        while (i < n) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
            } else if (c == '"') {
                int close = text.indexOf('"', i + 1);
                if (close < 0) {
                    throw CommandException.syntax("Незакрита лапка", i + 1);
                }
                tokens.add(new Token(text.substring(i + 1, close), true, i + 1));
                i = close + 1;
            } else {
                int start = i;
                while (i < n && !Character.isWhitespace(text.charAt(i)) && text.charAt(i) != '"') {
                    i++;
                }
                tokens.add(new Token(text.substring(start, i), false, start + 1));
            }
        }
        return tokens;
    }
}
