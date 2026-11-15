package io.github.spellmaster.shell.common.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Маска імені файлу із символами {@code *} (будь-яка кількість символів) і {@code ?} (один символ).
 * Кілька масок розділяються крапкою з комою: {@code *.txt;*.doc}. Порівняння не враховує регістр,
 * як у файловій системі Windows; маска {@code *.*} відповідає всім іменам, зокрема без розширення.
 * Використовується для пошуку (ФВ-11) і виділення групи об'єктів (ФВ-06).
 */
public final class NameMask {

    private static final String FORBIDDEN = "\\/:\"<>|";

    private final String source;
    private final List<Pattern> patterns;

    private NameMask(String source, List<Pattern> patterns) {
        this.source = source;
        this.patterns = patterns;
    }

    /**
     * Розбирає маску.
     *
     * @throws IllegalArgumentException якщо маска порожня або містить символ, недопустимий в імені файлу
     */
    public static NameMask of(String mask) {
        Objects.requireNonNull(mask, "mask");
        List<Pattern> patterns = new ArrayList<>();
        for (String part : mask.split(";")) {
            String p = part.strip();
            if (p.isEmpty()) {
                continue;
            }
            for (char c : p.toCharArray()) {
                if (FORBIDDEN.indexOf(c) >= 0) {
                    throw new IllegalArgumentException("Маска містить недопустимий символ «" + c + "»");
                }
            }
            patterns.add(toRegex("*.*".equals(p) ? "*" : p));
        }
        if (patterns.isEmpty()) {
            throw new IllegalArgumentException("Маску імені не задано");
        }
        return new NameMask(mask.strip(), List.copyOf(patterns));
    }

    private static Pattern toRegex(String mask) {
        StringBuilder regex = new StringBuilder();
        StringBuilder literal = new StringBuilder();
        for (char c : mask.toCharArray()) {
            if (c == '*' || c == '?') {
                if (!literal.isEmpty()) {
                    regex.append(Pattern.quote(literal.toString()));
                    literal.setLength(0);
                }
                regex.append(c == '*' ? ".*" : ".");
            } else {
                literal.append(c);
            }
        }
        if (!literal.isEmpty()) {
            regex.append(Pattern.quote(literal.toString()));
        }
        return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);
    }

    /** Чи відповідає ім'я хоча б одній із масок. */
    public boolean matches(String name) {
        for (Pattern p : patterns) {
            if (p.matcher(name).matches()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof NameMask other && source.equals(other.source);
    }

    @Override
    public int hashCode() {
        return source.hashCode();
    }

    @Override
    public String toString() {
        return source;
    }
}
