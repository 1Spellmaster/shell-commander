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

    /** Якби такі лексеми ділилися, del C:\\Temp\\"New folder" видалила б увесь C:\\Temp. */
    @Test
    void quotesMustEncloseWholeArgument() {
        for (String command : new String[]{"del C:\\Temp\\\"New folder\"", "del \"C:\\Temp\"\\old",
                "copy \"a\"\"b\" D:\\"}) {
            CommandException e = assertThrows(CommandException.class, () -> Lexer.tokenize(command), command);
            assertTrue(e.getMessage().startsWith("Лапки мають охоплювати аргумент повністю"), e.getMessage());
        }
    }

    @Test
    void quotedStringMayBeEmpty() throws CommandException {
        List<Token> t = Lexer.tokenize("ren a.txt \"\"");
        assertEquals(List.of("ren", "a.txt", ""), t.stream().map(Token::text).toList());
        assertTrue(t.get(2).quoted());
    }

    @Test
    void onlySpaceAndTabSeparateArguments() throws CommandException {
        for (String name : new String[]{"New\u3000folder", "a\u2003b", "a\u2028b", "a\nb", "a\u00a0b"}) {
            assertEquals(List.of("del", name), Lexer.tokenize("del " + name).stream().map(Token::text).toList());
        }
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
