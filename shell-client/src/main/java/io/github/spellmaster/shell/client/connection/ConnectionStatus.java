package io.github.spellmaster.shell.client.connection;

/**
 * Стан з'єднання клієнта із сервером (розділ 1): на клієнті кожному значенню відповідає клас шаблону State.
 */
public enum ConnectionStatus {
    DISCONNECTED("Не підключено"),
    CONNECTED("Підключено"),
    AUTHENTICATED("Автентифіковано");

    private final String title;

    ConnectionStatus(String title) {
        this.title = title;
    }

    /** Назва стану українською для інтерфейсу. */
    public String title() {
        return title;
    }
}
