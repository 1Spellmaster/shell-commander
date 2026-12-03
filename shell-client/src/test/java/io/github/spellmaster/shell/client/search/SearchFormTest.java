package io.github.spellmaster.shell.client.search;

import io.github.spellmaster.shell.client.operation.CommandText;
import io.github.spellmaster.shell.client.search.SearchForm.Size;
import io.github.spellmaster.shell.client.search.SearchForm.Unit;
import io.github.spellmaster.shell.client.search.SearchForm.Values;
import io.github.spellmaster.shell.common.model.SearchCriteria;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Поля вікна пошуку, перевірка умов і Prototype (повторення пошуку зі зміненими умовами). */
class SearchFormTest {

    private static Values values(String min, Unit minUnit, String max, Unit maxUnit) {
        return new Values("*.txt", "D:\\Дані", true, new Size(min, minUnit), new Size(max, maxUnit), null, null);
    }

    @Test
    void sizesAreConvertedToBytes() {
        SearchCriteria c = SearchForm.criteria(new SearchCriteria(), values("1,5", Unit.KB, "2", Unit.MB));
        assertEquals(1536L, c.getMinSize());
        assertEquals(2L << 20, c.getMaxSize());
        SearchCriteria none = SearchForm.criteria(new SearchCriteria(), values(" ", Unit.KB, "", Unit.GB));
        assertNull(none.getMinSize());
        assertNull(none.getMaxSize());
        assertEquals(0L, SearchForm.criteria(new SearchCriteria(), values("0", Unit.B, "", Unit.B)).getMinSize());
    }

    @Test
    void conditionsAreCheckedBeforeSearch() {
        IllegalArgumentException minMax = assertThrows(IllegalArgumentException.class,
                () -> SearchForm.criteria(new SearchCriteria(), values("2", Unit.MB, "1", Unit.MB)));
        assertEquals("Мінімальний розмір більший за максимальний", minMax.getMessage());
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> SearchForm.criteria(new SearchCriteria(), values("-1", Unit.KB, "", Unit.KB))).getMessage()
                .contains("від’ємним"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> SearchForm.criteria(new SearchCriteria(), values("10k", Unit.KB, "", Unit.KB))).getMessage()
                .contains("числом"));
        Values dates = new Values("*", "D:\\", true, new Size("", Unit.KB), new Size("", Unit.KB),
                LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1));
        assertEquals("Початкова дата пізніша за кінцеву",
                assertThrows(IllegalArgumentException.class, () -> SearchForm.criteria(new SearchCriteria(), dates)).getMessage());
        Values noDir = new Values("*", "", true, new Size("", Unit.KB), new Size("", Unit.KB), null, null);
        assertThrows(IllegalArgumentException.class, () -> SearchForm.criteria(new SearchCriteria(), noDir));
        Values year = new Values("*", "D:\\", true, new Size("", Unit.KB), new Size("", Unit.KB),
                LocalDate.of(9999, 1, 1), null);
        assertThrows(IllegalArgumentException.class, () -> SearchForm.criteria(new SearchCriteria(), year));
    }

    @Test
    void newSearchChangesCopyNotRememberedCriteria() {
        SearchCriteria last = SearchForm.criteria(new SearchCriteria(), values("1", Unit.KB, "", Unit.KB));
        SearchCriteria remembered = last.copy();

        SearchCriteria next = SearchForm.criteria(last, new Values("*.java", "E:\\src", false,
                new Size("", Unit.KB), new Size("5", Unit.MB), LocalDate.of(2026, 1, 1), null));
        assertNotSame(last, next);
        assertEquals(remembered, last, "останні умови не змінилися");
        assertEquals("*.java", next.getMask());
        assertFalse(next.isRecursive());
        assertNull(next.getMinSize());

        assertThrows(IllegalArgumentException.class, () -> SearchForm.criteria(last, values("9", Unit.GB, "1", Unit.KB)));
        assertEquals(remembered, last, "некоректні умови теж не псують збережених");
    }

    @Test
    void criteriaShownBackInFieldsInLargestWholeUnit() {
        SearchCriteria c = new SearchCriteria();
        c.setStartDirectory("D:\\");
        c.setMinSize(1500L);
        c.setMaxSize(3L << 20);
        Values v = SearchForm.values(c);
        assertEquals(new Size("1500", Unit.B), v.min());
        assertEquals(new Size("3", Unit.MB), v.max());
        assertEquals(c, SearchForm.criteria(new SearchCriteria(), v), "поля → критерії → поля без втрат");
        assertEquals(new Size("", Unit.KB), SearchForm.values(new SearchCriteria()).min());
    }

    @Test
    void findCommandCarriesAllConditions() {
        SearchCriteria c = new SearchCriteria();
        c.setStartDirectory("D:\\Мої документи");
        c.setMask("*.txt;звіт*");
        assertEquals("find \"*.txt;звіт*\" in \"D:\\Мої документи\"", CommandText.find(c));
        c.setMinSize(1024L);
        c.setModifiedTo(LocalDate.of(2026, 12, 31));
        c.setRecursive(false);
        assertEquals("find \"*.txt;звіт*\" in \"D:\\Мої документи\" -size 1024.. -date ..2026-12-31 -norec",
                CommandText.find(c));
        c.setMaxSize(2048L);
        c.setModifiedFrom(LocalDate.of(2026, 1, 2));
        assertTrue(CommandText.find(c).contains(" -size 1024..2048 -date 2026-01-02..2026-12-31"));
    }
}
