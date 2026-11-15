package io.github.spellmaster.shell.common.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchCriteriaTest {

    private static final ZoneId UTC = ZoneOffset.UTC;

    private static SearchCriteria criteria() {
        SearchCriteria c = new SearchCriteria();
        c.setStartDirectory("D:\\Projects");
        c.setMask("*.java");
        c.setMinSize(100L);
        c.setMaxSize(10_000L);
        c.setModifiedFrom(LocalDate.of(2026, 1, 1));
        c.setModifiedTo(LocalDate.of(2026, 12, 31));
        c.setRecursive(true);
        return c;
    }

    private static FileInfo file(String name, long size, String time) {
        return new FileInfo(name, "D:\\Projects\\" + name, false, size, Instant.parse(time), false);
    }

    @Test
    void copyIsEqualButIndependent() {
        SearchCriteria original = criteria();
        SearchCriteria copy = original.copy();
        assertNotSame(original, copy);
        assertEquals(original, copy);

        copy.setMask("*.md");
        copy.setMaxSize(null);
        copy.setRecursive(false);
        assertEquals("*.java", original.getMask());
        assertEquals(10_000L, original.getMaxSize());
        assertTrue(original.isRecursive());
        assertNotEquals(original, copy);
    }

    @Test
    void validCriteriaPass() {
        assertDoesNotThrow(() -> criteria().validate());
        SearchCriteria minimal = new SearchCriteria();
        minimal.setStartDirectory("C:\\");
        assertDoesNotThrow(minimal::validate);
    }

    @Test
    void minSizeGreaterThanMaxIsRejected() {
        SearchCriteria c = criteria();
        c.setMinSize(20_000L);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, c::validate);
        assertEquals("Мінімальний розмір більший за максимальний", e.getMessage());
    }

    @Test
    void otherInvalidCriteriaAreRejected() {
        SearchCriteria noStart = criteria();
        noStart.setStartDirectory(" ");
        assertThrows(IllegalArgumentException.class, noStart::validate);

        SearchCriteria badMask = criteria();
        badMask.setMask("a:b");
        assertThrows(IllegalArgumentException.class, badMask::validate);

        SearchCriteria negative = criteria();
        negative.setMinSize(-1L);
        assertThrows(IllegalArgumentException.class, negative::validate);

        SearchCriteria dates = criteria();
        dates.setModifiedFrom(LocalDate.of(2027, 1, 1));
        assertThrows(IllegalArgumentException.class, dates::validate);
    }

    @Test
    void matchesNameSizeAndDate() {
        SearchCriteria c = criteria();
        assertTrue(c.matches(file("Main.java", 500, "2026-11-15T10:00:00Z"), UTC));
        assertFalse(c.matches(file("README.md", 500, "2026-11-15T10:00:00Z"), UTC), "маска");
        assertFalse(c.matches(file("Big.java", 50_000, "2026-11-15T10:00:00Z"), UTC), "розмір");
        assertFalse(c.matches(file("Old.java", 500, "2025-12-31T23:59:59Z"), UTC), "дата");
        assertTrue(c.matches(file("Edge.java", 100, "2026-12-31T23:59:59Z"), UTC), "межі включно");
    }

    @Test
    void directoriesAreSkippedWhenSizeIsLimited() {
        FileInfo dir = new FileInfo("src.java", "D:\\Projects\\src.java", true, 0,
                Instant.parse("2026-11-15T10:00:00Z"), false);
        assertFalse(criteria().matches(dir, UTC));

        SearchCriteria noSize = criteria();
        noSize.setMinSize(null);
        noSize.setMaxSize(null);
        assertTrue(noSize.matches(dir, UTC));
    }
}
