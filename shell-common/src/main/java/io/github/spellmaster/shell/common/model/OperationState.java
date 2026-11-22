package io.github.spellmaster.shell.common.model;

/**
 * Стан файлової операції. На сервері кожному значенню відповідає клас шаблону State,
 * а клієнт отримує кінцевий стан у повідомленні про результат операції.
 */
public enum OperationState {
    CREATED("Створена", false),
    RUNNING("Виконується", false),
    COMPLETED("Завершена", true),
    FAILED("Завершена з помилкою", true),
    CANCELLED("Скасована", true);

    private final String title;
    private final boolean finished;

    OperationState(String title, boolean finished) {
        this.title = title;
        this.finished = finished;
    }

    /** Назва стану українською для інтерфейсу та журналу. */
    public String title() {
        return title;
    }

    /** {@code true} для кінцевих станів, з яких операція вже не виходить. */
    public boolean isFinished() {
        return finished;
    }
}
