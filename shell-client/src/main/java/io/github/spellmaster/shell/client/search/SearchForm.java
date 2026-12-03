package io.github.spellmaster.shell.client.search;

import io.github.spellmaster.shell.common.model.SearchCriteria;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Перетворення між полями вікна пошуку й критеріями (ФВ-11).
 *
 * <p>Шаблон Prototype: вікно пам'ятає критерії останнього пошуку, а новий пошук будується з їхньої копії
 * ({@link SearchCriteria#copy()}), до якої застосовуються змінені поля. Якщо нові умови некоректні,
 * збережені критерії лишаються такими, якими були, — повторити можна саме останній успішно запущений пошук.
 */
public final class SearchForm {

    /** Найпізніший рік, який приймає сервер. */
    public static final int MAX_YEAR = 9998;

    /** Одиниця розміру в полі вікна. */
    public enum Unit {
        B("Б", 1), KB("КБ", 1L << 10), MB("МБ", 1L << 20), GB("ГБ", 1L << 30);

        private final String title;
        private final long bytes;

        Unit(String title, long bytes) {
            this.title = title;
            this.bytes = bytes;
        }

        public long bytes() {
            return bytes;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    /** Розмір у полі: текст числа й одиниця. */
    public record Size(String text, Unit unit) {
    }

    /**
     * Значення полів вікна.
     *
     * @param mask      маска імені (кілька — через «;»)
     * @param directory каталог, з якого починається пошук
     * @param recursive шукати й у підкаталогах
     * @param min       мінімальний розмір; порожній текст — без межі
     * @param max       максимальний розмір; порожній текст — без межі
     * @param from      найраніша дата зміни або {@code null}
     * @param to        найпізніша дата зміни або {@code null}
     */
    public record Values(String mask, String directory, boolean recursive, Size min, Size max,
                         LocalDate from, LocalDate to) {
    }

    private SearchForm() {
    }

    /**
     * Нові критерії: копія {@code prototype} зі значеннями полів. Сам {@code prototype} не змінюється.
     *
     * @throws IllegalArgumentException з поясненням для користувача, якщо умови некоректні
     *                                  (зокрема мінімальний розмір більший за максимальний)
     */
    public static SearchCriteria criteria(SearchCriteria prototype, Values v) {
        SearchCriteria next = prototype.copy();
        next.setMask(v.mask().isBlank() ? "*" : v.mask().strip());
        next.setStartDirectory(v.directory());
        next.setRecursive(v.recursive());
        next.setMinSize(size(v.min(), "Мінімальний"));
        next.setMaxSize(size(v.max(), "Максимальний"));
        next.setModifiedFrom(date(v.from()));
        next.setModifiedTo(date(v.to()));
        next.validate();
        return next;
    }

    /** Значення полів для показу критеріїв: розмір — у найбільшій одиниці, що дає ціле число. */
    public static Values values(SearchCriteria c) {
        return new Values(c.getMask(), c.getStartDirectory(), c.isRecursive(), size(c.getMinSize()),
                size(c.getMaxSize()), c.getModifiedFrom(), c.getModifiedTo());
    }

    /**
     * Розмір у байтах із тексту на зразок «1,5» чи «200» і одиниці.
     *
     * @return {@code null}, якщо поле порожнє
     */
    static Long size(Size size, String which) {
        String text = size.text().strip().replace(',', '.');
        if (text.isEmpty()) {
            return null;
        }
        BigDecimal value;
        try {
            value = new BigDecimal(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(which + " розмір має бути числом, наприклад 10 або 1,5");
        }
        if (value.signum() < 0) {
            throw new IllegalArgumentException(which + " розмір не може бути від’ємним");
        }
        BigDecimal bytes = value.multiply(BigDecimal.valueOf(size.unit().bytes())).setScale(0, RoundingMode.HALF_UP);
        if (bytes.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) > 0) {
            throw new IllegalArgumentException(which + " розмір завеликий");
        }
        return bytes.longValueExact();
    }

    private static Size size(Long bytes) {
        if (bytes == null) {
            return new Size("", Unit.KB);
        }
        Unit[] units = Unit.values();
        for (int i = units.length - 1; i > 0; i--) {
            if (bytes != 0 && bytes % units[i].bytes() == 0) {
                return new Size(Long.toString(bytes / units[i].bytes()), units[i]);
            }
        }
        return new Size(Long.toString(bytes), Unit.B);
    }

    private static LocalDate date(LocalDate date) {
        if (date != null && (date.getYear() < 1 || date.getYear() > MAX_YEAR)) {
            throw new IllegalArgumentException(String.format(Locale.ROOT,
                    "Рік у даті має бути від 1 до %d", MAX_YEAR));
        }
        return date;
    }
}
