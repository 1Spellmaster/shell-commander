package io.github.spellmaster.shell.server.cli;

import java.io.Console;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Текст для консолі Windows, кодування якої не має частини символів.
 *
 * <p>Сервер, запущений ярликом встановленої програми, працює в консолі з кодовою сторінкою 866: у ній немає
 * літер «І», «і», «Ґ», «ґ», лапок «», тире й апострофа, і Java вивела б замість них «?». Такі символи
 * замінюються найближчими доступними («і» — латинською «i», що виглядає так само). Скрипти пакета
 * перемикають консоль на UTF-8, і тоді текст виводиться без змін.
 */
public final class ConsoleText {

    private static final Map<Character, String> SUBSTITUTES = Map.ofEntries(
            Map.entry('І', "I"), Map.entry('і', "i"), Map.entry('Ґ', "Г"), Map.entry('ґ', "г"),
            Map.entry('«', "\""), Map.entry('»', "\""), Map.entry('“', "\""), Map.entry('”', "\""),
            Map.entry('’', "'"), Map.entry('ʼ', "'"), Map.entry('—', "-"), Map.entry('–', "-"),
            Map.entry('…', "..."), Map.entry('→', "->"), Map.entry('·', "-"), Map.entry('№', "N"));

    private ConsoleText() {
    }

    /** Текст, кожен символ якого можна записати в кодуванні {@code charset}. */
    public static String fit(String text, Charset charset) {
        if (text == null || charset.equals(StandardCharsets.UTF_8)) {
            return text;
        }
        CharsetEncoder encoder = charset.newEncoder();
        if (encoder.canEncode(text)) {
            return text;
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (encoder.canEncode(c)) {
                sb.append(c);
            } else {
                sb.append(SUBSTITUTES.getOrDefault(c, "?"));
            }
        }
        return sb.toString();
    }

    /** Кодування консолі, якщо програма в ній працює, інакше {@code null}. */
    public static Charset consoleCharset() {
        Console console = System.console();
        return console != null ? console.charset() : null;
    }

    /**
     * Потік виводу для консолі: текст пристосовується до її кодування. Якщо консолі немає (вивід
     * перенаправлено у файл) або вона працює в UTF-8, повертається сам {@code out}.
     */
    public static PrintStream forConsole(PrintStream out) {
        Charset charset = consoleCharset();
        if (charset == null || charset.equals(StandardCharsets.UTF_8)) {
            return out;
        }
        return new FittingStream(out, charset);
    }

    /** {@link PrintStream}, що замінює символи, яких немає в кодуванні консолі. */
    static final class FittingStream extends PrintStream {
        private final Charset charset;

        FittingStream(OutputStream out, Charset charset) {
            super(out, true, charset);
            this.charset = charset;
        }

        @Override
        public void print(String s) {
            super.print(fit(String.valueOf(s), charset));
        }

        @Override
        public void print(Object obj) {
            print(String.valueOf(obj));
        }

        @Override
        public void print(char c) {
            print(String.valueOf(c));
        }

        @Override
        public void print(char[] s) {
            print(new String(s));
        }

        @Override
        public void println(String x) {
            synchronized (this) {
                print(x);
                println();
            }
        }

        @Override
        public void println(Object x) {
            println(String.valueOf(x));
        }
    }
}
