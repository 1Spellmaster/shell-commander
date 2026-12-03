package io.github.spellmaster.shell.client.connection;

/** Вхід виконано: можна надсилати команди й керувати операціями. Ім'я користувача зберігає сам стан. */
final class AuthenticatedState extends ConnectionState {

    private final String user;

    AuthenticatedState(String user) {
        this.user = user;
    }

    @Override
    ConnectionStatus status() {
        return ConnectionStatus.AUTHENTICATED;
    }

    @Override
    String user() {
        return user;
    }

    @Override
    void checkLogin() throws ConnectionException {
        throw new ConnectionException("Вхід уже виконано");
    }

    @Override
    void checkRequest() {
        // дозволено
    }

    @Override
    void lost(Connection connection, String reason) {
        connection.detach();
        connection.transitionTo(new DisconnectedState(), reason);
    }

    @Override
    void disconnect(Connection connection) {
        connection.detach();
        connection.transitionTo(new DisconnectedState(), null);
    }
}
