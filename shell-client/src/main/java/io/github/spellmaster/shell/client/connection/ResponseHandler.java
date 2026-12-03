package io.github.spellmaster.shell.client.connection;

import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;

/**
 * Отримувач відповідей на один запит. Повідомлення надходять у порядку надсилання сервером
 * через виконавця зворотних викликів {@link Connection}; після останнього ({@link Responses#isFinal})
 * інших повідомлень для цього запиту не буде.
 */
public interface ResponseHandler {

    /** Чергове повідомлення щодо запиту: відповідь, хід виконання, запитання про конфлікт тощо. */
    void onMessage(ServerMessage message);

    /** З'єднання розірвано, поки відповідь ще очікувалася: остаточної відповіді не буде. */
    default void onConnectionLost(String reason) {
    }

    /**
     * Сервер відхилив скасування, рішення щодо конфлікту чи продовження цієї операції: зазвичай тому,
     * що вона вже завершилася або більше не чекає. Остаточну відповідь операція надішле сама.
     */
    default void onControlRefused(ErrorResponse error) {
    }
}
