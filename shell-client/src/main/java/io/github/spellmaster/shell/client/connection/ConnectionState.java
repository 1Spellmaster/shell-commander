package io.github.spellmaster.shell.client.connection;

/**
 * Стан з'єднання — шаблон State. Типова поведінка — дія в цьому стані неможлива (пояснення для
 * користувача) або подія не має наслідків; кожен стан перевизначає лише дозволене в ньому.
 * Методи викликає {@link Connection}, утримуючи власне блокування.
 */
abstract sealed class ConnectionState permits DisconnectedState, ConnectedState, AuthenticatedState {

    /** Значення стану для інтерфейсу. */
    abstract ConnectionStatus status();

    /** Користувач, який увійшов, або {@code null}. */
    String user() {
        return null;
    }

    /** Чи можна відкрити нове з'єднання. */
    void checkConnect() throws ConnectionException {
        throw new ConnectionException("З'єднання із сервером уже встановлено");
    }

    /** Нове з'єднання відкрито. */
    void opened(Connection connection, Link link) throws ConnectionException {
        link.close();
        throw new ConnectionException("З'єднання із сервером уже встановлено");
    }

    /** Чи можна надіслати запит входу. */
    void checkLogin() throws ConnectionException {
        throw new ConnectionException("Немає з'єднання із сервером");
    }

    /** Сервер прийняв логін і пароль. */
    void loggedIn(Connection connection, String user) {
        // вхід, підтверджений після розриву, уже нічого не змінює
    }

    /** Чи можна надіслати команду або керувати операцією. */
    void checkRequest() throws ConnectionException {
        throw new ConnectionException("Немає з'єднання із сервером");
    }

    /** З'єднання розірвано не з волі користувача. */
    void lost(Connection connection, String reason) {
        // з'єднання вже немає
    }

    /** Користувач відключається сам. */
    void disconnect(Connection connection) {
        // з'єднання вже немає
    }
}
