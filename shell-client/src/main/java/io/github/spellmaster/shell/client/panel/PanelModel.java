package io.github.spellmaster.shell.client.panel;

import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.NameMask;

import java.text.CollationKey;
import java.text.Collator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Вміст і стан однієї файлової панелі без прив'язки до інтерфейсу: що показати (ФВ-02), у якому порядку
 * (ФВ-12) і що виділено (ФВ-06). Каталоги завжди йдуть перед файлами, а «..» — першим рядком.
 */
public final class PanelModel {

    private final PanelSettings settings = new PanelSettings();
    private String parent;
    private List<FileInfo> all = List.of();
    private final Map<FileInfo, Keys> keys = new HashMap<>();
    /** Виділені об'єкти за іменем (у межах каталогу ім'я унікальне). */
    private final Set<String> marked = new LinkedHashSet<>();
    private List<Entry> rows = List.of();

    /** Ключі порівняння за українською абеткою, обчислені один раз на об'єкт (НФВ-01). */
    private record Keys(CollationKey name, CollationKey extension) {
    }

    /** Підсумок для рядка під таблицею. */
    public record Summary(int directories, int files, int markedCount, long markedBytes) {
    }

    /**
     * Показує вміст каталогу. Виділення зберігається, лише якщо це той самий каталог (оновлення).
     *
     * @param parent батьківський каталог або {@code null} для кореня диска
     */
    public void show(String directory, String parent, List<FileInfo> entries) {
        boolean same = directory.equalsIgnoreCase(String.valueOf(settings.getDirectory()));
        settings.setDirectory(directory);
        this.parent = parent;
        this.all = List.copyOf(entries);
        keys.clear();
        Collator collator = collator();
        for (FileInfo f : all) {
            keys.put(f, new Keys(collator.getCollationKey(f.name()), collator.getCollationKey(f.extension())));
        }
        if (same) {
            Set<String> present = new LinkedHashSet<>();
            all.forEach(f -> present.add(f.name()));
            marked.retainAll(present);
        } else {
            marked.clear();
        }
        rebuild();
    }

    /** Поточні налаштування (живий об'єкт панелі). */
    public PanelSettings settings() {
        return settings;
    }

    /** Копія налаштувань для іншої панелі (Prototype). */
    public PanelSettings snapshot() {
        return settings.copy();
    }

    /** Застосовує сортування й показ прихованих з чужих налаштувань; каталог відкриває панель сама. */
    public void applyView(PanelSettings other) {
        settings.setSortKey(other.getSortKey());
        settings.setAscending(other.isAscending());
        setShowHidden(other.isShowHidden());
        rebuild();
    }

    public String directory() {
        return settings.getDirectory();
    }

    public String parent() {
        return parent;
    }

    /** Рядки в порядку показу. */
    public List<Entry> rows() {
        return rows;
    }

    public void sortBy(SortKey key, boolean ascending) {
        settings.setSortKey(key);
        settings.setAscending(ascending);
        rebuild();
    }

    /** Прихований об'єкт, який перестав бути видимим, перестає бути й виділеним. */
    public void setShowHidden(boolean show) {
        settings.setShowHidden(show);
        if (!show) {
            all.stream().filter(FileInfo::hidden).forEach(f -> marked.remove(f.name()));
        }
        rebuild();
    }

    // ------------------------------------------------------------------ виділення (ФВ-06)

    public boolean isMarked(Entry entry) {
        return !entry.up() && marked.contains(entry.info().name());
    }

    /** Змінює виділення рядка; «..» не виділяється. */
    public void toggle(Entry entry) {
        if (entry.up()) {
            return;
        }
        String name = entry.info().name();
        if (!marked.remove(name)) {
            marked.add(name);
        }
    }

    /**
     * Виділяє або знімає виділення з видимих об'єктів, чиї імена відповідають масці.
     *
     * @param files лише файли (як «*.*» у двопанельних менеджерах) чи й каталоги
     * @return скільки рядків змінилося
     */
    public int markByMask(NameMask mask, boolean select, boolean files) {
        int changed = 0;
        for (Entry e : rows) {
            if (e.up() || (files && e.info().directory()) || !mask.matches(e.info().name())) {
                continue;
            }
            boolean was = marked.contains(e.info().name());
            if (select && !was) {
                marked.add(e.info().name());
                changed++;
            } else if (!select && was) {
                marked.remove(e.info().name());
                changed++;
            }
        }
        return changed;
    }

    public void markAll() {
        rows.stream().filter(e -> !e.up()).forEach(e -> marked.add(e.info().name()));
    }

    public void clearMarks() {
        marked.clear();
    }

    /** Виділені об'єкти в порядку показу. */
    public List<FileInfo> marked() {
        List<FileInfo> result = new ArrayList<>();
        for (Entry e : rows) {
            if (isMarked(e)) {
                result.add(e.info());
            }
        }
        return result;
    }

    public Summary summary() {
        int dirs = 0;
        int files = 0;
        int count = 0;
        long bytes = 0;
        for (Entry e : rows) {
            if (e.up()) {
                continue;
            }
            if (e.info().directory()) {
                dirs++;
            } else {
                files++;
            }
            if (isMarked(e)) {
                count++;
                bytes += e.info().size();
            }
        }
        return new Summary(dirs, files, count, bytes);
    }

    // ------------------------------------------------------------------ порядок (ФВ-12)

    private void rebuild() {
        List<Entry> visible = new ArrayList<>(all.size() + 1);
        for (FileInfo f : all) {
            if (settings.isShowHidden() || !f.hidden()) {
                visible.add(new Entry(f, false));
            }
        }
        visible.sort(order());
        if (parent != null) {
            visible.addFirst(new Entry(new FileInfo("..", parent, true, 0, Instant.EPOCH, false), true));
        }
        rows = List.copyOf(visible);
    }

    private Comparator<Entry> order() {
        Comparator<Entry> byName = Comparator.comparing(e -> keys.get(e.info()).name());
        Comparator<Entry> byKey = switch (settings.getSortKey()) {
            case NAME -> byName;
            case EXTENSION -> Comparator.<Entry, CollationKey>comparing(e -> keys.get(e.info()).extension())
                    .thenComparing(byName);
            case SIZE -> Comparator.<Entry>comparingLong(e -> e.info().size()).thenComparing(byName);
            case MODIFIED -> Comparator.<Entry, Instant>comparing(e -> e.info().modified()).thenComparing(byName);
        };
        if (!settings.isAscending()) {
            byKey = byKey.reversed();
        }
        return Comparator.<Entry, Boolean>comparing(e -> !e.info().directory()).thenComparing(byKey);
    }

    private static Collator collator() {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("uk"));
        collator.setStrength(Collator.SECONDARY);
        return collator;
    }
}
