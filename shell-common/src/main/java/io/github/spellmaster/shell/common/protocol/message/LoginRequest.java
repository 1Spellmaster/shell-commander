package io.github.spellmaster.shell.common.protocol.message;

import java.util.Objects;

/**
 * Запит автентифікації (ФВ-01). До успішного входу сервер не виконує жодних інших запитів.
 *
 * @param id       номер запиту
 * @param login    логін користувача
 * @param password пароль
 */
public record LoginRequest(long id, String login, String password) implements ClientMessage {

    public LoginRequest {
        Objects.requireNonNull(login, "login");
        Objects.requireNonNull(password, "password");
    }

    /** Пароль не потрапляє до журналів і повідомлень про помилки. */
    @Override
    public String toString() {
        return "LoginRequest[id=" + id + ", login=" + login + ", password=***]";
    }
}
