package io.github.spellmaster.shell.client.panel;

/** Стовпець, за яким сортується вміст панелі (ФВ-12). */
public enum SortKey {
    NAME("Ім’я"),
    EXTENSION("Розш."),  // повне слово не вміщується у вузький стовпець; меню «Вигляд» — «За розширенням»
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
