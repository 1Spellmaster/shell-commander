package io.github.spellmaster.shell.common.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NameMaskTest {

    @ParameterizedTest(name = "«{0}» ~ «{1}» = {2}")
    @CsvSource({
            "*.txt,        notes.txt,      true",
            "*.txt,        NOTES.TXT,      true",
            "*.txt,        notes.txt.bak,  false",
            "*,            anything,       true",
            "*.*,          README,         true",
            "report?.doc,  report1.doc,    true",
            "report?.doc,  report12.doc,   false",
            "звіт*,        Звіт_2026.docx, true",
            "a+b(1).txt,   a+b(1).txt,     true",
            "a+b(1).txt,   aab(1).txt,     false",
            "[x].log,      [x].log,        true",
            "[x].log,      x.log,          false",
    })
    void matchesLikeWindows(String mask, String name, boolean expected) {
        assertEquals(expected, NameMask.of(mask).matches(name));
    }

    @Test
    void severalMasksSeparatedBySemicolon() {
        NameMask mask = NameMask.of("*.java; *.md");
        assertEquals(true, mask.matches("Main.java"));
        assertEquals(true, mask.matches("README.md"));
        assertEquals(false, mask.matches("pom.xml"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", ";", "a:b", "dir\\*.txt", "x|y", "\"q\""})
    void rejectsEmptyOrForbidden(String mask) {
        assertThrows(IllegalArgumentException.class, () -> NameMask.of(mask));
    }
}
