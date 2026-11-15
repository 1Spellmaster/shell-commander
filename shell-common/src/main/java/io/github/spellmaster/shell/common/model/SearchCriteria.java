package io.github.spellmaster.shell.common.model;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;

/**
 * Критерії пошуку файлів і каталогів (ФВ-11): початковий каталог, маска імені, межі розміру,
 * межі дати зміни й ознака пошуку в підкаталогах.
 *
 * <p>Клас є прототипом (шаблон Prototype): клієнт зберігає критерії останнього пошуку
 * і, щоб повторити пошук зі зміненими умовами, змінює їхню копію, а не оригінал.
 */
public final class SearchCriteria implements Prototype<SearchCriteria> {

    private String startDirectory = "";
    private String mask = "*";
    private Long minSize;
    private Long maxSize;
    private LocalDate modifiedFrom;
    private LocalDate modifiedTo;
    private boolean recursive = true;

    public SearchCriteria() {
    }

    private SearchCriteria(SearchCriteria other) {
        // усі поля незмінні (String, Long, LocalDate), тож поверхнева копія є повною
        this.startDirectory = other.startDirectory;
        this.mask = other.mask;
        this.minSize = other.minSize;
        this.maxSize = other.maxSize;
        this.modifiedFrom = other.modifiedFrom;
        this.modifiedTo = other.modifiedTo;
        this.recursive = other.recursive;
    }

    @Override
    public SearchCriteria copy() {
        return new SearchCriteria(this);
    }

    /**
     * Перевіряє узгодженість критеріїв.
     *
     * @throws IllegalArgumentException з поясненням українською, якщо критерії некоректні
     */
    public void validate() {
        if (startDirectory == null || startDirectory.isBlank()) {
            throw new IllegalArgumentException("Не задано каталог, з якого починається пошук");
        }
        NameMask.of(mask == null ? "" : mask);
        if ((minSize != null && minSize < 0) || (maxSize != null && maxSize < 0)) {
            throw new IllegalArgumentException("Розмір не може бути від’ємним");
        }
        if (minSize != null && maxSize != null && minSize > maxSize) {
            throw new IllegalArgumentException("Мінімальний розмір більший за максимальний");
        }
        if (modifiedFrom != null && modifiedTo != null && modifiedFrom.isAfter(modifiedTo)) {
            throw new IllegalArgumentException("Початкова дата пізніша за кінцеву");
        }
    }

    /** Чи задано обмеження розміру (тоді каталоги в результати не потрапляють). */
    public boolean hasSizeLimit() {
        return minSize != null || maxSize != null;
    }

    /**
     * Чи відповідає об'єкт критеріям (без урахування початкового каталогу та підкаталогів).
     *
     * @param zone часовий пояс, у якому порівнюються дати зміни
     */
    public boolean matches(FileInfo file, ZoneId zone) {
        if (!NameMask.of(mask).matches(file.name())) {
            return false;
        }
        if (hasSizeLimit()) {
            if (file.directory()) {
                return false;
            }
            if (minSize != null && file.size() < minSize) {
                return false;
            }
            if (maxSize != null && file.size() > maxSize) {
                return false;
            }
        }
        LocalDate date = file.modified().atZone(zone).toLocalDate();
        if (modifiedFrom != null && date.isBefore(modifiedFrom)) {
            return false;
        }
        return modifiedTo == null || !date.isAfter(modifiedTo);
    }

    public String getStartDirectory() {
        return startDirectory;
    }

    public void setStartDirectory(String startDirectory) {
        this.startDirectory = startDirectory;
    }

    public String getMask() {
        return mask;
    }

    public void setMask(String mask) {
        this.mask = mask;
    }

    public Long getMinSize() {
        return minSize;
    }

    public void setMinSize(Long minSize) {
        this.minSize = minSize;
    }

    public Long getMaxSize() {
        return maxSize;
    }

    public void setMaxSize(Long maxSize) {
        this.maxSize = maxSize;
    }

    public LocalDate getModifiedFrom() {
        return modifiedFrom;
    }

    public void setModifiedFrom(LocalDate modifiedFrom) {
        this.modifiedFrom = modifiedFrom;
    }

    public LocalDate getModifiedTo() {
        return modifiedTo;
    }

    public void setModifiedTo(LocalDate modifiedTo) {
        this.modifiedTo = modifiedTo;
    }

    public boolean isRecursive() {
        return recursive;
    }

    public void setRecursive(boolean recursive) {
        this.recursive = recursive;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SearchCriteria c
                && recursive == c.recursive
                && Objects.equals(startDirectory, c.startDirectory)
                && Objects.equals(mask, c.mask)
                && Objects.equals(minSize, c.minSize)
                && Objects.equals(maxSize, c.maxSize)
                && Objects.equals(modifiedFrom, c.modifiedFrom)
                && Objects.equals(modifiedTo, c.modifiedTo);
    }

    @Override
    public int hashCode() {
        return Objects.hash(startDirectory, mask, minSize, maxSize, modifiedFrom, modifiedTo, recursive);
    }

    @Override
    public String toString() {
        return "SearchCriteria[start=" + startDirectory + ", mask=" + mask + ", size=" + minSize + ".." + maxSize
                + ", date=" + modifiedFrom + ".." + modifiedTo + ", recursive=" + recursive + "]";
    }
}
