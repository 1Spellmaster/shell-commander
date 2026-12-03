package io.github.spellmaster.shell.server.cli;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/** Текст для консолі з кодовою сторінкою 866, у якій немає «і», «ґ», лапок «», тире й апострофа. */
class ConsoleTextTest {

    private static final Charset CP866 = Charset.forName("IBM866");

    @Test
    void missingLettersAndPunctuationGetLookAlikes() {
        assertEquals("Сервер приймає пiдключення на порту 7007",
                ConsoleText.fit("Сервер приймає підключення на порту 7007", CP866));
        assertEquals("Iм'я \"звiт.txt\" - ...", ConsoleText.fit("Ім’я «звіт.txt» — …", CP866));
        assertEquals("Ґанок -> ганок", ConsoleText.fit("Ґанок → ґанок", CP866).replace('Г', 'Ґ'));
        assertEquals("Їжак, є", ConsoleText.fit("Їжак, є", CP866), "ї і є у 866 є — лишаються");
        assertEquals("?", ConsoleText.fit("☺", CP866));
    }

    @Test
    void utf8AndRepresentableTextStayUnchanged() {
        String text = "Ім’я «звіт.txt» — …";
        assertSame(text, ConsoleText.fit(text, StandardCharsets.UTF_8));
        assertSame("ASCII only", ConsoleText.fit("ASCII only", CP866));
    }

    @Test
    void streamWritesInConsoleCharset() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream out = new ConsoleText.FittingStream(bytes, CP866);
        out.println("Відключено клієнта «127.0.0.1»");
        out.print('і');
        out.printf("%s%n", "— ґ");
        out.flush();
        assertEquals("Вiдключено клiєнта \"127.0.0.1\"" + System.lineSeparator() + "i- г" + System.lineSeparator(),
                bytes.toString(CP866));
    }
}
