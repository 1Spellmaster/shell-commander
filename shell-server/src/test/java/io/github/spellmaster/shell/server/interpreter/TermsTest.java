package io.github.spellmaster.shell.server.interpreter;

import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.server.interpreter.Terms.DateTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.MaskTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.NameTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.NumberTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.SizeTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.TypesTerm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Термінальні вирази обчислюються без контексту (контекст потрібен лише шляхам). */
class TermsTest {

    @ParameterizedTest(name = "{0} = {1} байт")
    @CsvSource({"0, 0", "500, 500", "10k, 10240", "10K, 10240", "1.5m, 1572864", "'1,5m', 1572864", "2g, 2147483648",
            "4kb, 4096", "100b, 100"})
    void sizes(String text, long bytes) throws CommandException {
        assertEquals(bytes, new SizeTerm(text).interpret(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "k", "-5", "10x", "1.5.2m", "10 mb"})
    void badSizes(String text) {
        CommandException e = assertThrows(CommandException.class, () -> new SizeTerm(text).interpret(null));
        assertEquals(ErrorCode.INVALID_ARGUMENT, e.code());
    }

    @Test
    void dates() throws CommandException {
        assertEquals(LocalDate.of(2026, 9, 1), new DateTerm("01.09.2026").interpret(null));
        assertEquals(LocalDate.of(2026, 9, 1), new DateTerm("1.9.2026").interpret(null));
        assertEquals(LocalDate.of(2026, 9, 1), new DateTerm("2026-09-01").interpret(null));
        assertThrows(CommandException.class, () -> new DateTerm("31.02.2026").interpret(null));
        assertThrows(CommandException.class, () -> new DateTerm("вчора").interpret(null));
        assertEquals(LocalDate.of(9998, 12, 31), new DateTerm("31.12.9998").interpret(null));
        // за цими межами час у базі даних уже не впорядковується як рядок
        for (String date : new String[]{"31.12.9999", "+10000-01-01", "+999999999-12-31", "-0001-01-01"}) {
            assertThrows(CommandException.class, () -> new DateTerm(date).interpret(null), date);
        }
    }

    @Test
    void operationTypes() throws CommandException {
        assertEquals(Set.of(OperationType.COPY, OperationType.DELETE), new TypesTerm("copy,DEL").interpret(null));
        assertEquals(Set.of(OperationType.RENAME, OperationType.MKDIR), new TypesTerm("rename, md").interpret(null));
        CommandException e = assertThrows(CommandException.class, () -> new TypesTerm("copy,zip").interpret(null));
        assertTrue(e.getMessage().startsWith("Невідомий тип операції «zip»"), e.getMessage());
    }

    @Test
    void namesAndMasks() throws CommandException {
        assertEquals("Звіт 2026.docx", new NameTerm(" Звіт 2026.docx ").interpret(null));
        for (String bad : new String[]{"", "..", "a\\b", "a/b", "c:d", "x*y", "q?"}) {
            assertThrows(CommandException.class, () -> new NameTerm(bad).interpret(null), bad);
        }
        assertTrue(new MaskTerm("*.java").interpret(null).matches("Main.java"));
        assertThrows(CommandException.class, () -> new MaskTerm("a:b").interpret(null));
    }

    @Test
    void numbers() throws CommandException {
        assertEquals(20, new NumberTerm("20").interpret(null));
        for (String bad : new String[]{"0", "-3", "abc", "1.5"}) {
            assertThrows(CommandException.class, () -> new NumberTerm(bad).interpret(null), bad);
        }
    }
}
