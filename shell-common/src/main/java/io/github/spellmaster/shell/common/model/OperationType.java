package io.github.spellmaster.shell.common.model;

/** Тип файлової операції; записується в журнал операцій. */
public enum OperationType {
    COPY("Копіювання"),
    MOVE("Переміщення"),
    RENAME("Перейменування"),
    DELETE("Видалення"),
    MKDIR("Створення каталогу"),
    FIND("Пошук");

    private final String title;

    OperationType(String title) {
        this.title = title;
    }

    /** Назва операції українською для інтерфейсу та журналу. */
    public String title() {
        return title;
    }
}
