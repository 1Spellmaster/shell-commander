package io.github.spellmaster.shell.server.util;

import java.text.CollationKey;
import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;
import java.util.function.Function;

/**
 * Порівняння рядків без урахування регістру для будь-якої абетки.
 * Вбудоване в SQLite порівняння NOCASE працює лише з латиницею, тому для логінів і назв закладок
 * у базі зберігається ключ у нижньому регістрі. Списки користувачів, закладок, файлів і каталогів
 * упорядковуються за українською абеткою.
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
    public static <T> Comparator<T> alphabetical(Function<T, String> text) {
        return Comparator.comparing(text, collator());
    }

    /**
     * Ключ порівняння за українською абеткою. Для великих списків (вміст каталогу) ключ обчислюється
     * один раз на елемент, і сортування за ключами значно швидше, ніж порівняння рядків.
     */
    public static CollationKey sortKey(String text) {
        return COLLATOR.get().getCollationKey(text);
    }

    private static Collator collator() {
        Collator collator = Collator.getInstance(UKRAINIAN);
        collator.setStrength(Collator.SECONDARY);
        return collator;
    }

    /** Collator не є потокобезпечним, тому кожен потік має власний. */
    private static final ThreadLocal<Collator> COLLATOR = ThreadLocal.withInitial(TextKeys::collator);
}
