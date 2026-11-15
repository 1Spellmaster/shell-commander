package io.github.spellmaster.shell.common.protocol.message;

import java.util.Objects;

/**
 * Успішний вхід: сеанс відкрито. Невдалий вхід сервер повідомляє через {@link ErrorResponse}.
 *
 * @param requestId номер запиту {@link LoginRequest}
 * @param login     логін користувача, для якого відкрито сеанс
 */
public record LoginResponse(long requestId, String login) implements ServerMessage {

    public LoginResponse {
        Objects.requireNonNull(login, "login");
    }
}
