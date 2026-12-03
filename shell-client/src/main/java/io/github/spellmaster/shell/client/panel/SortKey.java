package io.github.spellmaster.shell.client.panel;

/** Стовпець, за яким сортується вміст панелі (ФВ-12). */
public enum SortKey {
    NAME("Ім’я"),
    EXTENSION("Розширення"),
    SIZE("Розмір"),
    MODIFIED("Дата зміни");

    private final String title;

    SortKey(String title) {
        this.title = title;
    }

    /** Заголовок стовпця. */
    public String title() {
        return title;
    }
}
