package io.github.spellmaster.shell.client.connection;

/** Немає з'єднання із сервером: можна лише підключитися. */
final class DisconnectedState extends ConnectionState {

    @Override
    ConnectionStatus status() {
        return ConnectionStatus.DISCONNECTED;
    }

    @Override
    void checkConnect() {
        // дозволено
    }

    @Override
    void opened(Connection connection, Link link) {
        connection.attach(link);
        connection.transitionTo(new ConnectedState(), null);
    }
}
