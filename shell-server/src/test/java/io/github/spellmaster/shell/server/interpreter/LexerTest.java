package io.github.spellmaster.shell.server.interpreter;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LexerTest {

    @Test
    void splitsWordsAndQuotedStrings() throws CommandException {
        List<Token> t = Lexer.tokenize("  copy \"C:\\Мої документи\\звіт.docx\"\tD:\\Backup ");
        assertEquals(List.of(
                new Token("copy", false, 3),
                new Token("C:\\Мої документи\\звіт.docx", true, 8),
                new Token("D:\\Backup", false, 37)), t);
    }

    @Test
    void quotesSplitAdjacentWordsAndMayBeEmpty() throws CommandException {
        List<Token> t = Lexer.tokenize("ren a.txt\"b c.txt\" \"\"");
        assertEquals(List.of("ren", "a.txt", "b c.txt", ""), t.stream().map(Token::text).toList());
        assertTrue(t.get(3).quoted());
    }

    @Test
    void emptyInputHasNoTokens() throws CommandException {
        assertTrue(Lexer.tokenize("   ").isEmpty());
    }

    @Test
    void unterminatedQuoteReportsPosition() {
        CommandException e = assertThrows(CommandException.class, () -> Lexer.tokenize("cd \"C:\\Docs"));
        assertEquals("Незакрита лапка (позиція 4)", e.getMessage());
    }

    @Test
    void keywordsAndOptions() {
        assertTrue(new Token("IN", false, 1).is("in"));
        assertFalse(new Token("in", true, 1).is("in"), "текст у лапках не є ключовим словом");
        assertTrue(new Token("-size", false, 1).isOption());
        assertFalse(new Token("-", false, 1).isOption());
        assertFalse(new Token("-5", false, 1).isOption());
        assertFalse(new Token("-size", true, 1).isOption());
    }
}
