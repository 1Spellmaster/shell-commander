package io.github.spellmaster.shell.server.db;

import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;

/**
 * Порівняння рядків без урахування регістру для будь-якої абетки.
 * Вбудоване в SQLite порівняння NOCASE працює лише з латиницею, тому для логінів і назв закладок
 * у базі зберігається ключ у нижньому регістрі, а списки впорядковуються за українською абеткою.
 */
public final class TextKeys {

    private static final Locale UKRAINIAN = Locale.forLanguageTag("uk");

    private TextKeys() {
    }

    /** Ключ для пошуку й перевірки унікальності: {@code «Документи» → «документи»}. */
    public static String key(String text) {
        return text.strip().toLowerCase(Locale.ROOT);
    }

    /** Порядок за українською абеткою без урахування регістру (і, ї, є — на своїх місцях). */
    public static <T> Comparator<T> alphabetical(java.util.function.Function<T, String> text) {
        Collator collator = Collator.getInstance(UKRAINIAN);
        collator.setStrength(Collator.SECONDARY);
        return Comparator.comparing(text, collator);
    }
}
