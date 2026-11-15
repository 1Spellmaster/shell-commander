package io.github.spellmaster.shell.common.model;

/** Тип диска (кореневого каталогу) сервера. */
public enum DriveType {
    FIXED("Локальний диск"),
    REMOVABLE("Знімний диск"),
    CD_ROM("Оптичний диск"),
    NETWORK("Мережевий диск"),
    UNKNOWN("Диск");

    private final String title;

    DriveType(String title) {
        this.title = title;
    }

    /** Назва типу українською для інтерфейсу. */
    public String title() {
        return title;
    }
}
