package io.github.spellmaster.shell.server;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Журнал подій сервера (підключення, входи, невдалі спроби входу, помилки):
 * у консоль і у файл shell-server.log поруч із базою даних.
 * Це технічний журнал адміністратора; журнал файлових операцій користувачів зберігається в базі даних.
 *
 * <p>У повідомлення потрапляють дані клієнта (логін, текст запиту), тому подія завжди займає один рядок:
 * інакше логін із переведенням рядка дописав би в журнал вигаданий «успішний вхід».
 */
final class ServerLogging {

    private static final int MAX_EVENT_LENGTH = 2_000;
    private static final Pattern LINE_BREAKING = Pattern.compile("[\\p{Cc}\\u2028\\u2029]");

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private ServerLogging() {
    }

    static void configure(Path logFile, PrintStream console) throws IOException {
        Logger root = Logger.getLogger("");
        for (Handler h : root.getHandlers()) {
            root.removeHandler(h);
        }
        Formatter format = new LineFormatter();

        // через сам потік консолі, а не байтами StreamHandler: так текст має кодування консолі (див. ConsoleText)
        Handler out = new Handler() {
            @Override
            public synchronized void publish(LogRecord record) {
                if (isLoggable(record)) {
                    console.print(getFormatter().format(record));
                    console.flush();
                }
            }

            @Override
            public void flush() {
                console.flush();
            }

            @Override
            public void close() {
                flush();  // консоль не закривається разом із журналом
            }
        };
        out.setFormatter(format);
        out.setLevel(Level.INFO);
        root.addHandler(out);

        Path dir = logFile.toAbsolutePath().getParent();
        if (dir != null) {
            Files.createDirectories(dir);
        }
        FileHandler file = new FileHandler(logFile.toString(), true);  // дописування в той самий файл
        file.setEncoding(StandardCharsets.UTF_8.name());
        file.setFormatter(format);
        root.addHandler(file);
        root.setLevel(Level.INFO);
    }

    /**
     * Дописує подію прямо у файл. Потрібно під час зупинки: обробники {@code java.util.logging} тоді вже
     * закрито його власним обробником завершення JVM, і звичайний запис зник би.
     */
    static void append(Path logFile, String message) {
        try {
            Files.writeString(logFile, new LineFormatter().format(new LogRecord(Level.INFO, message)),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.err.println("Не вдалося записати журнал сервера: " + e.getMessage());
        }
    }

    private static String oneLine(String text) {
        if (text == null) {
            return "";
        }
        String shortened = text.length() > MAX_EVENT_LENGTH ? text.substring(0, MAX_EVENT_LENGTH) + "…" : text;
        return LINE_BREAKING.matcher(shortened).replaceAll("?");
    }

    /** Один рядок на подію: {@code 2026-11-15 18:00:00 INFO  Вхід: сеанс 1 (admin, 127.0.0.1:50731)}. */
    private static final class LineFormatter extends Formatter {
        @Override
        public String format(LogRecord r) {
            StringBuilder sb = new StringBuilder()
                    .append(TIME.format(r.getInstant())).append(' ')
                    .append(String.format("%-7s", r.getLevel().getName())).append(' ')
                    .append(oneLine(formatMessage(r))).append(System.lineSeparator());
            if (r.getThrown() != null) {
                sb.append("        ").append(oneLine(r.getThrown().toString())).append(System.lineSeparator());
            }
            return sb.toString();
        }
    }
}
