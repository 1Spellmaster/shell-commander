package io.github.spellmaster.shell.server.cli;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.UncheckedIOException;

/** Введення пароля адміністратором сервера. */
@FunctionalInterface
public interface PasswordReader {

    /**
     * Запитує пароль.
     *
     * @return введені символи або {@code null}, якщо введення закінчилося
     */
    char[] read(String prompt);

    /**
     * Читання з консолі без відображення символів; якщо консолі немає (запуск із IDE
     * чи з перенаправленим введенням), пароль читається зі стандартного входу як звичайний рядок.
     */
    static PasswordReader system(PrintStream out) {
        Console console = System.console();
        if (console != null) {
            // запрошення — як текст, а не шаблон формату; символи, яких немає в кодуванні консолі, замінюються
            return prompt -> console.readPassword("%s", ConsoleText.fit(prompt, console.charset()));
        }
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        return prompt -> {
            out.print(prompt);
            out.flush();
            try {
                String line = in.readLine();
                return line == null ? null : line.toCharArray();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
    }
}
