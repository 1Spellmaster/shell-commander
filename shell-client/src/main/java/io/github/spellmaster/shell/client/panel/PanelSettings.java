package io.github.spellmaster.shell.client.panel;

import io.github.spellmaster.shell.common.model.Prototype;

import java.util.Objects;

/**
 * Налаштування файлової панелі: поточний каталог, порядок сортування й показ прихованих об'єктів.
 *
 * <p>Клас є прототипом (шаблон Prototype): щоб відкрити в протилежній панелі той самий каталог
 * з тим самим сортуванням або поміняти панелі місцями, панель отримує копію налаштувань іншої,
 * а не спільний об'єкт, тож подальші зміни однієї панелі не впливають на другу.
 */
public final class PanelSettings implements Prototype<PanelSettings> {

    private String directory;
    private SortKey sortKey = SortKey.NAME;
    private boolean ascending = true;
    private boolean showHidden;

    public PanelSettings() {
    }

    private PanelSettings(PanelSettings other) {
        // усі поля незмінні (String, enum, boolean), тож поверхнева копія є повною
        this.directory = other.directory;
        this.sortKey = other.sortKey;
        this.ascending = other.ascending;
        this.showHidden = other.showHidden;
    }

    @Override
    public PanelSettings copy() {
        return new PanelSettings(this);
    }

    /** Поточний каталог або {@code null}, якщо панель ще нічого не показувала. */
    public String getDirectory() {
        return directory;
    }

    public void setDirectory(String directory) {
        this.directory = directory;
    }

    public SortKey getSortKey() {
        return sortKey;
    }

    public void setSortKey(SortKey sortKey) {
        this.sortKey = Objects.requireNonNull(sortKey, "sortKey");
    }

    public boolean isAscending() {
        return ascending;
    }

    public void setAscending(boolean ascending) {
        this.ascending = ascending;
    }

    public boolean isShowHidden() {
        return showHidden;
    }

    public void setShowHidden(boolean showHidden) {
        this.showHidden = showHidden;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PanelSettings s && ascending == s.ascending && showHidden == s.showHidden
                && sortKey == s.sortKey && Objects.equals(directory, s.directory);
    }

    @Override
    public int hashCode() {
        return Objects.hash(directory, sortKey, ascending, showHidden);
    }

    @Override
    public String toString() {
        return "PanelSettings[" + directory + ", " + sortKey + (ascending ? " ↑" : " ↓")
                + (showHidden ? ", приховані" : "") + "]";
    }
}
