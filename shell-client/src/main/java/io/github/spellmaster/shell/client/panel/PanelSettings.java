package io.github.spellmaster.shell.client.panel;

import java.util.Objects;

/**
 * Налаштування файлової панелі: поточний каталог, порядок сортування й показ прихованих об'єктів.
 *
 * <p>Значення незмінне: панель, що змінює сортування чи каталог, отримує новий об'єкт ({@code with…}).
 * Тому, коли протилежна панель відкриває той самий каталог (Ctrl+O) або панелі міняються місцями (Ctrl+U),
 * їм можна передати сам об'єкт — подальші зміни однієї панелі на другу не впливають.
 *
 * @param directory  поточний каталог або {@code null}, якщо панель ще нічого не показувала
 * @param sortKey    стовпець сортування
 * @param ascending  за зростанням
 * @param showHidden показувати приховані об'єкти
 */
public record PanelSettings(String directory, SortKey sortKey, boolean ascending, boolean showHidden) {

    /** Налаштування нової панелі: за іменем, за зростанням, без прихованих. */
    public static final PanelSettings INITIAL = new PanelSettings(null, SortKey.NAME, true, false);

    public PanelSettings {
        Objects.requireNonNull(sortKey, "sortKey");
    }

    public PanelSettings withDirectory(String newDirectory) {
        return new PanelSettings(newDirectory, sortKey, ascending, showHidden);
    }

    public PanelSettings withSort(SortKey key, boolean newAscending) {
        return new PanelSettings(directory, key, newAscending, showHidden);
    }

    public PanelSettings withShowHidden(boolean show) {
        return new PanelSettings(directory, sortKey, ascending, show);
    }

    @Override
    public String toString() {
        return "PanelSettings[" + directory + ", " + sortKey + (ascending ? " ↑" : " ↓")
                + (showHidden ? ", приховані" : "") + "]";
    }
}
