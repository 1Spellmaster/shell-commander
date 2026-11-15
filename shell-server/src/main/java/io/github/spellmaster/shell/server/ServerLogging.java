package io.github.spellmaster.shell.server;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.StreamHandler;

/**
 * Журнал подій сервера (підключення, входи, невдалі спроби входу, помилки):
 * у консоль і у файл shell-server.log поруч із базою даних.
 * Це технічний журнал адміністратора; журнал файлових операцій користувачів зберігається в базі даних.
 */
final class ServerLogging {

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

        StreamHandler out = new StreamHandler(console, format) {
            @Override
            public synchronized void publish(LogRecord record) {
                super.publish(record);
                flush();
            }
        };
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

    /** Один рядок на подію: {@code 2026-11-15 18:00:00 INFO  Вхід: сеанс 1 (admin, 127.0.0.1:50731)}. */
    private static final class LineFormatter extends Formatter {
        @Override
        public String format(LogRecord r) {
            StringBuilder sb = new StringBuilder()
                    .append(TIME.format(r.getInstant())).append(' ')
                    .append(String.format("%-7s", r.getLevel().getName())).append(' ')
                    .append(formatMessage(r)).append(System.lineSeparator());
            if (r.getThrown() != null) {
                sb.append("        ").append(r.getThrown()).append(System.lineSeparator());
            }
            return sb.toString();
        }
    }
}
