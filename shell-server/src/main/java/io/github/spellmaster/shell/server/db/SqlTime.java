package io.github.spellmaster.shell.server.db;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * Перетворення часу для бази даних: рядок UTC фіксованої довжини {@code 2026-11-15 09:30:15.123}.
 * Такі рядки впорядковуються так само, як моменти часу, і їх розуміють функції дат SQLite.
 */
public final class SqlTime {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS");

    private SqlTime() {
    }

    /** Момент часу → рядок для бази даних (точність — мілісекунди). */
    public static String format(Instant instant) {
        return FORMAT.format(instant.truncatedTo(ChronoUnit.MILLIS).atOffset(ZoneOffset.UTC));
    }

    /** Рядок із бази даних → момент часу. */
    public static Instant parse(String text) {
        return LocalDateTime.parse(text, FORMAT).toInstant(ZoneOffset.UTC);
    }
}
