package io.github.spellmaster.shell.common.protocol.message;

/** Дія користувача, коли в каталозі призначення вже є об'єкт із таким іменем (ФВ-07, ФВ-08). */
public enum ConflictAction {
    REPLACE("Замінити"),
    SKIP("Пропустити"),
    RENAME("Перейменувати");

    private final String title;

    ConflictAction(String title) {
        this.title = title;
    }

    /** Напис кнопки в діалозі конфлікту. */
    public String title() {
        return title;
    }
}
