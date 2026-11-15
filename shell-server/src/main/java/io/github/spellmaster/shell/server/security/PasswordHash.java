package io.github.spellmaster.shell.server.security;

import java.util.Objects;

/**
 * Збережений пароль: хеш PBKDF2, сіль і кількість ітерацій, з якою хеш обчислено.
 * Хеш і сіль закодовано в Base64.
 */
public record PasswordHash(String hash, String salt, int iterations) {

    public PasswordHash {
        Objects.requireNonNull(hash, "hash");
        Objects.requireNonNull(salt, "salt");
        if (iterations <= 0) {
            throw new IllegalArgumentException("iterations <= 0");
        }
    }

    @Override
    public String toString() {
        return "PasswordHash[iterations=" + iterations + "]";
    }
}
