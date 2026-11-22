package io.github.spellmaster.shell.common.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Маска імені файлу із символами {@code *} (будь-яка кількість символів) і {@code ?} (один символ).
 * Кілька масок розділяються крапкою з комою: {@code *.txt;*.doc}. Порівняння не враховує регістр,
 * як у файловій системі Windows; маска {@code *.*} відповідає всім іменам, зокрема без розширення.
 * Використовується для пошуку (ФВ-11) і виділення групи об'єктів (ФВ-06).
 *
 * <p>Порівняння не використовує регулярних виразів: для маски з кількома {@code *} вони перебирають
 * усі розбиття імені (одне ім'я — секунди й хвилини), а перервати таке порівняння не можна.
 * Тут час не більший за добуток довжин маски й імені.
 */
public final class NameMask {

    private static final String FORBIDDEN = "\\/:\"<>|";

    private final String source;
    /** Маски як коди символів без урахування регістру. */
    private final List<int[]> parts;

    private NameMask(String source, List<int[]> parts) {
        this.source = source;
        this.parts = parts;
    }

    /**
     * Розбирає маску.
     *
     * @throws IllegalArgumentException якщо маска порожня або містить символ, недопустимий в імені файлу
     */
    public static NameMask of(String mask) {
        Objects.requireNonNull(mask, "mask");
        List<int[]> parts = new ArrayList<>();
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
            parts.add(ignoringCase("*.*".equals(p) ? "*" : p));
        }
        if (parts.isEmpty()) {
            throw new IllegalArgumentException("Маску імені не задано");
        }
        return new NameMask(mask.strip(), List.copyOf(parts));
    }

    /** Чи відповідає ім'я хоча б одній із масок. */
    public boolean matches(String name) {
        int[] chars = ignoringCase(name);
        for (int[] part : parts) {
            if (matches(part, chars)) {
                return true;
            }
        }
        return false;
    }

    private static int[] ignoringCase(String text) {
        return text.codePoints().map(c -> Character.toLowerCase(Character.toUpperCase(c))).toArray();
    }

    /** У разі розбіжності подовжує лише останню зірочку: попередні перебирати не потрібно. */
    private static boolean matches(int[] mask, int[] name) {
        int m = 0;
        int n = 0;
        int star = -1;
        int starEnd = 0;  // де в імені закінчується частина, яку поглинула остання зірочка
        while (n < name.length) {
            if (m < mask.length && mask[m] == '*') {
                star = m++;
                starEnd = n;
            } else if (m < mask.length && (mask[m] == '?' || mask[m] == name[n])) {
                m++;
                n++;
            } else if (star >= 0) {
                m = star + 1;
                n = ++starEnd;
            } else {
                return false;
            }
        }
        while (m < mask.length && mask[m] == '*') {
            m++;
        }
        return m == mask.length;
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
