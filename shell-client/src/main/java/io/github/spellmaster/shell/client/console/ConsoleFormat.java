package io.github.spellmaster.shell.client.console;

import io.github.spellmaster.shell.client.panel.Formats;
import io.github.spellmaster.shell.common.model.Bookmark;
import io.github.spellmaster.shell.common.model.DriveInfo;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.LogEntry;
import io.github.spellmaster.shell.common.protocol.message.Failure;

import java.time.ZoneId;
import java.util.List;

/** Текстове подання відповідей сервера для виводу командного рядка. */
public final class ConsoleFormat {

    /** Ширина стовпця розміру: «<Папка>» або розмір із розділенням розрядів. */
    private static final int SIZE_WIDTH = 15;

    private ConsoleFormat() {
    }

    /** Запрошення командного рядка: «D:\Projects>». */
    public static String prompt(String directory) {
        return (directory == null ? "" : directory) + ">";
    }

    /** Вміст каталогу (команда {@code dir}): дата, розмір або «<Папка>», ім'я; підсумок. */
    public static String listing(String path, List<FileInfo> entries, ZoneId zone) {
        StringBuilder sb = new StringBuilder(" Вміст каталогу ").append(path).append('\n');
        long files = 0;
        long dirs = 0;
        long bytes = 0;
        for (FileInfo f : entries) {
            String size = f.directory() ? "<Папка>" : Formats.bytes(f.size());
            sb.append(Formats.date(f.modified(), zone)).append("  ")
                    .append(" ".repeat(Math.max(0, SIZE_WIDTH - size.length()))).append(size)
                    .append("  ").append(f.name()).append('\n');
            if (f.directory()) {
                dirs++;
            } else {
                files++;
                bytes += f.size();
            }
        }
        sb.append("  файлів: ").append(files).append(" (").append(Formats.human(bytes)).append("), каталогів: ")
                .append(dirs);
        return sb.toString();
    }

    /** Перелік дисків (команда {@code drives}). */
    public static String drives(List<DriveInfo> drives) {
        if (drives.isEmpty()) {
            return "Дисків не знайдено";
        }
        StringBuilder sb = new StringBuilder();
        for (DriveInfo d : drives) {
            if (!sb.isEmpty()) {
                sb.append('\n');
            }
            sb.append(Formats.drive(d));
        }
        return sb.toString();
    }

    /** Закладки (команди {@code bookmark list|add|del}). */
    public static String bookmarks(List<Bookmark> bookmarks) {
        if (bookmarks.isEmpty()) {
            return "Закладок немає";
        }
        StringBuilder sb = new StringBuilder("Закладки:");
        for (Bookmark b : bookmarks) {
            sb.append("\n  ").append(b.name()).append("  →  ").append(b.path());
        }
        return sb.toString();
    }

    /** Записи журналу операцій (команда {@code log}), від найновішого. */
    public static String log(List<LogEntry> entries, ZoneId zone) {
        if (entries.isEmpty()) {
            return "У журналі немає записів за цими умовами";
        }
        StringBuilder sb = new StringBuilder();
        for (LogEntry e : entries) {
            if (!sb.isEmpty()) {
                sb.append('\n');
            }
            sb.append(Formats.date(e.time(), zone)).append("  ").append(e.login()).append("  ")
                    .append(e.operation().title()).append(" — ").append(e.result().title());
            if (e.source() != null) {
                sb.append("\n    ").append(e.source());
            }
            if (e.target() != null) {
                sb.append("\n    → ").append(e.target());
            }
            if (e.details() != null && !e.details().isBlank()) {
                sb.append("\n    ").append(e.details());
            }
        }
        sb.append("\n  записів: ").append(entries.size());
        return sb.toString();
    }

    /** Чергова частина результатів пошуку: повні шляхи, каталоги — з «\» у кінці. */
    public static String found(List<FileInfo> found) {
        StringBuilder sb = new StringBuilder();
        for (FileInfo f : found) {
            if (!sb.isEmpty()) {
                sb.append('\n');
            }
            sb.append(f.path());
            if (f.directory() && !f.path().endsWith("\\")) {
                sb.append('\\');
            }
        }
        return sb.toString();
    }

    /** Об'єкти, які операція не обробила: «шлях — причина». */
    public static String failures(List<Failure> failures) {
        StringBuilder sb = new StringBuilder("Не вдалося обробити: ").append(Formats.objects(failures.size()));
        for (Failure f : failures) {
            sb.append("\n  ").append(f.path()).append(" — ").append(f.reason());
        }
        return sb.toString();
    }
}
