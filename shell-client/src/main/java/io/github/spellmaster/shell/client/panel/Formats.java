package io.github.spellmaster.shell.client.panel;

import io.github.spellmaster.shell.common.model.DriveInfo;

import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Подання розмірів, дат і дисків українською. */
public final class Formats {

    private static final Locale UKRAINIAN = Locale.forLanguageTag("uk");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
    private static final String[] UNITS = {"КБ", "МБ", "ГБ", "ТБ"};

    private Formats() {
    }

    /** Розмір у байтах із розділенням груп розрядів: «1 234 567». */
    public static String bytes(long size) {
        return NumberFormat.getIntegerInstance(UKRAINIAN).format(size);
    }

    /** Розмір для людини: «512 Б», «3,4 МБ». */
    public static String human(long bytes) {
        if (bytes < 1024) {
            return bytes + " Б";
        }
        double value = bytes;
        int unit = -1;
        while (value >= 1024 && unit < UNITS.length - 1) {
            value /= 1024;
            unit++;
        }
        return String.format(UKRAINIAN, "%.1f %s", value, UNITS[unit]);
    }

    /** Кількість об'єктів з узгодженим словом: «1 об'єкт», «3 об'єкти», «12 об'єктів». */
    public static String objects(long count) {
        long tens = count % 100;
        long ones = count % 10;
        String word = tens >= 11 && tens <= 14 || ones == 0 || ones >= 5 ? "об'єктів"
                : ones == 1 ? "об'єкт" : "об'єкти";
        return count + " " + word;
    }

    /** Дата зміни в часовому поясі комп'ютера користувача. */
    public static String date(Instant time, ZoneId zone) {
        return DATE.format(time.atZone(zone));
    }

    /** Коротка назва диска: «C:». */
    public static String driveLetter(DriveInfo drive) {
        String root = drive.root();
        return root.endsWith("\\") && root.length() > 1 ? root.substring(0, root.length() - 1) : root;
    }

    /** Опис диска для списку (ФВ-04): тип, мітка, вільний і загальний обсяг. */
    public static String drive(DriveInfo drive) {
        StringBuilder sb = new StringBuilder(driveLetter(drive)).append("  ").append(drive.type().title());
        if (!drive.label().isBlank()) {
            sb.append(" «").append(drive.label()).append('»');
        }
        if (drive.ready()) {
            sb.append(" — вільно ").append(human(drive.freeSpace())).append(" з ").append(human(drive.totalSpace()));
        } else {
            sb.append(" — недоступний");
        }
        return sb.toString();
    }
}
