package io.github.spellmaster.shell.server.dao;

import io.github.spellmaster.shell.server.security.PasswordHash;

import java.time.Instant;
import java.util.Objects;

/**
 * Обліковий запис користувача (рядок таблиці {@code users}).
 *
 * @param id        ідентифікатор
 * @param login     логін (порівнюється без урахування регістру)
 * @param password  збережений хеш пароля
 * @param createdAt час створення облікового запису
 */
public record User(long id, String login, PasswordHash password, Instant createdAt) {

    public User {
        Objects.requireNonNull(login, "login");
        Objects.requireNonNull(password, "password");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    @Override
    public String toString() {
        return "User[id=" + id + ", login=" + login + "]";
    }
}
