package io.github.spellmaster.shell.client.connection;

import io.github.spellmaster.shell.common.protocol.message.ServerMessage;

/** Події з'єднання для інтерфейсу; надходять через виконавця зворотних викликів {@link Connection}. */
public interface ConnectionListener {

    /** Стан з'єднання змінився. */
    default void statusChanged(ConnectionStatus status) {
    }

    /**
     * З'єднання розірвано не з волі користувача: сервер зупинено, мережа зникла, сервер закрив з'єднання
     * (НФВ-02). Після цього стан — {@link ConnectionStatus#DISCONNECTED}.
     */
    default void connectionLost(String reason) {
    }

    /** Повідомлення сервера, не пов'язане з жодним запитом (наприклад, про некоректне повідомлення). */
    default void notice(ServerMessage message) {
    }
}
