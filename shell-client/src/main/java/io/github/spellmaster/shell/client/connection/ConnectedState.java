package io.github.spellmaster.shell.client.connection;

/**
 * З'єднання встановлено, але вхід ще не виконано: сервер виконує лише запит входу (ФВ-01),
 * тому інші запити клієнт навіть не надсилає.
 */
final class ConnectedState extends ConnectionState {

    @Override
    ConnectionStatus status() {
        return ConnectionStatus.CONNECTED;
    }

    @Override
    void checkLogin() {
        // дозволено, зокрема повторно після неправильного пароля
    }

    @Override
    void loggedIn(Connection connection, String user) {
        connection.transitionTo(new AuthenticatedState(user), null);
    }

    @Override
    void checkRequest() throws ConnectionException {
        throw new ConnectionException("Спершу потрібно увійти в систему");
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
